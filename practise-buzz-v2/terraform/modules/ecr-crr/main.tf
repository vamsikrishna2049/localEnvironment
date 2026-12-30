
data "aws_caller_identity" "current" {}

# Single-account AWS layout: shared ECR repositories are owned by the dev workspace
# (matching role-gha-ecr-push) to prevent RepositoryAlreadyExists collisions in qa/prod.
resource "aws_ecr_repository" "this" {
  for_each             = var.env == "dev" ? toset(var.repositories) : toset([])
  name                 = "practise-buzz/${each.key}"
  image_tag_mutability = "IMMUTABLE"
  encryption_configuration {
    encryption_type = "KMS"
    kms_key         = var.kms_key_arn
  }
  image_scanning_configuration { scan_on_push = true }
}

resource "aws_ecr_lifecycle_policy" "this" {
  for_each   = var.env == "dev" ? toset(var.repositories) : toset([])
  repository = aws_ecr_repository.this[each.key].name
  policy = jsonencode({
    rules = [
      {
        rulePriority = 1
        description  = "Expire untagged images older than 14 days"
        selection = {
          tagStatus   = "untagged"
          countType   = "sinceImagePushed"
          countUnit   = "days"
          countNumber = 14
        }
        action = { type = "expire" }
      },
      {
        rulePriority = 2
        description  = "Retain last 20 images"
        selection = {
          tagStatus   = "any"
          countType   = "imageCountMoreThan"
          countNumber = 20
        }
        action = { type = "expire" }
      }
    ]
  })
}

resource "aws_ecr_replication_configuration" "dr" {
  count = var.env == "prod" ? 1 : 0
  replication_configuration {
    rule {
      destination {
        region      = var.dr_region
        registry_id = data.aws_caller_identity.current.account_id
      }
    }
  }
}

output "repository_arns" {
  value = [for name in var.repositories : "arn:aws:ecr:${var.region}:${var.account_id}:repository/practise-buzz/${name}"]
}
