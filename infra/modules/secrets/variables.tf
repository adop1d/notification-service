variable "project_id" {
  type = string
}

variable "environment" {
  type = string
}

variable "labels" {
  type = map(string)
}

variable "secret_values" {
  description = "Secret id to initial value. Values are sensitive and must come from an untracked variable file or CI environment."
  type        = map(string)
  sensitive   = true
}

variable "empty_secret_ids" {
  description = "Secret containers created without a Terraform-managed version, for values seeded out-of-band (OAuth client secrets)."
  type        = list(string)
  default     = []
}

variable "deployer_service_account" {
  description = "CI deployer service account allowed to read the E2E test-user password. Empty disables the grant."
  type        = string
  default     = ""
}
