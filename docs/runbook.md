# Runbook

## Replay a dead-lettered message (DLQ)

Queues: `digest.requested`, `email.send`, `resume.user-deleted`,
`notify.user-deleted`, `aggregator.user-deleted` — every queue has a `<queue>.dlq`
dead-letter queue fed by the
`jobfinder.dlx` exchange. A message lands there after 3 failed attempts (manual ack +
`basicNack(tag, false, false)`).

1. **Inspect.** Management UI is internal-network only — from a container or host on the
   Compose network, e.g. `docker compose exec rabbitmq rabbitmqctl list_queues name messages`
   and check the relevant `.dlq`. Use the management UI (port 15672, internal) or
   `rabbitmqctl get` to read one message body without consuming the rest.
2. **Fix the cause first** (bad data in Postgres, downstream down, mail server fixed).
   Replaying before the fix just dead-letters it again.
3. **Republish the unchanged body** to the original destination:
   - `digest.requested` / `email.send`: default exchange `""`, routing key = queue name.
   - `user.deleted`: exchange `jobfinder.events`, routing key `user.deleted`.
4. **Check idempotency.** Notification workers record the envelope `messageId` in
   `processed_message` only after successful handling (or when the saved search is gone),
   so a dead-lettered message normally has no row and replays cleanly. If a row exists for
   that `messageId`, delete it before replaying — otherwise the worker will skip the message.
   `email.send` republication is also deduped by a deterministic message id derived from the
   `digest.requested` message id, so a redelivered digest cannot send a second email.
5. **Verify.** Watch the queue drain and confirm the effect: `digest_log` row for
   `email.send`, saved searches gone for `user.deleted`.
6. **Pure garbage does not get replayed.** A poison message that is not valid JSON/envelope
   (e.g. sent by hand to test the DLQ) should be dropped from the `.dlq`, not republished.

Notes: messages are at-least-once; consumers are idempotent via `processed_message`.
`processed_message` rows older than 14 days are eligible for cleanup (not yet automated).

## RabbitMQ unavailable

Uploads, searches and tailoring do not use RabbitMQ and keep working. Account deletion
still completes: auth-service writes the `outbox_event` row in the same transaction and
`OutboxRelay` publishes it every 30 s once the broker confirms, so digests and purges
resume when RabbitMQ returns. Look for unpublished `outbox_event` rows to see the backlog.

## Changing RabbitMQ definitions

`deploy/rabbitmq/definitions.json` is imported only into an empty data directory. After
changing users, permissions, exchanges or queues, remove the volume
(`docker compose down` + delete `rabbitmq-data`, or start a fresh volume) and boot again;
then verify with `rabbitmqctl list_users` (expect no `guest`) and `list_queues`.

## Backups and restore (B4)

Nightly: `deploy/scripts/backup.sh` dumps `auth_db`, `resume_db` and `notify_db`
(gzip + AES-256-CBC encrypted with the key file in `BACKUP_ENCRYPTION_KEY_FILE`),
exports RabbitMQ definitions, optionally uploads with rclone (`BACKUP_REMOTE`),
and keeps the newest 11 dumps per database (7 daily + 4 weekly).

Restore one or more dumps (requires the key file):

    CONFIRM_RESTORE=yes BACKUP_ENCRYPTION_KEY_FILE=/path/to/backup-key.txt \
      bash deploy/scripts/restore.sh deploy/backups/auth_db-YYYYMMDD-HHMMSS.sql.gz.enc

**Restore test record — 11 Dec 2026, PASS.** Local dev stack (prod compose +
dev override): created marker table `b4_restore_marker` with row `B4-OK` in
`auth_db`, ran `backup.sh`, dropped the table, ran `restore.sh` on the
`auth_db` dump; the row was back. Also verified: security headers + HTTP→HTTPS
308 redirect via `check-headers.sh`, and least-privilege DB access (connecting
as `auth_user` to `resume_db` is rejected with "permission denied for database").

## Rotating secrets

1. Update `.env` (mode 600) on the VM.
2. Postgres passwords: `postgres-init` only runs on a fresh volume, so also run
   `ALTER USER <user> WITH PASSWORD '<new>'` via
   `docker compose exec postgres psql -U postgres`.
3. RabbitMQ passwords: update the hashes in `deploy/rabbitmq/definitions.json`
   (`rabbitmqctl hash_password`) and recreate the `rabbitmq-data` volume — or
   use `rabbitmqctl change_password` on the live broker (lost on volume reset).
4. JWT keys: generate a new pair into `deploy/jwt-keys/`, restart auth-service.
   Existing sessions are invalidated (users log in again); that is expected.
5. `INTERNAL_API_KEY`, `UNSUBSCRIBE_SIGNING_KEY`, `REDIS_PASSWORD`: change in
   `.env` and restart the affected services (`docker compose up -d`).

## TLS certificate problems

