terraform {
  required_version = ">= 1.11.0"
  required_providers {
    aws = { source = "hashicorp/aws", version = "~> 5.80" }
  }
}

provider "aws" {
  region = var.primary_region
  default_tags {
    tags = {
      Project     = "practise-buzz"
      Environment = local.env
      Stack       = "01-foundation"
      ManagedBy   = "Terraform"
    }
  }
}

provider "aws" {
  alias  = "dr"
  region = var.dr_region
  default_tags {
    tags = {
      Project     = "practise-buzz"
      Environment = local.env
      Stack       = "01-foundation"
      ManagedBy   = "Terraform"
      Role        = "DR"
    }
  }
}
