# ADR-0001: Microservices behind a single API gateway

Status: accepted (Stage B, B1). Phase 2 does not change this shape.

## Context

Stage A was a single module with packages (`resume`, `jobs`, `matching`,
`auth`, `notify`) talking through interfaces. The spec's production rules
(one database user per service, per-service RabbitMQ users, least-privilege
containers) need real service boundaries.

## Decision

Split into `auth-service`, `resume-service`, `job-aggregator-service`,
`matching-service`, `notification-service` plus `api-gateway` (Spring Cloud
Gateway) and a shared `common` module. Each service owns one PostgreSQL
database. Services talk to each other only through documented `/internal`
REST APIs (mTLS-equivalent: shared `INTERNAL_API_KEY`, gateway strips those
headers/traffic at the edge) and RabbitMQ events. The gateway is the only
entry point: JWT validation, CORS, rate limiting, routing.

## Consequences

- Deploys and scaling are per-service; a failing source/service degrades one
  path, not the app.
- Cross-service changes need contract care (see the digest and
  account-deletion flows in `docs/SYSTEM_DESIGN.md`).
- More moving parts locally — mitigated by one Compose file for the whole stack.
