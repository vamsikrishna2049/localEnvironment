resource "aws_iam_policy" "wif_boundary" {
  name = "pb-wif-boundary-${var.env}"
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = "*", Resource = "*" },
      {
        Sid    = "DenyStaticKeysBoundaryRemovalAndKeyDeletion"
        Effect = "Deny"
        Action = [
          "iam:CreateUser",
          "iam:CreateAccessKey",
          "iam:CreateLoginProfile",
          "iam:DeleteRolePermissionsBoundary",
          "iam:PutRolePermissionsBoundary",
          "iam:DeletePolicy",
          "kms:ScheduleKeyDeletion",
          "kms:DisableKey"
        ]
        Resource = "*"
      },
      {
        Sid    = "DenyTrustPolicyTamperingOnWIFRoles"
        Effect = "Deny"
        Action = ["iam:UpdateAssumeRolePolicy"]
        Resource = [
          "arn:aws:iam::${var.account_id}:role/role-gha-*",
          "arn:aws:iam::${var.account_id}:role/role-eso-*"
        ]
      }
    ]
  })
}

resource "aws_iam_role" "eso" {
  name                 = "role-eso-${var.env}"
  max_session_duration = 3600
  permissions_boundary = aws_iam_policy.wif_boundary.arn
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Federated = var.k8s_oidc_provider_arn }
      Action    = "sts:AssumeRoleWithWebIdentity"
      Condition = {
        StringEquals = {
          "${var.k8s_oidc_issuer_host}:aud" = "sts.amazonaws.com"
          "${var.k8s_oidc_issuer_host}:sub" = "system:serviceaccount:external-secrets:eso-controller"
        }
      }
    }]
  })
}

resource "aws_iam_role_policy" "eso_secrets" {
  name = "eso-read-${var.env}-secrets-only"
  role = aws_iam_role.eso.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = ["secretsmanager:GetSecretValue", "secretsmanager:DescribeSecret"]
        Resource = "arn:aws:secretsmanager:${var.region}:${var.account_id}:secret:${var.env}/*"
      },
      { Effect = "Allow", Action = ["kms:Decrypt"], Resource = var.kms_key_arn }
    ]
  })
}

resource "aws_iam_role" "gha_tf_plan" {
  name                 = "role-gha-tf-plan-${var.env}"
  max_session_duration = 3600
  permissions_boundary = aws_iam_policy.wif_boundary.arn
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Federated = "arn:aws:iam::${var.account_id}:oidc-provider/token.actions.githubusercontent.com" }
      Action    = "sts:AssumeRoleWithWebIdentity"
      Condition = {
        StringEquals = {
          "token.actions.githubusercontent.com:aud" = "sts.amazonaws.com"
          "token.actions.githubusercontent.com:sub" = [
            "repo:${var.github_org}/practise-buzz-gitops:pull_request",
            "repo:${var.github_org}/practise-buzz-gitops:ref:refs/heads/main",
            "repo:${var.github_org}/practise-buzz-gitops:environment:${var.env}"
          ]
        }
      }
    }]
  })
}

resource "aws_iam_role_policy_attachment" "tf_plan_ro" {
  role       = aws_iam_role.gha_tf_plan.name
  policy_arn = "arn:aws:iam::aws:policy/ReadOnlyAccess"
}

resource "aws_iam_role" "gha_tf_apply" {
  name                 = "role-gha-tf-apply-${var.env}"
  max_session_duration = 3600
  permissions_boundary = aws_iam_policy.wif_boundary.arn
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Federated = "arn:aws:iam::${var.account_id}:oidc-provider/token.actions.githubusercontent.com" }
      Action    = "sts:AssumeRoleWithWebIdentity"
      Condition = {
        StringEquals = {
          "token.actions.githubusercontent.com:aud" = "sts.amazonaws.com"
          "token.actions.githubusercontent.com:sub" = "repo:${var.github_org}/practise-buzz-gitops:environment:${var.env}"
        }
      }
    }]
  })
}

