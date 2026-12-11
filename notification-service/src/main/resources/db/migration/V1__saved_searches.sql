-- A11: saved searches and digest tracking (notify_db in Stage A tables-in-one-database).
CREATE TABLE saved_search (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL, -- no FK: app_user lives in auth_db (services never share a database)
    owner_email text,
    name text NOT NULL,
    profile_snapshot jsonb NOT NULL,
    search_params jsonb NOT NULL,
    digest_enabled boolean NOT NULL DEFAULT true,
    last_run_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_saved_search_owner_id ON saved_search (owner_id);
CREATE INDEX idx_saved_search_due ON saved_search (digest_enabled, last_run_at);

CREATE TABLE digest_log (
    saved_search_id uuid NOT NULL REFERENCES saved_search(id) ON DELETE CASCADE,
    job_id text NOT NULL,
    sent_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (saved_search_id, job_id)
);
