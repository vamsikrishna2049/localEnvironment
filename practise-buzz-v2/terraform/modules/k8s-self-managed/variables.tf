variable "env" {
  description = "Environment name (dev, qa, prod)."
  type        = string
}

variable "account_id" {
  description = "AWS account ID."
  type        = string
}

variable "region" {
  description = "Primary AWS region."
  type        = string
  default     = "us-east-1"
}

variable "vpc_id" {
  description = "VPC ID where cluster resources are deployed."
  type        = string
}

variable "private_subnet_ids" {
  description = "Private app subnet IDs for control plane, workers, and internal NLB."
  type        = list(string)
}

variable "kms_key_arn" {
  description = "KMS CMK ARN for EBS volume encryption."
  type        = string
}

variable "control_plane_count" {
  description = "Number of control-plane nodes (1 or 3)."
  type        = number
  validation {
    condition     = contains([1, 3], var.control_plane_count)
    error_message = "control_plane_count must be 1 or 3 for etcd quorum."
  }
}

variable "worker_desired" {
  description = "Desired worker node count."
  type        = number
}

variable "worker_instance_type" {
  description = "EC2 instance type for worker nodes."
  type        = string
}

variable "node_security_group_id" {
  description = "Security group ID attached to control plane and worker nodes."
  type        = string
}

variable "ami_id" {
  description = "Optional pinned AMI ID (falls back to latest Ubuntu 24.04 when empty)."
  type        = string
  default     = ""
}

variable "oidc_acm_certificate_arn" {
  description = "Optional ACM certificate ARN (us-east-1) for CloudFront OIDC TLS 1.2+."
  type        = string
  default     = ""
}

variable "access_logs_bucket_id" {
  description = "Optional S3 bucket ID for OIDC discovery bucket access logs."
  type        = string
  default     = ""
}

variable "control_plane_user_data" {
  description = "Optional cloud-init bootstrap script for control-plane nodes."
  type        = string
  default     = ""
}

variable "worker_user_data" {
  description = "Optional cloud-init bootstrap script for worker nodes."
  type        = string
  default     = ""
}