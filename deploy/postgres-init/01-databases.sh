#!/bin/sh
# One database + least-privilege user per service DB (B1). Runs once on a fresh postgres volume.
set -e
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres <<-EOSQL
    CREATE USER ${AUTH_DB_USER:-auth_user} WITH PASSWORD '${AUTH_DB_PASSWORD:-auth_user}';
    CREATE USER ${RESUME_DB_USER:-resume_user} WITH PASSWORD '${RESUME_DB_PASSWORD:-resume_user}';
    CREATE USER ${NOTIFY_DB_USER:-notify_user} WITH PASSWORD '${NOTIFY_DB_PASSWORD:-notify_user}';
    CREATE DATABASE auth_db OWNER ${AUTH_DB_USER:-auth_user};
    CREATE DATABASE resume_db OWNER ${RESUME_DB_USER:-resume_user};
    CREATE DATABASE notify_db OWNER ${NOTIFY_DB_USER:-notify_user};
    -- Least privilege (spec 22.1): only the owning service user may connect to its database.
    REVOKE CONNECT ON DATABASE auth_db FROM PUBLIC;
    REVOKE CONNECT ON DATABASE resume_db FROM PUBLIC;
    REVOKE CONNECT ON DATABASE notify_db FROM PUBLIC;
EOSQL
