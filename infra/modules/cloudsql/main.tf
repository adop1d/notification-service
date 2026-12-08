terraform {
  required_version = ">= 1.6.0"
  required_providers {
    google = {
      source  = "hashicorp/google"
      version = ">= 6.0, < 8.0"
    }
    random = {
      source  = "hashicorp/random"
      version = ">= 3.6"
    }
  }
}

resource "random_password" "app" {
  length  = 32
  special = false
}

resource "random_password" "migrator" {
  length  = 32
  special = false
}

resource "random_password" "temporal" {
  length  = 32
  special = false
}

resource "google_sql_database_instance" "app" {
  project             = var.project_id
  name                = "notifications-${var.environment}-app"
  region              = var.region
  database_version    = "POSTGRES_16"
  deletion_protection = var.deletion_protection

  settings {
    tier              = var.app_tier
    availability_type = var.ha ? "REGIONAL" : "ZONAL"
    disk_size         = var.disk_size_gb
    disk_autoresize   = true
    user_labels       = var.labels

    backup_configuration {
      enabled                        = true
      point_in_time_recovery_enabled = true
      start_time                     = "03:00"
      transaction_log_retention_days = 7
      backup_retention_settings {
        retained_backups = 14
      }
    }

    maintenance_window {
      day  = 7
      hour = 4
    }

    ip_configuration {
      ipv4_enabled                                  = false
      private_network                               = var.network_id
      enable_private_path_for_google_cloud_services = true
      ssl_mode                                      = "ENCRYPTED_ONLY"
    }

    insights_config {
      query_insights_enabled = true
    }
  }
}

resource "google_sql_database_instance" "temporal" {
  project             = var.project_id
  name                = "notifications-${var.environment}-temporal"
  region              = var.region
  database_version    = "POSTGRES_16"
  deletion_protection = var.deletion_protection

  settings {
    tier              = var.temporal_tier
    availability_type = var.ha ? "REGIONAL" : "ZONAL"
    disk_size         = var.disk_size_gb
    disk_autoresize   = true
    user_labels       = var.labels

    backup_configuration {
      enabled                        = true
      point_in_time_recovery_enabled = true
      start_time                     = "03:30"
      transaction_log_retention_days = 7
    }

    maintenance_window {
      day  = 7
      hour = 5
    }

    ip_configuration {
      ipv4_enabled                                  = false
      private_network                               = var.network_id
      enable_private_path_for_google_cloud_services = true
      ssl_mode                                      = "ENCRYPTED_ONLY"
    }
  }

  depends_on = [google_sql_database_instance.app]
}

resource "google_sql_database" "notifications" {
  project  = var.project_id
  name     = "notifications"
  instance = google_sql_database_instance.app.name
}

resource "google_sql_database" "temporal" {
  project  = var.project_id
  name     = "temporal"
  instance = google_sql_database_instance.temporal.name
}

resource "google_sql_user" "app" {
  project  = var.project_id
  name     = "notifications_app"
  instance = google_sql_database_instance.app.name
  password = random_password.app.result
}

resource "google_sql_user" "migrator" {
  project  = var.project_id
  name     = "notifications_migrator"
  instance = google_sql_database_instance.app.name
  password = random_password.migrator.result
}

resource "google_sql_user" "temporal" {
  project  = var.project_id
  name     = "temporal"
  instance = google_sql_database_instance.temporal.name
  password = random_password.temporal.result
}
