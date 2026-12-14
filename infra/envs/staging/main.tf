locals {
  environment = "staging"
  labels = {
    environment = local.environment
    managed_by  = "terraform"
    service     = "notifications"
  }
  app_domain = "app.${local.environment}.${var.base_domain}"
  api_domain = "api.${local.environment}.${var.base_domain}"
  fcm_frontend = var.external_delivery_provider == "fcm" ? {
    FCM_PROJECT_ID       = module.fcm.project_id
    FCM_VAPID_PUBLIC_KEY = var.fcm_vapid_public_key
  } : {}
  backend_external_delivery = {
    provider             = var.external_delivery_provider
    email_from_address   = var.email_from_address
    email_from_name      = var.email_from_name
    email_reply_to       = var.email_reply_to
    fcm_project_id       = module.fcm.project_id
    fcm_vapid_public_key = var.fcm_vapid_public_key
  }
}

module "network" {
  source = "../../modules/network"

  project_id  = var.project_id
  environment = local.environment
  region      = var.region
  base_domain = var.base_domain
  labels      = local.labels
}

module "gke" {
  source = "../../modules/gke"

  project_id              = var.project_id
  environment             = local.environment
  region                  = var.region
  network_id              = module.network.network_id
  subnetwork_id           = module.network.subnetwork_id
  pods_range_name         = module.network.pods_range_name
  services_range_name     = module.network.services_range_name
  master_authorized_cidrs = var.master_authorized_cidrs
  deletion_protection     = false
  labels                  = local.labels
}

module "cloudsql" {
  source = "../../modules/cloudsql"

  project_id          = var.project_id
  environment         = local.environment
  region              = var.region
  network_id          = module.network.network_id
  labels              = local.labels
  ha                  = false
  deletion_protection = false

  depends_on = [module.network]
}

module "artifact_registry" {
  source = "../../modules/artifact-registry"

  project_id     = var.project_id
  environment    = local.environment
  region         = var.region
  labels         = local.labels
  reader_members = ["serviceAccount:${module.gke.node_service_account}"]
  writer_members = ["serviceAccount:${var.deployer_service_account}"]
}

module "secrets" {
  source = "../../modules/secrets"

  project_id  = var.project_id
  environment = local.environment
  labels      = local.labels

  secret_values = {
    "notifications-postgres-url"           = module.cloudsql.app_jdbc_url
    "notifications-postgres-user"          = module.cloudsql.app_user
    "notifications-postgres-password"      = module.cloudsql.app_password
    "notifications-postgres-ssl-root-cert" = module.cloudsql.app_server_ca_certificate
    "notifications-migrator-url"           = module.cloudsql.migration_jdbc_url
    "notifications-migrator-user"          = module.cloudsql.migrator_user
    "notifications-migrator-password"      = module.cloudsql.migrator_password
    "notifications-temporal-url"           = module.cloudsql.temporal_jdbc_url
    "notifications-temporal-user"          = module.cloudsql.temporal_user
    "notifications-temporal-password"      = module.cloudsql.temporal_password
    "notifications-temporal-ssl-root-cert" = module.cloudsql.temporal_server_ca_certificate
  }

  empty_secret_ids = [
    "notifications-google-oauth-client-secret",
    "notifications-github-oauth-client-secret",
    "notifications-e2e-user-password",
    "notifications-resend-api-key",
  ]

  deployer_service_account = var.deployer_service_account
}

module "identity_platform" {
  source = "../../modules/identity-platform"

  project_id         = var.project_id
  environment        = local.environment
  authorized_domains = ["localhost", local.app_domain, "${var.project_id}.firebaseapp.com", "${var.project_id}.web.app"]
}

module "fcm" {
  source = "../../modules/fcm"

  project_id             = var.project_id
  sender_service_account = module.secrets.worker_service_account
}

module "load_balancer" {
  source = "../../modules/load-balancer"

  project_id    = var.project_id
  environment   = local.environment
  base_domain   = var.base_domain
  dns_zone_name = var.dns_zone_name
  labels        = local.labels
}

module "cloud_run" {
  source = "../../modules/cloud-run"

  project_id    = var.project_id
  environment   = local.environment
  region        = var.region
  domain        = local.app_domain
  dns_zone_name = var.dns_zone_name
  image         = var.frontend_image
  labels        = local.labels

  environment_variables = merge({
    API_BASE_URL     = "https://${local.api_domain}"
    WS_BASE_URL      = "wss://${local.api_domain}"
    AUTH_MODE        = "identity-platform"
    AUTH_API_KEY     = module.identity_platform.api_key
    AUTH_AUTH_DOMAIN = module.identity_platform.auth_domain
    AUTH_PROJECT_ID  = var.project_id
    AUTH_APP_ID      = module.identity_platform.app_id
    AUTH_PROVIDERS   = "google.com,password,github.com"
  }, local.fcm_frontend)
}

module "observability" {
  source = "../../modules/observability"

  project_id            = var.project_id
  environment           = local.environment
  labels                = local.labels
  notification_channels = var.notification_channels
  api_host              = local.api_domain
}

module "budget" {
  source = "../../modules/budget"

  billing_account       = var.billing_account
  project_id            = var.project_id
  environment           = local.environment
  monthly_budget_usd    = var.monthly_budget_usd
  notification_channels = var.notification_channels
}
