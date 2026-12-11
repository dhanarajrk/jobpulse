# ADR-0006: CI/CD — SHA-tagged GHCR images, approved SSH deploy, smoke-test rollback

Status: accepted (B6).

## Context

Production is one small VM running Docker Compose behind Caddy (spec 22).
Deploys must be reproducible, reviewable and reversible without manual
`docker build` on the VM, and a bad release must not stay up.

## Decision

- **CI** (`.github/workflows/ci.yml`, PRs + `main`): backend build/unit/
  Testcontainers tests with a JaCoCo 70% line gate (per-module, plus an
  aggregate gate; see `common/pom.xml` for why `common` is exempt
  per-module), frontend tests + build, CodeQL, dependency review, gitleaks,
  and a Trivy scan (fail on fixed HIGH/CRITICAL) of every service image.
- **Release/deploy** (`.github/workflows/deploy.yml`, merge to `main`):
  multi-arch images (amd64+arm64) tagged with the commit SHA are pushed to
  GHCR. A deploy job in the `production` GitHub Environment (approval
  required) SSHes to the VM and runs `deploy/scripts/deploy.sh <sha>`.
- **Deploy script**: sets `IMAGE_TAG=<sha>` in `.env`, rebuilds the frontend
  when stale, `docker compose pull && up -d`, then
  `deploy/scripts/smoke-test.sh`. On smoke failure it restores the previous
  `IMAGE_TAG`, redeploys it and exits non-zero. Rollback = deploy the
  previous SHA tag (Flyway migrations are forward-only/backward compatible).
- Dependabot watches Maven, npm, GitHub Actions and the Dockerfiles weekly.

## Consequences

- Every production image is traceable to exactly one commit; deploys need no
  build tooling on the VM beyond Docker (frontend builds in a node container).
- Failed smoke tests auto-rollback, but only the *previous* tag is known to
  `.env` — deeper rollbacks are a manual `deploy.sh <older-sha>` (runbook).
- The VM needs one-time GHCR pull access (`docker login ghcr.io` or public
  packages); the workflow itself never holds VM secrets beyond SSH.
