-- US-26: the rules of use the client manager sets. One row; the checks mirror RulesOfUse:
-- the maximum trip is longer than the first overtime warning (BR12), and the hours leave more than
-- one reservation hold (BR8) between opening and closing, on the same day (BR6).
create table usage_rules (
  id uuid primary key,
  max_trip_minutes integer not null check (max_trip_minutes > 10),
  opens_at time not null,
  closes_at time not null,
  updated_at timestamptz not null,
  check (closes_at - opens_at > interval '15 minutes')
);
insert into usage_rules (id, max_trip_minutes, opens_at, closes_at, updated_at)
  values ('00000000-0000-4000-8000-000000000001', 90, '08:00', '22:00', now());

-- BR1: the minimum age of the driver of each boat type; never under 16.
create table boat_type_rules (
  type_code varchar(16) primary key references boat_type(code),
  min_driver_age integer not null check (min_driver_age >= 16)
);
insert into boat_type_rules (type_code, min_driver_age) values ('STANDARD', 18), ('XL', 21);
