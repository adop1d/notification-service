output "service_url" {
  value = google_cloud_run_v2_service.frontend.uri
}

output "service_name" {
  value = google_cloud_run_v2_service.frontend.name
}

output "domain_mapping" {
  value = google_cloud_run_domain_mapping.frontend.name
}

output "managed_certificate" {
  description = "Cloud Run domain mappings use an automatically managed certificate."
  value       = "google-managed:${google_cloud_run_domain_mapping.frontend.name}"
}
