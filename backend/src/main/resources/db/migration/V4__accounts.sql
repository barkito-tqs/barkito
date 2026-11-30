create table customer (
  id uuid primary key,
  idp_subject varchar(255) not null unique,
  gateway_customer_id varchar(255),
  payment_method_id varchar(255),
  payment_method_expiry date,
  debt_cents int not null default 0,
  check ((payment_method_id is null) = (payment_method_expiry is null)));
