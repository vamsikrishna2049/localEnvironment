variable "domain_name" {
  description = "Primary DNS domain name for the Route53 hosted zone and ACM certificate."
  type        = string
}

variable "create_hosted_zone" {
  description = "Set true to create a new Route53 hosted zone; false to look up an existing public hosted zone."
  type        = bool
  default     = false
}

variable "subject_alternative_names" {
  description = "Optional SANs for the ACM certificate (defaults to wildcard subdomain)."
  type        = list(string)
  default     = []
}
