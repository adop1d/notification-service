variable "project_id" {
  type = string
}

variable "environment" {
  type = string
}

variable "base_domain" {
  type = string
}

variable "dns_zone_name" {
  type = string
}

variable "labels" {
  type = map(string)
}
