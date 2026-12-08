output "log_bucket" {
  value = google_logging_project_bucket_config.application.bucket_id
}

output "log_sink" {
  value = google_logging_project_sink.application.name
}

output "metrics_retention_months" {
  description = "Cloud Monitoring retains custom metrics for 24 months; the retention period is fixed by the platform."
  value       = 24
}

output "trace_retention_days" {
  description = "Cloud Trace retains spans for 30 days; the retention period is fixed by the platform."
  value       = 30
}

output "alert_policies" {
  value = {
    error_rate        = google_monitoring_alert_policy.error_rate.name
    latency           = google_monitoring_alert_policy.latency.name
    queue_depth       = google_monitoring_alert_policy.queue_depth.name
    delivery_failures = google_monitoring_alert_policy.delivery_failures.name
  }
}
