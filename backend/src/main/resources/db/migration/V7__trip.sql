-- US-13: a trip from unlock to its end at a dock: the berth it ended in, when, and its price in
-- cents (BR11, BR14). The row version lets a trip end only once.
create table trip (
  id uuid primary key,
  customer_id varchar(255) not null,
  boat_id uuid not null references boat (id),
  boat_type varchar(16) not null references boat_type (code),
  status varchar(16) not null check (status in ('IN_PROGRESS', 'ENDED')),
  started_at timestamptz not null,
  ended_at timestamptz,
  end_berth_id uuid references berth (id),
  price_cents integer check (price_cents >= 0),
  version bigint not null default 0);

create index trip_by_customer on trip (customer_id, status);
