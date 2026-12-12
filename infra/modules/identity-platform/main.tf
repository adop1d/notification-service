terraform {
  required_version = ">= 1.6.0"
  required_providers {
    google = {
      source  = "hashicorp/google"
      version = ">= 6.0, < 8.0"
    }
    google-beta = {
      source  = "hashicorp/google-beta"
      version = ">= 6.0, < 8.0"
    }
  }
}

resource "google_identity_platform_config" "auth" {
  project = var.project_id

  authorized_domains = var.authorized_domains

  sign_in {
    email {
      enabled           = true
      password_required = true
    }
  }
}

// OAuth providers (Google and GitHub) are enabled once in the Identity
// Platform console using the client IDs below and the secrets stored in Secret
// Manager. Terraform intentionally creates no IdP resource that would need a
// client secret in state.
resource "google_firebase_web_app" "web" {
  provider     = google-beta
  project      = var.project_id
  display_name = "notifications-${var.environment}"
}

data "google_firebase_web_app_config" "web" {
  provider   = google-beta
  project    = var.project_id
  web_app_id = google_firebase_web_app.web.app_id
}
