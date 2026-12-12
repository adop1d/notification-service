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
  api_domain = "api.${var.environment}.${var.base_domain}"
}

resource "google_compute_global_address" "api" {
  project = var.project_id
  name    = "notifications-${var.environment}-api"
  labels  = var.labels
}

resource "google_compute_managed_ssl_certificate" "api" {
  project = var.project_id
  name    = "notifications-${var.environment}-api"
  managed {
    domains = [local.api_domain]
  }

  lifecycle {
    create_before_destroy = true
  }
}

resource "google_compute_ssl_policy" "tls12" {
  project         = var.project_id
  name            = "notifications-${var.environment}-tls12"
  profile         = "MODERN"
  min_tls_version = "TLS_1_2"
  description     = "TLS 1.2 minimum for the public API"
}

resource "google_compute_security_policy" "api" {
  project = var.project_id
  name    = "notifications-${var.environment}-armor"
  labels  = var.labels

  advanced_options_config {
    json_parsing = "STANDARD"
    log_level    = "VERBOSE"
  }

  rule {
    description = "Block SQL injection"
    action      = "deny(403)"
    priority    = 1000
    match {
      expr {
        expression = "evaluatePreconfiguredWaf('sqli-v33-stable')"
      }
    }
  }

  rule {
    description = "Block cross-site scripting"
    action      = "deny(403)"
    priority    = 1001
    match {
      expr {
        expression = "evaluatePreconfiguredWaf('xss-v33-stable')"
      }
    }
  }

  rule {
    description = "Block remote code execution"
    action      = "deny(403)"
    priority    = 1002
    match {
      expr {
        expression = "evaluatePreconfiguredWaf('rce-v33-stable')"
      }
    }
  }

  rule {
    description = "Default allow"
    action      = "allow"
    priority    = 2147483647
    match {
      versioned_expr = "SRC_IPS_V1"
      config {
        src_ip_ranges = ["*"]
      }
    }
  }
}

resource "google_dns_record_set" "api" {
  project      = var.project_id
  managed_zone = var.dns_zone_name
  name         = "${local.api_domain}."
  type         = "A"
  ttl          = 300
  rrdatas      = [google_compute_global_address.api.address]
}
