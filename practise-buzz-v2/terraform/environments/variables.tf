variable "primary_region" {
  type    = string
  default = "us-east-1"
}

variable "dr_region" {
  type    = string
  default = "us-east-2"
}

variable "domain_name" {
  type    = string
  default = "practise.buzz"
}

variable "github_org" {
  type = string
}

variable "alert_email" {
  type = string
}

variable "vpc_cidr" {
  type    = string
  default = "10.10.0.0/16"
}

variable "db_instance_class" {
  type = string
}

variable "db_multi_az" {
  type = bool
}

variable "enable_dr_replica" {
  type    = bool
  default = false
}

variable "dr_db_subnet_group_name" {
  type    = string
  default = null
}

variable "dr_vpc_security_group_ids" {
  type    = list(string)
  default = null
}

variable "k8s_worker_desired" {
  type = number
}

variable "k8s_worker_instance_type" {
  type = string
}

variable "k8s_ami_id" {
  type    = string
  default = ""
}

variable "oidc_acm_certificate_arn" {
  type    = string
  default = ""
}

variable "k8s_control_plane_count" {
  type = number
  validation {
    condition     = contains([1, 3], var.k8s_control_plane_count)
    error_message = "k8s_control_plane_count must be 1 (dev) or 3 (HA etcd quorum)."
  }
}


variable "acm_domain_name" {
  type        = string
  description = "Domain name for the existing ACM certificate"
}