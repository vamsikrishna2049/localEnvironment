variable "env" {
  description = " Environment name (dev, qa, prod)."
  type        = string
}

variable "account_id" {
  description = " AWS account ID."
  type        = string
}

variable "region" {
  description = " AWS region"
  type        = string
  default     = "us-east-1"
}

resource "aws_kms_key" "env" {
  description             = "Dedicated KMS CMK for practise.buzz ${var.env}"
  deletion_window_in_days = 14
  enable_key_rotation     = true
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid       = "EnableRootAccountPermissions"
        Effect    = "Allow"
        Principal = { AWS = "arn:aws:iam::${var.account_id}:root" }
        Action    = "kms:*"
        Resource  = "*"
      },
      {
        Sid       = "AllowS3PublishToEncryptedSNS"
        Effect    = "Allow"
        Principal = { Service = "s3.amazonaws.com" }
        Action    = ["kms:GenerateDataKey*", "kms:Decrypt"]
        Resource  = "*"
        Condition = { StringEquals = { "aws:SourceAccount" = var.account_id } }
      },
      {
        Sid       = "AllowSNSEncryptionOperations"
        Effect    = "Allow"
        Principal = { Service = "sns.amazonaws.com" }
        Action    = ["kms:GenerateDataKey*", "kms:Decrypt"]
        Resource  = "*"
        Condition = { StringEquals = { "aws:SourceAccount" = var.account_id } }
      },
      {
        Sid       = "AllowCloudWatchLogsEncryption"
        Effect    = "Allow"
        Principal = { Service = "logs.${var.region}.amazonaws.com" }
        Action    = ["kms:Encrypt*", "kms:Decrypt*", "kms:ReEncrypt*", "kms:GenerateDataKey*", "kms:Describe*"]
        Resource  = "*"
        Condition = {
          ArnLike = { "kms:EncryptionContext:aws:logs:arn" = "arn:aws:logs:${var.region}:${var.account_id}:log-group:*" }
        }
      },
      {
        Sid       = "AllowAutoScalingServiceLinkedRoleUseOfKMSKey"
        Effect    = "Allow"
        Principal = { AWS = "arn:aws:iam::${var.account_id}:role/aws-service-role/autoscaling.amazonaws.com/AWSServiceRoleForAutoScaling" }
        Action = [
          "kms:Encrypt",
          "kms:Decrypt",
          "kms:ReEncrypt*",
          "kms:GenerateDataKey*",
          "kms:DescribeKey"
        ]
        Resource = "*"
      },
      {
        Sid       = "AllowAutoScalingServiceLinkedRoleCreateGrant"
        Effect    = "Allow"
        Principal = { AWS = "arn:aws:iam::${var.account_id}:role/aws-service-role/autoscaling.amazonaws.com/AWSServiceRoleForAutoScaling" }
        Action    = ["kms:CreateGrant"]
        Resource  = "*"
        Condition = {
          Bool = { "kms:GrantIsForAWSResource" = "true" }
        }
      }
    ]
  })
}

resource "aws_kms_alias" "env" {
  name          = "alias/practise-buzz-${var.env}"
  target_key_id = aws_kms_key.env.key_id
}

resource "aws_secretsmanager_secret" "order_db" {
  name                    = "${var.env}/order-service/db"
  kms_key_id              = aws_kms_key.env.arn
  recovery_window_in_days = 0
}

resource "aws_secretsmanager_secret" "inventory_db" {
  name                    = "${var.env}/inventory-service/db"
  kms_key_id              = aws_kms_key.env.arn
  recovery_window_in_days = 0
}

resource "aws_secretsmanager_secret" "oidc_config" {
  name                    = "${var.env}/shared/oidc"
  kms_key_id              = aws_kms_key.env.arn
  recovery_window_in_days = 0
}