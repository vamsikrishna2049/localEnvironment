variable "env" { type = string }
variable "account_id" { type = string }
variable "kms_key_arn" { type = string }
variable "alert_email" { type = string }
variable "force_destroy" {
  type        = bool
  description = "Allow Terraform to empty and delete S3 buckets on destroy."
  default     = true
}
variable "bucket_name" {
  type        = string
  description = "Optional explicit name for the primary S3 bucket. Defaults to pb-logs-artifacts-<env>-<account_id>."
  default     = null
}

resource "aws_s3_bucket" "access_logs" {
  bucket        = "pb-s3-access-logs-${var.env}-${var.account_id}"
  force_destroy = var.force_destroy
}

resource "aws_s3_bucket_versioning" "access_logs" {
  bucket = aws_s3_bucket.access_logs.id
  versioning_configuration { status = "Enabled" }
}

resource "aws_s3_bucket_public_access_block" "access_logs" {
  bucket                  = aws_s3_bucket.access_logs.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_server_side_encryption_configuration" "access_logs" {
  bucket = aws_s3_bucket.access_logs.id
  rule {
    apply_server_side_encryption_by_default { sse_algorithm = "AES256" }
  }
}

resource "aws_s3_bucket_policy" "access_logs" {
  bucket = aws_s3_bucket.access_logs.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid       = "AllowS3ServerAccessLogDelivery"
        Effect    = "Allow"
        Principal = { Service = "logging.s3.amazonaws.com" }
        Action    = "s3:PutObject"
        Resource = [
          "${aws_s3_bucket.access_logs.arn}/logs-artifacts/*",
          "${aws_s3_bucket.access_logs.arn}/oidc-discovery/*"
        ]
        Condition = {
          StringEquals = { "aws:SourceAccount" = var.account_id }
        }
      },
      {
        Sid       = "DenyInsecureTransport"
        Effect    = "Deny"
        Principal = "*"
        Action    = "s3:*"
        Resource  = [aws_s3_bucket.access_logs.arn, "${aws_s3_bucket.access_logs.arn}/*"]
        Condition = { Bool = { "aws:SecureTransport" = "false" } }
      }
    ]
  })
}

resource "aws_s3_bucket_lifecycle_configuration" "access_logs" {
  bucket = aws_s3_bucket.access_logs.id
  rule {
    id     = "expire-access-logs"
    status = "Enabled"
    filter {}
    expiration { days = 90 }
    abort_incomplete_multipart_upload { days_after_initiation = 7 }
  }
}

resource "aws_s3_bucket" "logs_artifacts" {
  bucket        = coalesce(var.bucket_name, "pb-logs-artifacts-${var.env}-${var.account_id}")
  force_destroy = var.force_destroy
}

resource "aws_s3_bucket_public_access_block" "logs_artifacts" {
  bucket                  = aws_s3_bucket.logs_artifacts.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_versioning" "logs_artifacts" {
  bucket = aws_s3_bucket.logs_artifacts.id
  versioning_configuration { status = "Enabled" }
}

resource "aws_s3_bucket_logging" "logs_artifacts" {
  bucket        = aws_s3_bucket.logs_artifacts.id
  target_bucket = aws_s3_bucket.access_logs.id
  target_prefix = "logs-artifacts/"
  depends_on    = [aws_s3_bucket_policy.access_logs]
}

resource "aws_s3_bucket_server_side_encryption_configuration" "logs_artifacts" {
  bucket = aws_s3_bucket.logs_artifacts.id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm     = "aws:kms"
      kms_master_key_id = var.kms_key_arn
    }
    bucket_key_enabled = true
  }
}

resource "aws_s3_bucket_policy" "logs_artifacts_tls" {
  bucket = aws_s3_bucket.logs_artifacts.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Sid       = "DenyInsecureTransport"
      Effect    = "Deny"
      Principal = "*"
      Action    = "s3:*"
      Resource  = [aws_s3_bucket.logs_artifacts.arn, "${aws_s3_bucket.logs_artifacts.arn}/*"]
      Condition = { Bool = { "aws:SecureTransport" = "false" } }
    }]
  })
}

resource "aws_s3_bucket_lifecycle_configuration" "logs_artifacts" {
  bucket = aws_s3_bucket.logs_artifacts.id
  rule {
    id     = "tiered-archive-and-expire"
    status = "Enabled"
    filter {}
    transition {
      days          = 60
      storage_class = "STANDARD_IA"
    }
    transition {
      days          = 90
      storage_class = "ONEZONE_IA"
    }
    expiration { days = 120 }
    noncurrent_version_expiration { noncurrent_days = 120 }
    abort_incomplete_multipart_upload { days_after_initiation = 7 }
  }
}

resource "aws_sns_topic" "lifecycle_alerts" {
  name              = "pb-s3-lifecycle-alerts-${var.env}"
  kms_master_key_id = var.kms_key_arn
}

resource "aws_sns_topic_subscription" "email" {
  topic_arn = aws_sns_topic.lifecycle_alerts.arn
  protocol  = "email"
  endpoint  = var.alert_email
}

resource "aws_sns_topic_policy" "allow_s3" {
  arn = aws_sns_topic.lifecycle_alerts.arn
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "s3.amazonaws.com" }
      Action    = "SNS:Publish"
      Resource  = aws_sns_topic.lifecycle_alerts.arn
      Condition = { ArnLike = { "aws:SourceArn" = aws_s3_bucket.logs_artifacts.arn } }
    }]
  })
}

resource "aws_s3_bucket_notification" "expiration_alert" {
  bucket = aws_s3_bucket.logs_artifacts.id
  topic {
    topic_arn = aws_sns_topic.lifecycle_alerts.arn
    events    = ["s3:LifecycleExpiration:*"]
  }
  depends_on = [aws_sns_topic_policy.allow_s3]
}

output "logs_bucket_name" { value = aws_s3_bucket.logs_artifacts.bucket }
output "access_logs_bucket_id" { value = aws_s3_bucket.access_logs.id }
output "sns_topic_arn" { value = aws_sns_topic.lifecycle_alerts.arn }
