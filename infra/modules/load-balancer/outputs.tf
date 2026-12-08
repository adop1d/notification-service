output "api_domain" {
  value = local.api_domain
}

output "ip_address" {
  value = google_compute_global_address.api.address
}

output "managed_certificate" {
  value = google_compute_managed_ssl_certificate.api.name
}

output "security_policy" {
  value = google_compute_security_policy.api.name
}

output "ssl_policy" {
  value = google_compute_ssl_policy.tls12.name
}
