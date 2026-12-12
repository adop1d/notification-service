variable "project_id" {
  description = "GCP project that owns the bootstrap resources."
  type        = string
}

variable "environment" {
  description = "Environment label for bootstrap resources."
  type        = string
  default     = "shared"
}

variable "region" {
  description = "Default GCP region."
  type        = string
  default     = "us-east1"
}

variable "state_bucket_name" {
  description = "Globally unique GCS bucket for Terraform state. One bucket serves both environments, with separate prefixes."
  type        = string
}

variable "state_retention_days" {
  description = "Object retention for state versions. Locked on creation."
  type        = number
  default     = 30
}

variable "github_owner" {
  description = "GitHub user or organization allowed to deploy through Workload Identity Federation."
  type        = string
}

variable "github_repository" {
  description = "GitHub repository name allowed to deploy."
  type        = string
}
