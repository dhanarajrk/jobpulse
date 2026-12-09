## 12. Data Model

PostgreSQL via Flyway. One instance, one database and one least-privilege user per service. In Stage A all tables live in one database.

```
auth_db
  app_user(id uuid pk, google_sub text unique, email text, name text, created_at, last_login_at)
  refresh_token(id uuid pk, user_id uuid, family_id uuid, token_hash text unique, expires_at, revoked_at, created_at)
  outbox_event(id uuid pk, type text, payload jsonb, created_at, published_at)      -- Stage B, section 21.5

resume_db
  candidate_profile(id uuid pk, owner_id uuid, profile_json jsonb, created_at, updated_at)   -- index on owner_id

notify_db
  saved_search(id uuid pk, owner_id uuid, owner_email text, name text, profile_snapshot jsonb, search_params jsonb,
               digest_enabled bool, last_run_at, created_at)
  digest_log(saved_search_id uuid, job_id text, sent_at, primary key (saved_search_id, job_id))
  processed_message(message_id uuid pk, processed_at)                              -- consumer idempotency
```

Retention:
- Profiles (including stored `contact` details) are kept until the user deletes them or deletes the account. Maximum 5 per user. In tasks A1 to A9 (before login) `owner_id` is an anonymous session id and profiles older than 24 hours are deleted; A10 removes that.
- A saved search stores a profile snapshot so a digest still works if the profile is later edited or deleted; account deletion removes it.
- Refresh tokens are deleted after expiry. `processed_message` rows older than 14 days are deleted. `digest_log` rows older than 90 days are deleted.
- Redis holds search state (1 hour), job caches (15 minutes) and tailor results (1 hour). It is never the only copy of anything important.
