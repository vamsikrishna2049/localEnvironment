locals {
  env = terraform.workspace == "default" ? "dev" : terraform.workspace
}

data "aws_caller_identity" "current" {}

module "kms_secrets" {
  source     = "../../modules/kms-secrets"
  env        = local.env
  account_id = data.aws_caller_identity.current.account_id
  region     = var.primary_region
}

module "vpc" {
  source             = "../../modules/vpc"
  env                = local.env
  vpc_cidr           = var.vpc_cidr
  region             = var.primary_region
  kms_key_arn        = module.kms_secrets.kms_key_arn
  single_nat_gateway = local.env != "prod"
}

module "s3_lifecycle_sns" {
  source        = "../../modules/s3-lifecycle-sns"
  env           = local.env
  account_id    = data.aws_caller_identity.current.account_id
  kms_key_arn   = module.kms_secrets.kms_key_arn
  alert_email   = var.alert_email
  force_destroy = var.s3_force_destroy
  bucket_name   = var.s3_bucket_name
}

module "dns_acm" {
  source             = "../../modules/dns-acm"
  domain_name        = var.domain_name
  create_hosted_zone = var.create_hosted_zone
}

module "rds_postgres" {
  source                    = "../../modules/rds-postgres"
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

module "dynamodb" {
  source      = "../../modules/dynamodb"
  env         = local.env
  region      = var.primary_region
  vpc_id      = module.vpc.vpc_id
  kms_key_arn = module.kms_secrets.kms_key_arn
  table_name  = var.dynamodb_table_name
  private_route_table_ids = concat(
    module.vpc.private_app_route_table_ids,
    module.vpc.private_db_route_table_ids
  )
}
