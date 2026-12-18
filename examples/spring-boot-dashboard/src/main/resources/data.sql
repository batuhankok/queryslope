insert into customers (id, name)
select x, 'Customer ' || x from system_range(1, 25);

insert into orders (id, reference, customer_id)
select x, 'B-' || (1000 + x), x from system_range(1, 25);
