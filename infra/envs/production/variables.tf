variable "project_id" {
  description = "Dedicated production GCP project."
  type        = string
}

variable "region" {
  type    = string
  default = "us-east1"
}

variable "base_domain" {
  description = "Public parent domain, for example example.com."
  type        = string
}

variable "dns_zone_name" {
  description = "Existing public Cloud DNS managed zone for base_domain."
  type        = string
}

variable "billing_account" {
  type = string
}

variable "deployer_service_account" {
  description = "GitHub deployer service account from infra/bootstrap."
  type        = string
}

variable "frontend_image" {
  description = "Frontend image digest. Production deploys require an immutable digest."
  type        = string
}

variable "master_authorized_cidrs" {
  description = "Operator and CI CIDRs allowed to reach the GKE control plane."
  type        = map(string)
  default     = {}
}

variable "notification_channels" {
  type    = list(string)
  default = []
}

variable "monthly_budget_usd" {
  type    = number
  default = 500
}
