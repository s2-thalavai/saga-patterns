create table saga_instance (
    id               uuid primary key,
    order_id         uuid           not null unique,
    customer_id      varchar(50)    not null,
    amount           numeric(12, 2) not null,
    ship_line1       varchar(200)   not null,
    ship_city        varchar(100)   not null,
    ship_pincode     varchar(10)    not null,
    state            varchar(30)    not null,
    payment_id       uuid,
    tracking_number  varchar(50),
    failure_reason   varchar(500),
    created_at       timestamptz    not null,
    updated_at       timestamptz    not null,
    version          bigint         not null
);
create index idx_saga_state on saga_instance (state);
