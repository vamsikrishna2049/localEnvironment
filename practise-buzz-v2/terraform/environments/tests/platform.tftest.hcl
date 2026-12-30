mock_provider "aws" {}
mock_provider "aws" { alias = "dr" }

run "validate_prod_sizing" {
  command = plan
  variables {
    github_org               = "practise-buzz-org"
    alert_email              = "ops@practise.buzz"
    vpc_cidr                 = "10.30.0.0/16"
    db_instance_class        = "db.t4g.medium"
    db_multi_az              = true
    enable_dr_replica        = true
    k8s_control_plane_count  = 3
    k8s_worker_desired       = 3
    k8s_worker_instance_type = "m6i.large"
  }
  assert {
    condition     = var.k8s_control_plane_count == 3
    error_message = "Production requires 3 control-plane nodes for HA etcd quorum."
  }
}

run "reject_even_control_plane_count" {
  command = plan
  variables {
    github_org               = "practise-buzz-org"
    alert_email              = "ops@practise.buzz"
    vpc_cidr                 = "10.10.0.0/16"
    db_instance_class        = "db.t4g.micro"
    db_multi_az              = false
    k8s_control_plane_count  = 2
    k8s_worker_desired       = 2
    k8s_worker_instance_type = "t3.medium"
  }
  expect_failures = [var.k8s_control_plane_count]
}
