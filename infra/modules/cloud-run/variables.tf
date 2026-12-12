variable "project_id" {
  type = string
}

variable "environment" {
  type = string
}

variable "region" {
  type = string
}

variable "domain" {
  type = string
}

variable "dns_zone_name" {
  type = string
}

variable "image" {
  description = "Fully qualified frontend image digest, for example us-east1-docker.pkg.dev/project/notifications/frontend@sha256:..."
  type        = string
}

variable "environment_variables" {
  description = "Runtime configuration other than PORT. API_BASE_URL, WS_BASE_URL, AUTH_*."
  type        = map(string)
}

variable "labels" {
  type = map(string)
}
