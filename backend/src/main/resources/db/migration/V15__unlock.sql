-- US-12: each boat carries a QR code with its unlock code printed below it: six digits, unique,
-- never the boat code. Boats registered before this migration get a random code each.
alter table boat add column unlock_code varchar(6);

do $$
declare
  boat_row record;
  candidate varchar(6);
begin
  for boat_row in select id from boat loop
    loop
      candidate := lpad(floor(random() * 1000000)::int::text, 6, '0');
      exit when not exists (select 1 from boat where unlock_code = candidate);
    end loop;
    update boat set unlock_code = candidate where id = boat_row.id;
  end loop;
end $$;

alter table boat
  alter column unlock_code set not null,
  add constraint boat_unlock_code_unique unique (unlock_code),
  add constraint boat_unlock_code_digits check (unlock_code ~ '^[0-9]{6}$');

-- BR4: the number of people on board, at most the capacity of the boat type. Trips started before
-- this migration carried at least their driver.
alter table trip add column passengers integer not null default 1 check (passengers >= 1);

-- BR3: an account has at most one trip in progress; with reservation_one_active_per_customer and a
-- lock on the account, at most one active boat.
create unique index trip_one_in_progress_per_customer on trip (customer_id)
  where status = 'IN_PROGRESS';
