CREATE TABLE candidate_profile (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL,
    profile_json jsonb NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_candidate_profile_owner_id ON candidate_profile (owner_id);
