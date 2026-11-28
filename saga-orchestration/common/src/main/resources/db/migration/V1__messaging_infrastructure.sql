-- Shared by every service (shipped inside the common jar, picked up by Flyway from the classpath)
create table outbox_event (
    id            uuid primary key,
    aggregate_id  uuid          not null,
    topic         varchar(200)  not null,
    message_key   varchar(100)  not null,
    message_type  varchar(200)  not null,
    payload       varchar(8000) not null,
    created_at    timestamptz   not null,
    published_at  timestamptz,
    version       bigint        not null
);
create index idx_outbox_unpublished on outbox_event (created_at) where published_at is null;

create table processed_message (
    message_id    uuid primary key,
    processed_at  timestamptz not null,
    version       bigint      not null
);
