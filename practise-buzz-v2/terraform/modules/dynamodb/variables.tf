variable "env" {
  description = "Environment name (dev, qa, prod)."
  type        = string
}

variable "region" {
  description = "AWS region for the DynamoDB Gateway VPC Endpoint."
  type        = string
}

variable "vpc_id" {
  description = "VPC ID to attach the DynamoDB Gateway VPC Endpoint to."
  type        = string
}

variable "private_route_table_ids" {
  description = "Private route table IDs to associate with the DynamoDB Gateway VPC Endpoint."
  type        = list(string)
}

variable "kms_key_arn" {
  description = "KMS CMK ARN for DynamoDB server-side encryption."
  type        = string
  default     = null
}

variable "table_name" {
  description = "Base name for the DynamoDB table."
  type        = string
  default     = "practise-buzz-state"
}
