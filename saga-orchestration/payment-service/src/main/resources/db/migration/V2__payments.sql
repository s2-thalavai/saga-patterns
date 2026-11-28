create table customer_wallet (
    customer_id  varchar(50) primary key,
    balance      numeric(12, 2) not null check (balance >= 0),
    version      bigint         not null
);

create table payment (
    id              uuid primary key,
    order_id        uuid           not null unique,
    customer_id     varchar(50)    not null,
    amount          numeric(12, 2) not null,
    status          varchar(20)    not null,
    failure_reason  varchar(500),
    created_at      timestamptz    not null,
    updated_at      timestamptz    not null,
    version         bigint         not null
);

-- Demo customers: C-1001 is rich (happy path), C-1002 is nearly broke (payment failure path)
insert into customer_wallet (customer_id, balance, version) values
    ('C-1001', 100000.00, 0),
    ('C-1002',    500.00, 0);
