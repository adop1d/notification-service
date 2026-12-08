variable "project_id" {
  type = string
}

variable "environment" {
  type = string
}

variable "region" {
  type = string
}

variable "labels" {
  type = map(string)
}

variable "reader_members" {
  description = "IAM members allowed to pull images (for example the GKE node service account)."
  type        = list(string)
  default     = []
}

variable "writer_members" {
  description = "IAM members allowed to push images (for example the GitHub deployer service account)."
  type        = list(string)
  default     = []
}
