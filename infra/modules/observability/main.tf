terraform {
  required_version = ">= 1.6.0"
  required_providers {
    google = {
      source  = "hashicorp/google"
      version = ">= 6.0, < 8.0"
    }
  }
}

locals {
  alert_labels = merge(var.labels, {
    runbook = "ops/runbooks/alerting.md"
  })
}

# Cloud Trace retains spans for 30 days and Cloud Monitoring retains custom
# metrics for 24 months. Both periods are fixed platform behavior.
resource "google_logging_project_bucket_config" "application" {
  project        = var.project_id
  location       = "global"
  bucket_id      = "notifications-${var.environment}-30d"
  retention_days = 30
  description    = "Application logs for the notifications ${var.environment} environment"
}

resource "google_logging_project_sink" "application" {
  project     = var.project_id
  name        = "notifications-${var.environment}-application"
  destination = "logging.googleapis.com/projects/${var.project_id}/locations/global/buckets/${google_logging_project_bucket_config.application.bucket_id}"
  filter      = "resource.type = \"k8s_container\" OR resource.type = \"cloud_run_revision\""

  exclusions {
    name   = "health-and-metrics"
    filter = "httpRequest.requestUrl =~ \"(/healthz|/readyz|/metrics)$\""
  }
}

resource "google_logging_metric" "errors" {
  project = var.project_id
  name    = "notifications_${var.environment}_errors"
  filter  = "severity >= ERROR AND (resource.type = \"k8s_container\" OR resource.type = \"cloud_run_revision\")"

  metric_descriptor {
    metric_kind = "DELTA"
    value_type  = "INT64"
    unit        = "1"
  }
}

resource "google_logging_metric" "delivery_failures" {
  project = var.project_id
  name    = "notifications_${var.environment}_delivery_failures"
  filter  = "severity >= ERROR AND (jsonPayload.message:\"delivery\" OR jsonPayload.event=\"delivery_failed\")"

  metric_descriptor {
    metric_kind = "DELTA"
    value_type  = "INT64"
    unit        = "1"
  }
}

resource "google_monitoring_alert_policy" "error_rate" {
  project               = var.project_id
  display_name          = "Notifications ${var.environment} error rate"
  combiner              = "OR"
  notification_channels = var.notification_channels
  user_labels           = local.alert_labels

  conditions {
    display_name = "More than 10 errors in 5 minutes"
    condition_threshold {
      filter          = "metric.type=\"logging.googleapis.com/user/${google_logging_metric.errors.name}\" AND resource.type=\"k8s_container\""
      comparison      = "COMPARISON_GT"
      threshold_value = 10
      duration        = "300s"
      trigger {
        count = 1
      }
      aggregations {
        alignment_period   = "300s"
        per_series_aligner = "ALIGN_RATE"
      }
    }
  }
}

resource "google_monitoring_alert_policy" "latency" {
  project               = var.project_id
  display_name          = "Notifications ${var.environment} delivery latency"
  combiner              = "OR"
  notification_channels = var.notification_channels
  user_labels           = local.alert_labels

  conditions {
    display_name = "p95 delivery latency above 10 seconds"
    condition_threshold {
      filter          = "metric.type=\"prometheus.googleapis.com/notification_delivery_latency_seconds/histogram\" AND resource.type=\"prometheus_target\""
      comparison      = "COMPARISON_GT"
      threshold_value = 10
      duration        = "300s"
      aggregations {
        alignment_period     = "60s"
        per_series_aligner   = "ALIGN_PERCENTILE_95"
        cross_series_reducer = "REDUCE_MEAN"
        group_by_fields      = ["resource.label.namespace", "resource.label.pod"]
      }
    }
  }
}

