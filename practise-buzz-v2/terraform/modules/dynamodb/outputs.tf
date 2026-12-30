output "table_name" {
  description = "DynamoDB table name."
  value       = aws_dynamodb_table.this.name
}

output "table_arn" {
  description = "DynamoDB table ARN."
  value       = aws_dynamodb_table.this.arn
}

output "vpc_endpoint_id" {
  description = "DynamoDB Gateway VPC Endpoint ID."
  value       = aws_vpc_endpoint.dynamodb.id
}
