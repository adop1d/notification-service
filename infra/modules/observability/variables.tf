variable "project_id" {
  type = string
}

variable "environment" {
  type = string
}

variable "labels" {
  type = map(string)
}

variable "notification_channels" {
  description = "Cloud Monitoring notification channel IDs for all alerts."
  type        = list(string)
  default     = []
}

variable "api_host" {
  description = "Public API host used by the HTTPS uptime check (no scheme)."
  type        = string
}
