# Deploying JobPulse (production)

Single VM, Docker Compose, Caddy in front. Only Caddy publishes ports (80/443);
Postgres, Redis, RabbitMQ, the services and Actuator/Prometheus stay on internal
networks. Grafana/Prometheus servers are not deployed — scrape metrics from
inside the Compose network or over an SSH tunnel.

## VM sizing (VERIFY, 11 Dec 2026)

Spec section 22 assumes an Oracle Cloud Always Free ARM instance with at least
6 GB RAM (the stack is limited to roughly 4 GB of container memory plus the OS).
As of December 2026 Oracle's official Always Free documentation lists the ARM
shape (A1) at 1,500 OCPU-hours and 9,000 GB-hours per month — i.e. 2 OCPU and
12 GB RAM for a single always-on instance (the free allowance was reduced from
4 OCPU/24 GB in mid-2026). 2 OCPU/12 GB comfortably fits this stack. Check the
current Oracle docs again before provisioning; the free-tier terms change.

## 1. Firewall and DNS

- OCI security list / NSG: allow inbound TCP 22 (restrict source to your IP if
  possible), 80 and 443 from anywhere. Nothing else.
- Or with ufw on the VM:

      sudo ufw allow 22/tcp && sudo ufw allow 80/tcp && sudo ufw allow 443/tcp
      sudo ufw enable

- DNS: create an `A` record for your domain pointing at the VM's public IP.
  Caddy obtains and renews the TLS certificate automatically (ACME).
- Google OAuth: in the Google Cloud console, set the authorized redirect URI to
  `https://YOUR_DOMAIN/api/auth/callback/google`.

## 2. Prepare the VM

    sudo apt-get update && sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin git

(Or follow the current Docker Engine install docs for your distro.)

## 3. Clone and configure

    git clone <repo> jobpulse && cd jobpulse
    cp .env.example .env && chmod 600 .env
    nano .env        # fill every secret; blank/placeholder values fail at startup

Required secrets (startup fails fast if any is blank or a known dev default):
`INTERNAL_API_KEY`, `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`,
`JWT_PRIVATE_KEY_PATH`, `JWT_PUBLIC_KEY_PATH`, `AUTH_DB_PASSWORD`,
`RESUME_DB_PASSWORD`, `NOTIFY_DB_PASSWORD`, `REDIS_PASSWORD`,
`RABBITMQ_DEFAULT_PASS`, `RABBITMQ_PASSWORD_AUTH`, `RABBITMQ_PASSWORD_RESUME`,
`RABBITMQ_PASSWORD_AGGREGATOR`, `RABBITMQ_PASSWORD_NOTIFY`,
`UNSUBSCRIBE_SIGNING_KEY`, plus `DOMAIN`, `APP_BASE_URL` (=https://DOMAIN),
`SMTP_HOST` and `MAIL_FROM`.

Notes that bite on first boot:

- **JWT keys**: generate a key pair into `deploy/jwt-keys/` (mounted read-only
  at `/run/jwt` in the auth container):

      openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out deploy/jwt-keys/private.pem
      openssl rsa -pubout -in deploy/jwt-keys/private.pem -out deploy/jwt-keys/public.pem

- **RabbitMQ definitions**: `deploy/rabbitmq/definitions.json` contains password
  *hashes* generated for the development passwords. Before first boot, replace
  each `password_hash` with one for your production password, e.g.
  `docker run --rm rabbitmq:4.4-management-alpine rabbitmqctl hash_password '<password>'`.
  Definitions are only imported into an empty RabbitMQ data volume.
- **Postgres users/databases** are created by `deploy/postgres-init` only on a
  fresh Postgres volume. Changing passwords later needs `ALTER USER ...` (see
  runbook) — editing `.env` alone does nothing to an existing volume.

## 4. Build and start

    cd web && npm ci && npm run build && cd ..     # produces web/dist for Caddy
    cd deploy
    python3 scripts/scan-compose.py                # must pass before exposing ports
    COMPOSE_PARALLEL_LIMIT=1 docker compose up -d --build
    docker compose ps                              # all services healthy

Disk is tight on a small VM: build serially and prune afterwards
(`docker builder prune -a -f && docker image prune -f`).

Verify the edge:

    DOMAIN=YOUR_DOMAIN bash scripts/check-headers.sh   # headers + HTTP->HTTPS redirect

## 5. Backups

Nightly (cron on the VM):

    15 3 * * * cd /path/to/jobpulse && BACKUP_ENCRYPTION_KEY_FILE=/path/to/backup-key.txt BACKUP_REMOTE=rclone:your-remote:jobpulse bash deploy/scripts/backup.sh

`backup.sh` dumps every database (encrypted, gzip), exports RabbitMQ
definitions, uploads via rclone when `BACKUP_REMOTE` is set, and keeps the
newest 11 dumps per database (about 7 daily + 4 weekly). Store
`BACKUP_ENCRYPTION_KEY_FILE` (the openssl passphrase file) **off the VM** —
without it the backups are useless. Restore: see `docs/runbook.md`.

## 6. Local development

    docker compose -f deploy/docker-compose.yml -f deploy/docker-compose.dev.yml up -d

The dev override adds MailHog (SMTP on 1025, UI on 8025), publishes Postgres/
Redis/RabbitMQ-management/gateway ports for debugging, puts Caddy on
18080/18443, and switches services to the `dev` profile (enables `/dev/login`).
Never use the dev override in production.

## 7. Monitoring (Prometheus + Grafana)

Start the optional `monitoring` profile (from `deploy/`, with `.env` populated —
`GRAFANA_ADMIN_PASSWORD` is required):

    docker compose --profile monitoring up -d

This starts Prometheus, Grafana (provisioned datasource + 5 JobPulse dashboards),
node-exporter (host disk/CPU for the disk alert) and blackbox-exporter (TLS
certificate-expiry probe). Both UIs bind **localhost only** (`127.0.0.1:3000` and
`127.0.0.1:9090`); reach them through an SSH tunnel from your machine:

    ssh -L 3000:localhost:3000 -L 9090:localhost:9090 user@vm

Then open `http://localhost:3000` (Grafana admin, password from `.env`) or
`http://localhost:9090` (Prometheus).

Before starting, replace the `https://example.com` placeholder in
`deploy/prometheus/prometheus.yml` (job `blackbox-cert`) with `https://$DOMAIN` —
that target drives the `CertificateExpiringSoon` alert.

Notes: RabbitMQ's Prometheus endpoint (port 15692) needs no password — it is
reachable only inside the compose `app` network and is never published.
`deploy/scripts/scan-compose.py` validates the monitoring profile too, including
the localhost-bound port exception. Validate rule/config files after editing:

    docker run --rm --entrypoint promtool -v "$PWD/prometheus:/etc/prometheus:ro" \
      prom/prometheus:v3.5.0 check rules /etc/prometheus/alerts.yml
    docker run --rm --entrypoint promtool -v "$PWD/prometheus:/etc/prometheus:ro" \
      prom/prometheus:v3.5.0 check config /etc/prometheus/prometheus.yml
