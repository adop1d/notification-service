variable "project_id" {
  type = string
}

variable "environment" {
  type = string
}

variable "region" {
  type = string
}

variable "network_id" {
  type = string
}

variable "labels" {
  type = map(string)
}

variable "ha" {
  type    = bool
  default = false
}

variable "deletion_protection" {
  type    = bool
  default = true
}

variable "app_tier" {
  type    = string
  default = "db-custom-2-7680"
}

variable "temporal_tier" {
  type    = string
  default = "db-custom-2-7680"
}

variable "disk_size_gb" {
  type    = number
  default = 50
}
