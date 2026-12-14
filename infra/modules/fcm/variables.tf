variable "project_id" {
  type = string
}

variable "sender_service_account" {
  description = "Service account that sends FCM messages (the worker KSA)."
  type        = string
}
