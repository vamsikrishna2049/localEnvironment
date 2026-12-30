# practise.buzz v2

Hardened order-and-inventory microservices platform using Spring Boot 3.3.5 (Java 21), PostgreSQL 16 (schema-per-service), Nginx gateway, Helm/ArgoCD GitOps, NGINX Ingress canary rollouts, Kyverno, Falco, ESO, and AWS Terraform (single-account multi-workspace layout).

## Architecture Overview
- `inventory-service/` (`:8081`, prod mgmt `:9090`): Catalog & idempotent stock reservation/release owning `inventory` schema. Local/test-only JWT login endpoint under `@Profile({"local", "test"})`.
- `order-service/` (`:8082`, prod mgmt `:9090`): BOLA-scoped order lifecycle calling `inventory-service` via Resilience4j (`CircuitBreaker → Retry → Bulkhead`) with compensating release and short committed transactions.
- `frontend-dashboard/`: Unprivileged Nginx static UI (`nginxinc/nginx-unprivileged:1.27-alpine`).
- `charts/practise-buzz-service/` & `argocd/`: Helm chart with Argo Rollouts (`trafficRouting.nginx`), ExternalSecrets, PDB, HPA, and restricted NetworkPolicies.
- `security/`: ESO `ClusterSecretStore`, Falco rules, Kyverno Pod Security & Cosign signature + CycloneDX SBOM attestation verification.
- `terraform/`: Single-account AWS workspaces (`dev`, `qa`, `prod`). Shared ECR repositories and `role-gha-ecr-push` are managed in the `dev` workspace.

## Local Development
```bash
bash scripts/setup
bash scripts/build
bash scripts/deploy local
```
Open `http://localhost:8080`. Local demo accounts are configured via `.env` (never commit `.env`).

## Production Required Environment Variables
Both microservices require the following under `SPRING_PROFILES_ACTIVE=prod`:
- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`
- `OIDC_JWK_SET_URI`
- `OIDC_ISSUER_URI`
- `OIDC_AUDIENCE` (matches JWT `aud` claim or `client_id`)
- `MANAGEMENT_PORT` (defaults to `9090`)

For `local`/`test` profiles, `JWT_SECRET` must be at least 32 UTF-8 bytes (HS256 is explicitly pinned).

## CI/CD & GitOps Model
- App builds, tests, Trivy scans, Syft CycloneDX SBOM attestations, and keyless Cosign signing run in `practise-buzz-apps` (`.github/workflows/ci-devsecops.yml`).
- Immutable digests promote to `practise-buzz-gitops` (`values-qa-*.yaml`, then `values-prod-*.yaml`).
- Terraform validation, Checkov, native tests, PR read-only plans, and sequential workspace applies run via `.github/workflows/terraform-cicd.yml`.
