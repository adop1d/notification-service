variable "project_id" {
  description = "Dedicated staging GCP project."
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
  description = "Frontend image digest. Placeholder until the first build."
  type        = string
  default     = "gcr.io/cloudrun/hello"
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

variable "external_delivery_provider" {
  description = "External delivery provider: none, resend, or fcm. Activation is config plus a backend rollout."
  type        = string
  default     = "none"

  validation {
    condition     = contains(["none", "resend", "fcm"], var.external_delivery_provider)
    error_message = "external_delivery_provider must be none, resend, or fcm."
  }
}

variable "email_from_address" {
  description = "Sender address for email delivery. Must be verified in Resend when provider=resend."
  type        = string
  default     = ""
}

variable "email_from_name" {
  description = "Sender display name for email delivery."
  type        = string
  default     = "Notifications"
}

variable "email_reply_to" {
  description = "Optional Reply-To address for email delivery."
  type        = string
  default     = ""
}

variable "fcm_vapid_public_key" {
  description = "Public VAPID key served to the frontend when provider=fcm. Never a private key."
  type        = string
  default     = ""
}

variable "monthly_budget_usd" {
  type    = number
  default = 150
}
