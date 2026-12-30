variable "env" { type = string }
variable "account_id" { type = string }
variable "region" { type = string }
variable "github_org" { type = string }
variable "kms_key_arn" { type = string }
variable "k8s_oidc_provider_arn" { type = string }
variable "k8s_oidc_issuer_host" { type = string }
variable "ecr_repository_arns" { type = list(string) }
