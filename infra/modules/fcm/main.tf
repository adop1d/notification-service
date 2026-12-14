terraform {
  required_version = ">= 1.6.0"
  required_providers {
    google = {
      source  = "hashicorp/google"
      version = ">= 6.0, < 8.0"
    }
  }
}

resource "google_project_service" "fcm" {
  project            = var.project_id
  service            = "fcm.googleapis.com"
  disable_on_destroy = false
}

# The worker uses Application Default Credentials; it needs only the sender
# role, not project-wide editor access.
resource "google_project_iam_member" "sender" {
  project = var.project_id
  role    = "roles/firebasecloudmessaging.admin"
  member  = "serviceAccount:${var.sender_service_account}"
}
