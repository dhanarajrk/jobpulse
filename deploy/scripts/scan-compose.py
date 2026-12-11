#!/usr/bin/env python3
"""Scan the production compose file for spec 22 violations (B4 test).

Renders `docker compose config --format json` (dummy values are injected for
any required-but-unset env vars) and fails when:
  - anything besides caddy publishes a port publicly (127.0.0.1-bound monitoring
    ports are allowed), or caddy publishes a port other than 80/443
  - a java/caddy service runs as root, lacks cap_drop ALL, or has a writable rootfs
  - any service lacks a memory limit, restart policy or log rotation
  - an image is untagged or uses :latest
  - the data network is not internal

Vendor infra (postgres/redis/rabbitmq) is exempt from user/cap_drop/read_only:
their entrypoints must start as root to initialise and then drop privileges.
"""
import json
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
COMPOSE = os.path.join(HERE, "..", "docker-compose.yml")

DUMMY_ENV = {
    "DOMAIN": "example.com", "APP_BASE_URL": "https://example.com",
    "POSTGRES_ADMIN_PASSWORD": "dummy", "AUTH_DB_PASSWORD": "dummy",
    "RESUME_DB_PASSWORD": "dummy", "NOTIFY_DB_PASSWORD": "dummy",
    "REDIS_PASSWORD": "dummy", "RABBITMQ_DEFAULT_PASS": "dummy",
    "RABBITMQ_PASSWORD_AUTH": "dummy", "RABBITMQ_PASSWORD_RESUME": "dummy",
    "RABBITMQ_PASSWORD_AGGREGATOR": "dummy", "RABBITMQ_PASSWORD_NOTIFY": "dummy",
    "INTERNAL_API_KEY": "dummy", "GOOGLE_CLIENT_ID": "dummy",
    "GOOGLE_CLIENT_SECRET": "dummy", "UNSUBSCRIBE_SIGNING_KEY": "dummy",
    "SMTP_HOST": "smtp.example.com", "MAIL_FROM": "jobpulse@example.com",
    "GRAFANA_ADMIN_PASSWORD": "dummy", "IMAGE_TAG": "testsha",
}

JAVA_AND_CADDY = ["auth-service", "resume-service", "job-aggregator-service",
                  "matching-service", "notification-service", "api-gateway", "caddy"]


def main() -> int:
    env = dict(os.environ)
    for k, v in DUMMY_ENV.items():
        env.setdefault(k, v)
    proc = subprocess.run(
        ["docker", "compose", "--profile", "monitoring", "-f", COMPOSE, "config", "--format", "json"],
        capture_output=True, text=True, env=env)
    if proc.returncode != 0:
        print("FAIL: docker compose config failed:\n" + proc.stderr)
        return 1
    cfg = json.loads(proc.stdout)
    services = cfg.get("services", {})
    errors = []

    for name, svc in services.items():
        for p in svc.get("ports", []) or []:
            published = str(p.get("published", ""))
            # Localhost-bound ports (127.0.0.1, e.g. monitoring profile) are not public.
            localhost_only = p.get("host_ip") == "127.0.0.1"
            if name != "caddy" and not localhost_only:
                errors.append(f"{name}: publishes port {published} (only caddy may, or 127.0.0.1-bound)")
            if name == "caddy" and published not in ("80", "443"):
                errors.append(f"{name}: publishes unexpected port {published}")

        image = svc.get("image")
        if image and (":" not in image.rsplit("/", 1)[-1] or image.endswith(":latest")):
            errors.append(f"{name}: image {image} is not pinned to a tag")

        if svc.get("restart") != "unless-stopped":
            errors.append(f"{name}: restart policy is not unless-stopped")
        logging = svc.get("logging") or {}
        if (logging.get("options") or {}).get("max-size") is None:
            errors.append(f"{name}: log rotation not configured")
        limits = (((svc.get("deploy") or {}).get("resources") or {}).get("limits") or {})
        if not limits.get("memory"):
            errors.append(f"{name}: no memory limit")

        if name in JAVA_AND_CADDY:
            user = str(svc.get("user", ""))
            if user in ("", "0", "root"):
                errors.append(f"{name}: runs as root (user={user!r})")
            if "ALL" not in (svc.get("cap_drop") or []):
                errors.append(f"{name}: cap_drop ALL missing")
            if svc.get("read_only") is not True:
                errors.append(f"{name}: root filesystem is not read-only")
        if "no-new-privileges:true" not in (svc.get("security_opt") or []):
            errors.append(f"{name}: no-new-privileges missing")

    data_net = (cfg.get("networks") or {}).get("data") or {}
    if data_net.get("internal") is not True:
        errors.append("data network must be internal:true")

    if errors:
        print("Compose scan FAILED:")
        for e in errors:
            print(" - " + e)
        return 1
    print(f"Compose scan OK: {len(services)} services, only caddy publishes 80/443 publicly "
          "(localhost-bound monitoring ports allowed), limits/restart/logging everywhere, "
          "java+caddy non-root/read-only/cap_drop.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
