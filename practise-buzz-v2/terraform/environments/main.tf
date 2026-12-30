locals {
  env = terraform.workspace == "default" ? "dev" : terraform.workspace
}

data "aws_caller_identity" "current" {}

data "aws_acm_certificate" "main" {
  domain      = var.acm_domain_name
  statuses    = ["ISSUED"]
  most_recent = true
}

module "kms_secrets" {
  source     = "../modules/kms-secrets"
  env        = local.env
  account_id = data.aws_caller_identity.current.account_id
  region     = var.primary_region
}

module "vpc" {
  source             = "../modules/vpc"
  env                = local.env
  vpc_cidr           = var.vpc_cidr
  region             = var.primary_region
  kms_key_arn        = module.kms_secrets.kms_key_arn
  single_nat_gateway = local.env != "prod"
}

module "s3_lifecycle_sns" {
  source      = "../modules/s3-lifecycle-sns"
  env         = local.env
  account_id  = data.aws_caller_identity.current.account_id
  kms_key_arn = module.kms_secrets.kms_key_arn
  alert_email = var.alert_email
}

module "ecr_crr" {
  source       = "../modules/ecr-crr"
  env          = local.env
  account_id   = data.aws_caller_identity.current.account_id
  region       = var.primary_region
  kms_key_arn  = module.kms_secrets.kms_key_arn
  dr_region    = var.dr_region
  repositories = ["order-service", "inventory-service", "frontend-dashboard"]
}

module "k8s_self_managed" {
  source                   = "../modules/k8s-self-managed"
  env                      = local.env
  account_id               = data.aws_caller_identity.current.account_id
  region                   = var.primary_region
  vpc_id                   = module.vpc.vpc_id
  private_subnet_ids       = module.vpc.private_app_subnet_ids
  kms_key_arn              = module.kms_secrets.kms_key_arn
  control_plane_count      = var.k8s_control_plane_count
  worker_desired           = var.k8s_worker_desired
  worker_instance_type     = var.k8s_worker_instance_type
  node_security_group_id   = module.vpc.k8s_node_sg_id
  ami_id                   = var.k8s_ami_id
  oidc_acm_certificate_arn = var.oidc_acm_certificate_arn != "" ? var.oidc_acm_certificate_arn : data.aws_acm_certificate.main.arn
  access_logs_bucket_id    = module.s3_lifecycle_sns.access_logs_bucket_id
}

module "rds_postgres" {
  source                    = "../modules/rds-postgres"
  env                       = local.env
  vpc_id                    = module.vpc.vpc_id
  private_db_subnets        = module.vpc.private_db_subnet_ids
  allowed_sg_id             = module.vpc.k8s_node_sg_id
  kms_key_arn               = module.kms_secrets.kms_key_arn
  instance_class            = var.db_instance_class
  multi_az                  = var.db_multi_az
  enable_dr_replica         = var.enable_dr_replica
  dr_db_subnet_group_name   = var.dr_db_subnet_group_name
  dr_vpc_security_group_ids = var.dr_vpc_security_group_ids
  providers                 = { aws = aws, aws.dr = aws.dr }
}

module "iam_wif" {
  source                = "../modules/iam-wif"
  env                   = local.env
  account_id            = data.aws_caller_identity.current.account_id
  region                = var.primary_region
  github_org            = var.github_org
  kms_key_arn           = module.kms_secrets.kms_key_arn
  k8s_oidc_provider_arn = module.k8s_self_managed.oidc_provider_arn
  k8s_oidc_issuer_host  = module.k8s_self_managed.oidc_issuer_host
  ecr_repository_arns   = module.ecr_crr.repository_arns
}
