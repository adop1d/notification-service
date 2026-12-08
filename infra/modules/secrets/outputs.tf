output "eso_service_account" {
  value = google_service_account.eso.email
}

output "api_service_account" {
  value = google_service_account.api.email
}

output "worker_service_account" {
  value = google_service_account.worker.email
}

output "secret_ids" {
  value = sort([for id in local.all_secret_ids : id])
}
