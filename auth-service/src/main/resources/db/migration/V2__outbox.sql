create table outbox_event (
    id            uuid primary key,
    type          text not null,
    payload       jsonb not null,
    created_at    timestamptz not null default now(),
    published_at  timestamptz
);
