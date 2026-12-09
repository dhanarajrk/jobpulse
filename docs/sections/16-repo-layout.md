## 16. Repository Layout

```
job-finder/
  AGENTS.md
  pom.xml                      (parent, from Stage B)
  app/                         (Stage A single module)
  api-gateway/                 (Stage B)
  auth-service/
  resume-service/
  job-aggregator-service/
  matching-service/
  notification-service/
  common/                      (shared DTOs, event envelope; keep tiny)
  web/                         (React + Vite, JavaScript, Tailwind)
  deploy/
    docker-compose.yml         (core system; `--profile monitoring` adds Prometheus and Grafana)
    Caddyfile
    postgres-init/             (databases and least-privilege users)
    prometheus/                (prometheus.yml, alert rules)
    grafana/                   (provisioned datasource and dashboards)
    scripts/                   (backup.sh, restore.sh, smoke-test.sh, deploy.sh, rollback.sh)
  docs/
    runbook.md  auth.md  privacy.md  api.md  adr/
  .github/workflows/           (ci.yml, deploy.yml)
  .github/dependabot.yml
  README.md
```
