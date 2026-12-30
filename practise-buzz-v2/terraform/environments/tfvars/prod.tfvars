
github_org               = "practise.buzz"
alert_email              = "vamsi@gmail.com"
vpc_cidr                 = "10.20.0.0/16"
db_instance_class        = "db.t4g.small"
db_multi_az              = false # false for Dev and QA, true for Prod
enable_dr_replica        = false
k8s_control_plane_count  = 3
k8s_worker_desired       = 2
k8s_worker_instance_type = "t3.medium"
k8s_ami_id               = "ami-0864a011ed449f3f0"
acm_domain_name          = "practise.buzz"
