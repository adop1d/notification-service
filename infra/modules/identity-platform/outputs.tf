output "api_key" {
  value = data.google_firebase_web_app_config.web.api_key
}

output "auth_domain" {
  value = data.google_firebase_web_app_config.web.auth_domain
}

output "app_id" {
  value = google_firebase_web_app.web.app_id
}

output "project_id" {
  value = var.project_id
}

output "providers" {
  description = "Public provider identifiers and Secret Manager names used for the one-time console exception."
  value = {
    google_client_id          = var.google_client_id
    github_client_id          = var.github_client_id
    google_client_secret_name = var.google_client_secret_name
    github_client_secret_name = var.github_client_secret_name
  }
}
