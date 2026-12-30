output "environment" { value = local.env }
output "kms_key_arn" { value = module.kms_secrets.kms_key_arn }

output "vpc_id" { value = module.vpc.vpc_id }
output "public_subnet_ids" { value = module.vpc.public_subnet_ids }
output "private_app_subnet_ids" { value = module.vpc.private_app_subnet_ids }
output "private_db_subnet_ids" { value = module.vpc.private_db_subnet_ids }
output "private_app_route_table_ids" { value = module.vpc.private_app_route_table_ids }
output "private_db_route_table_ids" { value = module.vpc.private_db_route_table_ids }
output "k8s_node_sg_id" { value = module.vpc.k8s_node_sg_id }

output "s3_logs_bucket" { value = module.s3_lifecycle_sns.logs_bucket_name }
output "s3_access_logs_bucket_id" { value = module.s3_lifecycle_sns.access_logs_bucket_id }
output "sns_lifecycle_topic_arn" { value = module.s3_lifecycle_sns.sns_topic_arn }

output "route53_zone_id" { value = module.dns_acm.zone_id }
output "acm_certificate_arn" { value = module.dns_acm.certificate_arn }

output "rds_endpoint" { value = module.rds_postgres.rds_endpoint }

output "dynamodb_table_name" { value = module.dynamodb.table_name }
output "dynamodb_table_arn" { value = module.dynamodb.table_arn }
output "dynamodb_vpc_endpoint_id" { value = module.dynamodb.vpc_endpoint_id }
