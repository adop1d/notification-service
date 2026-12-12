output "app_instance" {
  value = google_sql_database_instance.app.name
}

output "app_private_ip" {
  value = google_sql_database_instance.app.private_ip_address
}

output "app_jdbc_url" {
  value = "jdbc:postgresql://${google_sql_database_instance.app.private_ip_address}:5432/notifications?sslmode=verify-full"
}

output "app_user" {
  value = google_sql_user.app.name
}

output "app_password" {
  value     = random_password.app.result
  sensitive = true
}

output "migrator_user" {
  value = google_sql_user.migrator.name
}

output "migrator_password" {
  value     = random_password.migrator.result
  sensitive = true
}

output "migration_jdbc_url" {
  value = "jdbc:postgresql://${google_sql_database_instance.app.private_ip_address}:5432/notifications?sslmode=verify-full"
}

output "temporal_instance" {
  value = google_sql_database_instance.temporal.name
}

output "temporal_private_ip" {
  value = google_sql_database_instance.temporal.private_ip_address
}

output "temporal_jdbc_url" {
  value = "jdbc:postgresql://${google_sql_database_instance.temporal.private_ip_address}:5432/temporal?sslmode=verify-full"
}

output "temporal_user" {
  value = google_sql_user.temporal.name
}

output "temporal_password" {
  value     = random_password.temporal.result
  sensitive = true
}

output "app_server_ca_certificate" {
  value = google_sql_database_instance.app.server_ca_cert[0].cert
}

output "temporal_server_ca_certificate" {
  value = google_sql_database_instance.temporal.server_ca_cert[0].cert
}
