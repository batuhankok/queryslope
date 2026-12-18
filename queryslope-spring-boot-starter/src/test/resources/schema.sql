create table customers (id int primary key, name varchar(100));
create table orders (id int generated always as identity primary key, customer_id int);
insert into customers select x, 'Customer ' || x from system_range(1, 100);
insert into orders (customer_id) select x from system_range(1, 100);
