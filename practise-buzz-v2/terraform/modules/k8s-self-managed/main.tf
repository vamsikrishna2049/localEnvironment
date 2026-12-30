resource "aws_s3_bucket" "oidc_discovery" {
  bucket        = "pb-k8s-oidc-${var.env}-${var.account_id}"
  force_destroy = true
}

resource "aws_s3_bucket_logging" "oidc_discovery" {
  bucket        = aws_s3_bucket.oidc_discovery.id
  target_bucket = var.access_logs_bucket_id
  target_prefix = "oidc-discovery/"
}

resource "aws_s3_bucket_public_access_block" "oidc_discovery" {
  bucket                  = aws_s3_bucket.oidc_discovery.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_versioning" "oidc_discovery" {
  bucket = aws_s3_bucket.oidc_discovery.id
  versioning_configuration { status = "Enabled" }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "oidc_discovery" {
  bucket = aws_s3_bucket.oidc_discovery.id
  rule {
    apply_server_side_encryption_by_default { sse_algorithm = "AES256" }
  }
}

resource "aws_cloudfront_origin_access_control" "oidc" {
  name                              = "oac-k8s-oidc-${var.env}"
  origin_access_control_origin_type = "s3"
  signing_behavior                  = "always"
  signing_protocol                  = "sigv4"
}

resource "aws_cloudfront_distribution" "oidc" {
  enabled = true
  origin {
    domain_name              = aws_s3_bucket.oidc_discovery.bucket_regional_domain_name
    origin_id                = "s3-oidc"
    origin_access_control_id = aws_cloudfront_origin_access_control.oidc.id
  }
  default_cache_behavior {
    allowed_methods        = ["GET", "HEAD"]
    cached_methods         = ["GET", "HEAD"]
    target_origin_id       = "s3-oidc"
    viewer_protocol_policy = "https-only"
    forwarded_values {
      query_string = false
      cookies {
        forward = "none"
      }
    }
  }
  restrictions {
    geo_restriction {
      restriction_type = "none"
    }
  }
  viewer_certificate {
    cloudfront_default_certificate = var.oidc_acm_certificate_arn == ""
    acm_certificate_arn            = var.oidc_acm_certificate_arn != "" ? var.oidc_acm_certificate_arn : null
    ssl_support_method             = var.oidc_acm_certificate_arn != "" ? "sni-only" : null
    minimum_protocol_version       = var.oidc_acm_certificate_arn != "" ? "TLSv1.2_2021" : "TLSv1"
  }
}

resource "aws_s3_bucket_policy" "oidc_oac" {
  bucket = aws_s3_bucket.oidc_discovery.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid       = "AllowCloudFrontOACReadOnly"
        Effect    = "Allow"
        Principal = { Service = "cloudfront.amazonaws.com" }
        Action    = "s3:GetObject"
        Resource  = "${aws_s3_bucket.oidc_discovery.arn}/*"
        Condition = { StringEquals = { "AWS:SourceArn" = aws_cloudfront_distribution.oidc.arn } }
      },
      {
        Sid       = "DenyInsecureTransport"
        Effect    = "Deny"
        Principal = "*"
        Action    = "s3:*"
        Resource  = [aws_s3_bucket.oidc_discovery.arn, "${aws_s3_bucket.oidc_discovery.arn}/*"]
        Condition = { Bool = { "aws:SecureTransport" = "false" } }
      }
    ]
  })
}

resource "aws_iam_openid_connect_provider" "k8s" {
  url             = "https://${aws_cloudfront_distribution.oidc.domain_name}"
  client_id_list  = ["sts.amazonaws.com"]
  thumbprint_list = ["9e99a48a9960b14926bb7f3b02e22da2b0ab7280"]
}

resource "aws_iam_role" "k8s_node" {
  name = "role-k8s-node-${var.env}"
  assume_role_policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{ Effect = "Allow", Principal = { Service = "ec2.amazonaws.com" }, Action = "sts:AssumeRole" }]
  })
}

resource "aws_iam_role_policy_attachment" "ssm" {
  role       = aws_iam_role.k8s_node.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
}

resource "aws_iam_role_policy_attachment" "ecr_ro" {
  role       = aws_iam_role.k8s_node.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonEC2ContainerRegistryReadOnly"
}