resource "google_monitoring_alert_policy" "queue_depth" {
  project               = var.project_id
  display_name          = "Notifications ${var.environment} undelivered messages"
  combiner              = "OR"
  notification_channels = var.notification_channels
  user_labels           = local.alert_labels

  conditions {
    display_name = "Per-replica subscription backlog above 100"
    condition_threshold {
      filter          = "metric.type=\"pubsub.googleapis.com/subscription/num_undelivered_messages\" AND resource.label.subscription_id = monitoring.regex.full_match(\"ws-delivery-.*\")"
      comparison      = "COMPARISON_GT"
      threshold_value = 100
      duration        = "300s"
      aggregations {
        alignment_period     = "300s"
        per_series_aligner   = "ALIGN_MAX"
        cross_series_reducer = "REDUCE_SUM"
      }
    }
  }
}

resource "google_monitoring_alert_policy" "delivery_failures" {
  project               = var.project_id
  display_name          = "Notifications ${var.environment} delivery failures"
  combiner              = "OR"
  notification_channels = var.notification_channels
  user_labels           = local.alert_labels

  conditions {
    display_name = "More than 5 delivery failures in 10 minutes"
    condition_threshold {
      filter          = "metric.type=\"logging.googleapis.com/user/${google_logging_metric.delivery_failures.name}\""
      comparison      = "COMPARISON_GT"
      threshold_value = 5
      duration        = "600s"
      aggregations {
        alignment_period   = "600s"
        per_series_aligner = "ALIGN_RATE"
      }
    }
  }
}

resource "google_monitoring_uptime_check_config" "health" {
  project      = var.project_id
  display_name = "notifications-${var.environment}-health"
  timeout      = "10s"
  period       = "60s"

  selected_regions = ["USA", "EUROPE", "ASIA_PACIFIC"]

  http_check {
    path           = "/health"
    port           = 443
    use_ssl        = true
    validate_ssl   = true
    request_method = "GET"

    accepted_response_status_codes {
      status_class = "STATUS_CLASS_2XX"
    }
  }

  monitored_resource {
    type = "uptime_url"
    labels = {
      project_id = var.project_id
      host       = var.api_host
    }
  }
}

resource "google_monitoring_alert_policy" "availability" {
  project               = var.project_id
  display_name          = "notifications-${var.environment}-availability-slo"
  combiner              = "OR"
  user_labels           = local.alert_labels
  notification_channels = var.notification_channels

  conditions {
    display_name = "Availability below 99.9%"
    condition_threshold {
      filter          = "metric.type=\"monitoring.googleapis.com/uptime_check/check_passed\" AND resource.type=\"uptime_url\" AND metric.label.check_id=\"${google_monitoring_uptime_check_config.health.uptime_check_id}\""
      duration        = "300s"
      comparison      = "COMPARISON_LT"
      threshold_value = 0.999
      aggregations {
        alignment_period     = "300s"
        per_series_aligner   = "ALIGN_FRACTION_TRUE"
        cross_series_reducer = "REDUCE_MEAN"
      }
    }
  }
}

resource "google_monitoring_alert_policy" "delivery_p95_slo" {
  project               = var.project_id
  display_name          = "notifications-${var.environment}-delivery-p95-slo"
  combiner              = "OR"
  user_labels           = local.alert_labels
  notification_channels = var.notification_channels

  conditions {
    display_name = "Delivery p95 above 5 seconds"
    condition_threshold {
      filter          = "metric.type=\"prometheus.googleapis.com/notification_delivery_latency_seconds/histogram\" AND resource.type=\"prometheus_target\""
      duration        = "300s"
      comparison      = "COMPARISON_GT"
      threshold_value = 5
      aggregations {
        alignment_period     = "60s"
        per_series_aligner   = "ALIGN_PERCENTILE_95"
        cross_series_reducer = "REDUCE_MEAN"
        group_by_fields      = ["resource.label.namespace", "resource.label.pod"]
      }
    }
  }
}

