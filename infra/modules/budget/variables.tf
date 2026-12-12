variable "billing_account" {
  type = string
}

variable "project_id" {
  type = string
}

variable "environment" {
  type = string
}

variable "monthly_budget_usd" {
  type    = number
  default = 300
}

variable "notification_channels" {
  type    = list(string)
  default = []
}
