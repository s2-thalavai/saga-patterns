-- Perf customers C-P0001..C-P0200 with large balances, so the happy path never runs out of money
-- and concurrent orders are spread over many wallets (one hot wallet row would serialise everything).
insert into customer_wallet (customer_id, balance, version)
select 'C-P' || lpad(g::text, 4, '0'), 1000000000.00, 0
from generate_series(1, 200) as g
on conflict (customer_id) do update set balance = excluded.balance;

-- C-1002 stays poor: used for the payment-failure share of the mix
update customer_wallet set balance = 500.00 where customer_id = 'C-1002';
