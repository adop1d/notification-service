# Infrastructure policies

`notifications.rego` runs against `terraform show -json` plan output before
apply. It enforces FR-009, FR-010, FR-023, FR-029, FR-038, and the production
HA requirement.

```sh
terraform -chdir=infra/envs/staging plan -out=staging.tfplan
terraform -chdir=infra/envs/staging show -json staging.tfplan > staging.plan.json
conftest test --policy infra/policies staging.plan.json
```

Policy tests (no cloud access needed):

```sh
opa test infra/policies
```

The staging plan must pass these policies and receive human review before
T033. Cloud apply and plan remain blocked until real GCP credentials exist.
