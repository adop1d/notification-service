terraform {
  required_version = ">= 1.6.0"
  required_providers {
    google = {
      source  = "hashicorp/google"
      version = ">= 6.0, < 8.0"
    }
  }
}

resource "google_service_account" "eso" {
  project      = var.project_id
  account_id   = "eso-${var.environment}"
  display_name = "External Secrets Operator ${var.environment}"
}

resource "google_service_account" "api" {
  project      = var.project_id
  account_id   = "notifications-api-${var.environment}"
  display_name = "Notifications API ${var.environment}"
}

resource "google_service_account" "worker" {
  project      = var.project_id
  account_id   = "notifications-worker-${var.environment}"
  display_name = "Notifications worker ${var.environment}"
}

resource "google_secret_manager_secret" "secret" {
  for_each = local.all_secret_ids

  project   = var.project_id
  secret_id = each.key
  labels    = var.labels

  replication {
    auto {}
  }
}

locals {
  all_secret_ids         = toset(concat(nonsensitive(keys(var.secret_values)), var.empty_secret_ids))
  worker_only_secret_ids = toset(["notifications-resend-api-key"])
  api_secret_ids         = setsubtract(local.all_secret_ids, local.worker_only_secret_ids)
}

resource "google_secret_manager_secret_version" "version" {
  for_each = toset(nonsensitive(keys(var.secret_values)))

  secret      = google_secret_manager_secret.secret[each.key].id
  secret_data = var.secret_values[each.key]
}

resource "google_secret_manager_secret_iam_member" "eso" {
  for_each = local.all_secret_ids

  project   = var.project_id
  secret_id = google_secret_manager_secret.secret[each.key].secret_id
  role      = "roles/secretmanager.secretAccessor"
  member    = "serviceAccount:${google_service_account.eso.email}"
}

resource "google_secret_manager_secret_iam_member" "api" {
  for_each = local.api_secret_ids

  project   = var.project_id
  secret_id = google_secret_manager_secret.secret[each.key].secret_id
  role      = "roles/secretmanager.secretAccessor"
  member    = "serviceAccount:${google_service_account.api.email}"
}

resource "google_secret_manager_secret_iam_member" "worker" {
  for_each = local.all_secret_ids

  project   = var.project_id
  secret_id = google_secret_manager_secret.secret[each.key].secret_id
  role      = "roles/secretmanager.secretAccessor"
  member    = "serviceAccount:${google_service_account.worker.email}"
}

# The worker resolves the current verified email through Identity Platform.
resource "google_project_iam_member" "worker_identity_viewer" {
  project = var.project_id
  role    = "roles/identitytoolkit.viewer"
  member  = "serviceAccount:${google_service_account.worker.email}"
}

# The E2E test-user password is seeded out of band. Only the CI deployer can
# read it, and only in the environment that opts in with a deployer address.
resource "google_secret_manager_secret_iam_member" "deployer_e2e" {
  count = var.deployer_service_account == "" ? 0 : 1

  project   = var.project_id
  secret_id = google_secret_manager_secret.secret["notifications-e2e-user-password"].secret_id
  role      = "roles/secretmanager.secretAccessor"
  member    = "serviceAccount:${var.deployer_service_account}"
}
