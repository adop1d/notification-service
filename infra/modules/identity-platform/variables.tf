variable "project_id" {
  type = string
}

variable "environment" {
  type = string
}

variable "authorized_domains" {
  description = "Domains allowed to redirect through Identity Platform (Cloud Run domain, localhost, Firebase domains)."
  type        = list(string)
}

variable "google_client_id" {
  description = "Public Google OAuth web client ID. The matching secret lives only in Secret Manager."
  type        = string
  default     = ""
}

variable "github_client_id" {
  description = "Public GitHub OAuth app client ID. The matching secret lives only in Secret Manager."
  type        = string
  default     = ""
}

variable "google_client_secret_name" {
  description = "Secret Manager secret id holding the Google OAuth client secret."
  type        = string
  default     = "notifications-google-oauth-client-secret"
}

variable "github_client_secret_name" {
  description = "Secret Manager secret id holding the GitHub OAuth client secret."
  type        = string
  default     = "notifications-github-oauth-client-secret"
}