resource "google_monitoring_alert_policy" "certificate_expiry" {
  project               = var.project_id
  display_name          = "notifications-${var.environment}-certificate-expiry"
  combiner              = "OR"
  user_labels           = local.alert_labels
  notification_channels = var.notification_channels

  conditions {
    display_name = "Managed certificate expires within 14 days"
    condition_threshold {
      filter          = "metric.type=\"monitoring.googleapis.com/uptime_check/time_until_ssl_cert_expires\" AND resource.type=\"uptime_url\" AND metric.label.check_id=\"${google_monitoring_uptime_check_config.health.uptime_check_id}\""
      duration        = "300s"
      comparison      = "COMPARISON_LT"
      threshold_value = 1209600
      aggregations {
        alignment_period     = "300s"
        per_series_aligner   = "ALIGN_MIN"
        cross_series_reducer = "REDUCE_MIN"
      }
    }
  }
}

resource "google_monitoring_alert_policy" "database_saturation" {
  project               = var.project_id
  display_name          = "notifications-${var.environment}-database-saturation"
  combiner              = "OR"
  user_labels           = local.alert_labels
  notification_channels = var.notification_channels

  conditions {
    display_name = "Cloud SQL CPU above 80%"
    condition_threshold {
      filter          = "metric.type=\"cloudsql.googleapis.com/database/cpu/utilization\" AND resource.type=\"cloudsql_database\""
      duration        = "300s"
      comparison      = "COMPARISON_GT"
      threshold_value = 0.8
      aggregations {
        alignment_period     = "60s"
        per_series_aligner   = "ALIGN_MEAN"
        cross_series_reducer = "REDUCE_MAX"
      }
    }
  }
}

resource "google_monitoring_alert_policy" "pubsub_age" {
  project               = var.project_id
  display_name          = "notifications-${var.environment}-pubsub-oldest-unacked"
  combiner              = "OR"
  user_labels           = local.alert_labels
  notification_channels = var.notification_channels

  conditions {
    display_name = "Delivery subscription message older than 10 minutes"
    condition_threshold {
      filter          = "metric.type=\"pubsub.googleapis.com/subscription/oldest_unacked_message_age\" AND resource.type=\"pubsub_subscription\" AND resource.label.subscription_id = monitoring.regex.full_match(\"ws-delivery-.*\")"
      duration        = "300s"
      comparison      = "COMPARISON_GT"
      threshold_value = 600
      aggregations {
        alignment_period     = "60s"
        per_series_aligner   = "ALIGN_MAX"
        cross_series_reducer = "REDUCE_MAX"
      }
    }
  }
}

resource "google_monitoring_alert_policy" "event_loop_lag" {
  project               = var.project_id
  display_name          = "notifications-${var.environment}-event-loop-lag"
  combiner              = "OR"
  user_labels           = local.alert_labels
  notification_channels = var.notification_channels

  conditions {
    display_name = "Event loop lag above 1 second"
    condition_threshold {
      filter          = "metric.type=\"prometheus.googleapis.com/event_loop_lag_seconds/gauge\" AND resource.type=\"prometheus_target\""
      duration        = "300s"
      comparison      = "COMPARISON_GT"
      threshold_value = 1
      aggregations {
        alignment_period     = "60s"
        per_series_aligner   = "ALIGN_MAX"
        cross_series_reducer = "REDUCE_MAX"
        group_by_fields      = ["resource.label.namespace", "resource.label.pod"]
      }
    }
  }
}

# Delivery success counts are emitted once per notification: `delivered` by the
# WebSocket consumer, terminal failures by the persistence activity.
resource "google_monitoring_alert_policy" "delivery_success_slo" {
  project               = var.project_id
  display_name          = "notifications-${var.environment}-delivery-success-slo"
  combiner              = "OR"
  user_labels           = local.alert_labels
  notification_channels = var.notification_channels

  conditions {
    display_name = "Delivery success below 99.5%"
    condition_prometheus_query_language {
      query               = "sum(rate(notifications_total{status=\"delivered\"}[30m])) / clamp_min(sum(rate(notifications_total{status=~\"delivered|failed|cancelled\"}[30m])), 0.001) < 0.995"
      duration            = "300s"
      evaluation_interval = "60s"
      alert_rule          = "NotificationsDeliverySuccessSlo"
    }
  }

  alert_strategy {
    auto_close = "1800s"
  }
}
