-- US-17: every money movement of a trip's deposit (BR13) and of the charge for what exceeds it (BR2).
create table payment (
  id uuid primary key,
  customer_id uuid not null references customer (id),
  trip_id uuid not null,
  kind varchar(16) not null check (kind in ('DEPOSIT', 'CAPTURE', 'RELEASE', 'CHARGE')),
  status varchar(16) not null check (status in ('AUTHORISED', 'CAPTURED', 'RELEASED', 'FAILED')),
  amount_cents integer not null check (amount_cents >= 0),
  gateway_reference varchar(255),
  created_at timestamptz not null);

create unique index payment_one_deposit_per_trip on payment (trip_id) where kind = 'DEPOSIT';
