variable "env" { type = string }
variable "account_id" { type = string }
variable "region" { type = string }
variable "kms_key_arn" { type = string }
variable "dr_region" { type = string }
variable "repositories" { type = list(string) }
