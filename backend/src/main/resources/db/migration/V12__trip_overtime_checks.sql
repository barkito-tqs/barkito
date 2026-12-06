-- BRK-65: the trips already stored got the default maximum of 90 minutes in V11; the default is
-- dropped, so every new trip states the maximum of the rules in force when it starts. The maximum
-- must leave room for the warning 10 minutes before it. The price breakdown is stored whole or not
-- at all, and adds up to the price of the trip.
alter table trip alter column max_minutes drop default;
alter table trip add constraint trip_max_minutes_after_warning check (max_minutes > 10);
alter table trip add constraint trip_price_breakdown_whole
  check (num_nulls(unlock_cents, normal_minutes, minutes_cents, overtime_minutes, overtime_cents,
                   hold_fee_cents) in (0, 6));
alter table trip add constraint trip_price_breakdown_adds_up
  check (unlock_cents is null
         or price_cents = unlock_cents + minutes_cents + overtime_cents + hold_fee_cents);