Caddy renews automatically. If HTTPS fails: check DNS `A` record points at the
VM, ports 80/443 are open in the OCI security list **and** ufw, then read
`docker compose logs caddy`.

## Deploy (GitHub Actions, B6)

On every push to `main`, `.github/workflows/deploy.yml` builds multi-arch
(`linux/amd64`, `linux/arm64`) images for the six Java services, tags them
with the commit SHA and pushes them to GHCR
(`ghcr.io/<owner>/jobpulse-<service>:<sha>`). A deploy job behind the
`production` GitHub Environment approval then SSHes to the VM (secrets
`VM_HOST`, `VM_USER`, `VM_SSH_KEY`, `VM_DEPLOY_PATH`) and runs
`deploy/scripts/deploy.sh <sha>`, which:

1. records the previous `IMAGE_TAG` from `.env` and sets the new tag,
2. rebuilds `web/dist` in a `node:22-alpine` container when it is missing or stale,
3. `docker compose pull && docker compose up -d` (serial, `COMPOSE_PARALLEL_LIMIT=1`),
4. runs `deploy/scripts/smoke-test.sh` (unauthenticated `/api/me` and
   `/api/profiles/{id}` must return 401 through Caddy, plus security-header
   checks).

If the smoke test fails, `deploy.sh` restores the previous `IMAGE_TAG`,
pulls and starts it again, and exits non-zero — the GitHub run goes red.
First-time VM setup: `docker login ghcr.io` with a token that can read the
packages (or make the GHCR packages public), and a checkout of this repo on
`main` at `VM_DEPLOY_PATH` with `deploy/.env` (mode 600) populated; see
`docs/deploy.md`. Manual deploy without GitHub: run the same script by hand
with any previously pushed tag, e.g. `bash deploy/scripts/deploy.sh <sha>`.

## Rollback

The release unit is the image tag (commit SHA) in `IMAGE_TAG`:

    bash deploy/scripts/deploy.sh <previous-sha>

This pulls the previous images, restarts, and smoke-tests them (rolling
further back automatically if that tag also fails its smoke test — to the
tag recorded before this rollback). Flyway migrations are forward-only and
backward compatible (spec 22.2), so an older image works with the newer
schema; never edit an applied migration. Database-level recovery is the
backup restore below, not a rollback.

To re-run an older release from GitHub instead: find its SHA in the GHCR
package versions (or the Actions run that built it) and run the manual
command above on the VM.

## Interview demo without a VM (Cloudflare Tunnel)

Status (Dec 2026): no Oracle Cloud VM is available, so the deployed-VM path in
`deploy.yml` is **not in use yet** — its deploy job fails fast on the missing
`VM_SSH_KEY` secret, which is expected. CI on `main` is fully green
(run 48896724027 @ `9a2fb92`); consider disabling the Deploy workflow in the
GitHub Actions UI until a VM exists so `main` stays green.

Demo from the local machine instead (100% free: `cloudflared` quick tunnels
need no account). **Chosen demo path (Dec 2026): local stack + quick tunnel.**
The GitHub Student Pack → DigitalOcean droplet route below is only a fallback
if an always-on public link is ever needed:

1. Start the stack locally (README local run; dev compose publishes the
   gateway on `http://localhost:8080`).
2. Install `cloudflared` (`winget install --id Cloudflare.cloudflared`) and run
   `cloudflared tunnel --url http://localhost:8080`. It prints an
   `https://<random>.trycloudflare.com` URL — it **changes on every run**.
3. Open that URL for the demo. For login reliability use the dev fake login
   (`/dev/login`, dev profile). Real Google login through a quick tunnel
   needs the tunnel origin registered as an authorized redirect URI in Google
   Cloud Console **for that session** (`<origin>/api/auth/callback/google`),
   because the random hostname changes.
4. A stable URL needs a named tunnel on a domain you own in Cloudflare
   (free Zero Trust plan; the domain itself is the only possible cost).

Alternative if GitHub Student Pack verification is available: its
DigitalOcean credit runs a real droplet 24/7 — then use the normal SSH path
above (add `VM_HOST`/`VM_USER`/`VM_SSH_KEY`/`VM_DEPLOY_PATH` secrets,
configure the `production` environment reviewer, approve the deploy job).

Reading CI job logs (agent note): job-log download requires an authenticated
GitHub token (fine-grained PAT with Actions read). Locally it is stored as the
Windows **user** env var `GITHUB_TOKEN`; in PowerShell read it via
`[Environment]::GetEnvironmentVariable('GITHUB_TOKEN','User')` (a running
OpenCode process does not inherit it automatically). Never print or commit it.

## Stack will not start in production

Services fail fast at startup when a required secret is blank or still a dev
default — the error names the missing variable(s) (never values). Check `.env`
is in `deploy/` (Compose reads it next to the compose file) and `chmod 600`.
