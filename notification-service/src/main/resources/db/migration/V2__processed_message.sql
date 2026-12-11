create table processed_message (
    message_id   uuid primary key,
    processed_at timestamptz not null default now()
);
