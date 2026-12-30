variable "primary_region" {
  description = "Primary AWS region."
  type        = string
  default     = "us-east-1"
}

variable "dr_region" {
  description = "Disaster recovery AWS region."
  type        = string
  default     = "us-west-2"
}

variable "vpc_cidr" {
  description = "CIDR block for the foundation VPC."
  type        = string
}

variable "alert_email" {
  description = "Email address for S3 lifecycle SNS alerts."
  type        = string
}

variable "s3_force_destroy" {
  description = "Allow Terraform to empty and delete S3 buckets on destroy."
  type        = bool
  default     = true
}

variable "s3_bucket_name" {
  description = "Explicit name for the primary S3 bucket."
  type        = string
  default     = "practise.buzz"
}

variable "domain_name" {
  description = "Route53 hosted zone and ACM certificate domain name."
  type        = string
}

variable "create_hosted_zone" {
  description = "Create a new Route53 hosted zone instead of looking up an existing one."
  type        = bool
  default     = false
}

variable "db_instance_class" {
  description = "RDS PostgreSQL instance class."
  type        = string
  default     = "db.t4g.small"
}

variable "db_multi_az" {
  description = "Enable Multi-AZ for RDS PostgreSQL."
  type        = bool
  default     = false
}

variable "enable_dr_replica" {
  description = "Enable cross-region RDS DR read replica."
  type        = bool
  default     = false
}

variable "dr_db_subnet_group_name" {
  description = "DR DB subnet group name (required when enable_dr_replica is true)."
  type        = string
  default     = null
}

variable "dr_vpc_security_group_ids" {
  description = "DR VPC security group IDs (required when enable_dr_replica is true)."
  type        = list(string)
  default     = null
}

variable "dynamodb_table_name" {
  description = "Base name for the DynamoDB table."
  type        = string
  default     = "practise-buzz-state"
}
