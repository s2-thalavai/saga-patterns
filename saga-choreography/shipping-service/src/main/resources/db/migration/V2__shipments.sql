create table shipment (
    id               uuid primary key,
    order_id         uuid        not null unique,
    customer_id      varchar(50) not null,
    pincode          varchar(10) not null,
    status           varchar(20) not null,
    tracking_number  varchar(50),
    failure_reason   varchar(500),
    created_at       timestamptz not null,
    version          bigint      not null
);
