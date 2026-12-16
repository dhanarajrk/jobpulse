-- D1: jobs the user marked as applied, tracked until selected or not selected.
CREATE TABLE job_application (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL, -- no FK: app_user lives in auth_db (services never share a database)
    job_id text NOT NULL,
    title text NOT NULL,
    company text,
    location text,
    apply_url text,
    source text,
    profile_id uuid NOT NULL,
    profile_label text NOT NULL,
    status text NOT NULL DEFAULT 'WAITING_FOR_REPLY',
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX idx_job_application_owner_job ON job_application (owner_id, job_id);
CREATE INDEX idx_job_application_owner_created ON job_application (owner_id, created_at DESC);
