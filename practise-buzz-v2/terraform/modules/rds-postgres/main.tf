terraform {
  required_providers {
    aws = { source = "hashicorp/aws", configuration_aliases = [aws.dr] }
  }
}

variable "env" { type = string }
variable "vpc_id" { type = string }
variable "private_db_subnets" { type = list(string) }
variable "allowed_sg_id" { type = string }
variable "kms_key_arn" { type = string }
variable "instance_class" { type = string }
variable "multi_az" { type = bool }
variable "enable_dr_replica" { type = bool }
variable "enable_iam_auth" {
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

resource "aws_db_subnet_group" "this" {
  name       = "dbsub-practise-buzz-${var.env}"
  subnet_ids = var.private_db_subnets
}

resource "aws_security_group" "rds" {
  name        = "rds-practise-buzz-sg-${var.env}"
  description = "Allow PostgreSQL 5432 strictly from K8s worker nodes"
  vpc_id      = var.vpc_id
  ingress {
    from_port       = 5432
    to_port         = 5432
    protocol        = "tcp"
    security_groups = [var.allowed_sg_id]
  }
}

resource "aws_db_instance" "postgres" {
  identifier                          = "rds-practise-buzz-${var.env}"
  engine                              = "postgres"
  engine_version                      = "16.12"
  instance_class                      = var.instance_class
  allocated_storage                   = 20
  max_allocated_storage               = 100
  storage_type                        = "gp3"
  storage_encrypted                   = true
  kms_key_id                          = var.kms_key_arn
  db_name                             = "practise_buzz"
  username                            = "pb_admin"
  manage_master_user_password         = true
  master_user_secret_kms_key_id       = var.kms_key_arn
  multi_az                            = var.multi_az
  publicly_accessible                 = false
  db_subnet_group_name                = aws_db_subnet_group.this.name
  vpc_security_group_ids              = [aws_security_group.rds.id]
  backup_retention_period             = var.env == "prod" ? 35 : 7
  deletion_protection                 = var.env == "prod"
  skip_final_snapshot                 = var.env != "prod"
  final_snapshot_identifier           = var.env == "prod" ? "rds-practise-buzz-prod-final" : null
  copy_tags_to_snapshot               = true
  enabled_cloudwatch_logs_exports     = ["postgresql", "upgrade"]
  iam_database_authentication_enabled = var.enable_iam_auth
}

resource "aws_kms_key" "dr_rds" {
  count                   = var.enable_dr_replica ? 1 : 0
  provider                = aws.dr
  description             = "DR KMS CMK for RDS replica practise.buzz ${var.env}"
  deletion_window_in_days = 14
  enable_key_rotation     = true
}

resource "aws_db_instance" "dr_replica" {
  count                     = var.enable_dr_replica ? 1 : 0
  provider                  = aws.dr
  identifier                = "rds-practise-buzz-${var.env}-dr"
  replicate_source_db       = aws_db_instance.postgres.arn
  instance_class            = var.instance_class
  storage_encrypted         = true
  kms_key_id                = aws_kms_key.dr_rds[0].arn
  db_subnet_group_name      = var.dr_db_subnet_group_name
  vpc_security_group_ids    = var.dr_vpc_security_group_ids
  publicly_accessible       = false
  backup_retention_period   = 7
  deletion_protection       = var.env == "prod"
  skip_final_snapshot       = var.env != "prod"
  final_snapshot_identifier = var.env == "prod" ? "rds-practise-buzz-${var.env}-dr-final" : null
  copy_tags_to_snapshot     = true
  lifecycle {
    precondition {
      condition     = var.dr_db_subnet_group_name != null && var.dr_vpc_security_group_ids != null
      error_message = "dr_db_subnet_group_name and dr_vpc_security_group_ids must be set when enable_dr_replica is true."
    }
  }
}

output "rds_endpoint" { value = aws_db_instance.postgres.endpoint }
