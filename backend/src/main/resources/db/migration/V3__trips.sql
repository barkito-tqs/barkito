create table reservation (
  id uuid primary key,
  customer_id varchar(255) not null,
  boat_id uuid not null references boat(id),
  boat_type varchar(16) not null references boat_type(code),
  status varchar(16) not null,
  created_at timestamptz not null,
  expires_at timestamptz not null,
  ended_at timestamptz);

create unique index reservation_one_active_per_customer on reservation (customer_id) where status = 'ACTIVE';
