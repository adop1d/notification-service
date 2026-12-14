output "project_id" {
  value = var.project_id
}

output "app_domain" {
  value = local.app_domain
}

output "api_domain" {
  value = local.api_domain
}

output "api_ip" {
  value = module.load_balancer.ip_address
}

output "frontend_url" {
  value = module.cloud_run.service_url
}

output "gke_cluster" {
  value = module.gke.cluster_name
}

output "artifact_registry" {
  value = module.artifact_registry.repository_url
}

output "auth_api_key" {
  value = module.identity_platform.api_key
}

output "workload_service_accounts" {
  value = {
    eso    = module.secrets.eso_service_account
    api    = module.secrets.api_service_account
    worker = module.secrets.worker_service_account
  }
}

output "temporal_db_host" {
  value = module.cloudsql.temporal_private_ip
}

output "backend_external_delivery" {
  description = "Non-secret external delivery settings the operator mirrors into the notifications ConfigMap."
  value       = local.backend_external_delivery
}
