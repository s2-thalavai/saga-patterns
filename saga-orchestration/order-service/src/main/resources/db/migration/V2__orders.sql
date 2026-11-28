create table orders (
    id               uuid primary key,
    customer_id      varchar(50)    not null,
    status           varchar(30)    not null,
    total_amount     numeric(12, 2) not null,
    ship_line1       varchar(200)   not null,
    ship_city        varchar(100)   not null,
    ship_pincode     varchar(10)    not null,
    tracking_number  varchar(50),
    failure_reason   varchar(500),
    created_at       timestamptz    not null,
    updated_at       timestamptz    not null,
    version          bigint         not null
);

create table order_item (
    id          uuid primary key,
    order_id    uuid           not null references orders (id) on delete cascade,
    sku         varchar(50)    not null,
    quantity    integer        not null check (quantity > 0),
    unit_price  numeric(12, 2) not null
);
create index idx_order_item_order on order_item (order_id);