resource "aws_iam_role_policy" "gha_tf_apply_scoped" {
  name = "pb-tf-apply-${var.env}-scoped"
  role = aws_iam_role.gha_tf_apply.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid    = "ScopedPlatformServices"
        Effect = "Allow"
        Action = [
          "ec2:*",
          "autoscaling:*",
          "elasticloadbalancing:*",
          "rds:*",
          "s3:*",
          "sns:*",
          "ecr:*",
          "kms:*",
          "secretsmanager:*",
          "cloudfront:*",
          "logs:*",
          "sts:GetCallerIdentity"
        ]
        Resource = "*"
      },
      {
        Sid    = "ScopedIAMForPlatformRoles"
        Effect = "Allow"
        Action = [
          "iam:Get*",
          "iam:List*",
          "iam:CreateRole",
          "iam:DeleteRole",
          "iam:PutRolePolicy",
          "iam:DeleteRolePolicy",
          "iam:AttachRolePolicy",
          "iam:DetachRolePolicy",
          "iam:CreatePolicy",
          "iam:CreatePolicyVersion",
          "iam:DeletePolicyVersion",
          "iam:CreateInstanceProfile",
          "iam:DeleteInstanceProfile",
          "iam:AddRoleToInstanceProfile",
          "iam:RemoveRoleFromInstanceProfile",
          "iam:CreateOpenIDConnectProvider",
          "iam:DeleteOpenIDConnectProvider",
          "iam:Tag*",
          "iam:Untag*"
        ]
        Resource = "*"
      },
      {
        Sid      = "ScopedPassRoleToComputeAndFlowLogs"
        Effect   = "Allow"
        Action   = ["iam:PassRole"]
        Resource = "*"
        Condition = {
          StringEquals = {
            "iam:PassedToService" = ["ec2.amazonaws.com", "vpc-flow-logs.amazonaws.com"]
          }
        }
      }
    ]
  })
}

resource "aws_iam_role" "gha_ecr_push" {
  count                = var.env == "dev" ? 1 : 0
  name                 = "role-gha-ecr-push"
  max_session_duration = 3600
  permissions_boundary = aws_iam_policy.wif_boundary.arn
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Federated = "arn:aws:iam::${var.account_id}:oidc-provider/token.actions.githubusercontent.com" }
      Action    = "sts:AssumeRoleWithWebIdentity"
      Condition = {
        StringEquals = {
          "token.actions.githubusercontent.com:aud" = "sts.amazonaws.com"
          "token.actions.githubusercontent.com:sub" = "repo:${var.github_org}/practise-buzz-apps:ref:refs/heads/main"
        }
      }
    }]
  })
}

resource "aws_iam_role_policy" "gha_ecr_push" {
  count = var.env == "dev" ? 1 : 0
  name  = "ecr-push-only"
  role  = aws_iam_role.gha_ecr_push[0].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["ecr:GetAuthorizationToken"], Resource = "*" },
      {
        Effect = "Allow"
        Action = [
          "ecr:BatchCheckLayerAvailability", "ecr:CompleteLayerUpload",
          "ecr:InitiateLayerUpload", "ecr:PutImage", "ecr:UploadLayerPart"
        ]
        Resource = var.ecr_repository_arns
      },
      {
        Effect   = "Allow"
        Action   = ["kms:GenerateDataKey", "kms:Decrypt", "kms:DescribeKey"]
        Resource = var.kms_key_arn
      }
    ]
  })
}

output "eso_role_arn" { value = aws_iam_role.eso.arn }
output "tf_plan_role_arn" { value = aws_iam_role.gha_tf_plan.arn }
output "tf_apply_role_arn" { value = aws_iam_role.gha_tf_apply.arn }
output "ecr_push_role_arn" { value = length(aws_iam_role.gha_ecr_push) > 0 ? aws_iam_role.gha_ecr_push[0].arn : "managed-in-dev-workspace" }