# Single-account AWS: allows nodes in dev/qa/prod to decrypt shared KMS-encrypted ECR layers.
resource "aws_iam_role_policy" "ecr_kms_decrypt" {
  name = "ecr-kms-decrypt-${var.env}"
  role = aws_iam_role.k8s_node.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = ["kms:Decrypt", "kms:DescribeKey"]
      Resource = "arn:aws:kms:${var.region}:${var.account_id}:key/*"
      Condition = {
        StringEquals = {
          "kms:ViaService"    = "ecr.${var.region}.amazonaws.com"
          "kms:CallerAccount" = var.account_id
        }
      }
    }]
  })
}

resource "aws_iam_instance_profile" "k8s_node" {
  name = "ip-k8s-node-${var.env}"
  role = aws_iam_role.k8s_node.name
}

data "aws_ami" "ubuntu" {
  most_recent = true
  owners      = ["099720109477"]
  filter {
    name   = "name"
    values = ["ubuntu/images/hvm-ssd-gp3/ubuntu-noble-24.04-amd64-server-*"]
  }
}

locals {
  selected_ami_id = var.ami_id != "" ? var.ami_id : data.aws_ami.ubuntu.id
}

resource "aws_lb" "k8s_api" {
  name               = "nlb-k8s-api-${var.env}"
  internal           = true
  load_balancer_type = "network"
  subnets            = var.private_subnet_ids
}

resource "aws_lb_target_group" "k8s_api" {
  name     = "tg-k8s-api-${var.env}"
  port     = 6443
  protocol = "TCP"
  vpc_id   = var.vpc_id
  health_check {
    protocol            = "TCP"
    port                = "6443"
    healthy_threshold   = 3
    unhealthy_threshold = 3
    interval            = 30
  }
}

resource "aws_lb_listener" "k8s_api" {
  load_balancer_arn = aws_lb.k8s_api.arn
  port              = 6443
  protocol          = "TCP"
  default_action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.k8s_api.arn
  }
}

resource "aws_launch_template" "k8s_control_plane" {
  name_prefix            = "lt-k8s-cp-${var.env}-"
  image_id               = local.selected_ami_id
  instance_type          = "t3.medium"
  update_default_version = true
  user_data              = var.control_plane_user_data != "" ? base64encode(var.control_plane_user_data) : null
  iam_instance_profile { name = aws_iam_instance_profile.k8s_node.name }
  monitoring { enabled = true }
  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = 1
  }
  block_device_mappings {
    device_name = "/dev/sda1"
    ebs {
      volume_size = 50
      volume_type = "gp3"
      encrypted   = true
      kms_key_id  = var.kms_key_arn
    }
  }
  vpc_security_group_ids = [var.node_security_group_id]
}

resource "aws_autoscaling_group" "k8s_control_plane" {
  name                = "asg-k8s-cp-${var.env}"
  desired_capacity    = var.control_plane_count
  min_size            = var.control_plane_count
  max_size            = var.control_plane_count
  vpc_zone_identifier = var.private_subnet_ids
  target_group_arns   = [aws_lb_target_group.k8s_api.arn]
  launch_template {
    id      = aws_launch_template.k8s_control_plane.id
    version = aws_launch_template.k8s_control_plane.default_version
  }
}

resource "aws_launch_template" "k8s_worker" {
  name_prefix            = "lt-k8s-worker-${var.env}-"
  image_id               = local.selected_ami_id
  instance_type          = var.worker_instance_type
  update_default_version = true
  user_data              = var.worker_user_data != "" ? base64encode(var.worker_user_data) : null
  iam_instance_profile { name = aws_iam_instance_profile.k8s_node.name }
  monitoring { enabled = true }
  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = 1
  }
  block_device_mappings {
    device_name = "/dev/sda1"
    ebs {
      volume_size = 50
      volume_type = "gp3"
      encrypted   = true
      kms_key_id  = var.kms_key_arn
    }
  }
  vpc_security_group_ids = [var.node_security_group_id]
}

resource "aws_autoscaling_group" "k8s_workers" {
  name                = "asg-k8s-workers-${var.env}"
  desired_capacity    = var.worker_desired
  min_size            = var.worker_desired
  max_size            = var.worker_desired + 3
  vpc_zone_identifier = var.private_subnet_ids
  launch_template {
    id      = aws_launch_template.k8s_worker.id
    version = aws_launch_template.k8s_worker.default_version
  }
}

output "oidc_provider_arn" { value = aws_iam_openid_connect_provider.k8s.arn }
output "oidc_issuer_host" { value = aws_cloudfront_distribution.oidc.domain_name }
output "oidc_issuer_url" { value = "https://${aws_cloudfront_distribution.oidc.domain_name}" }
output "k8s_api_nlb_dns" { value = aws_lb.k8s_api.dns_name }
