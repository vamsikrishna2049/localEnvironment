terraform {
  required_version = ">= 1.11.0"
  backend "s3" {
    bucket               = "tfstate-practise-buzz"
    key                  = "platform/terraform.tfstate"
    workspace_key_prefix = "env"
    region               = "us-east-1"
    encrypt              = true
    kms_key_id           = "alias/tfstate-practise-buzz"
    use_lockfile         = true
  }
}

# # 1. Create the S3 bucket (for us-east-1)
# aws s3api create-bucket --bucket tfstate-practise-buzz --region us-east-1

# # (If using a region other than us-east-1, add --create-bucket-configuration LocationConstraint=<YOUR-REGION>)

# # 2. Enable versioning so state history is protected
# aws s3api put-bucket-versioning \
#   --bucket tfstate-practise-buzz \
#   --versioning-configuration Status=Enabled

# # 3. Create the DynamoDB table for state locking (if your backend config specifies dynamodb_table)
# aws dynamodb create-table \
#   --table-name tfstate-practise-buzz-locks \
#   --attribute-definitions AttributeName=LockID,AttributeType=S \
#   --key-schema AttributeName=LockID,KeyType=HASH \
#   --billing-mode PAY_PER_REQUEST \
#   --region us-east-1