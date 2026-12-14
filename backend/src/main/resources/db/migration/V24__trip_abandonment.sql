-- BRK-63 (BR15): a boat left stationary during a trip is abandoned. The trip remembers where and
-- since when its boat has been stationary (the anchor), when the end user was warned, and the
-- recovery fee it pays when the boat stopped outside a dock (BR15): Standard 2000 cents, XL 4000
-- cents. The fee is part of the price, so the breakdown adds up with it too. It is NOT NULL with a
-- default of 0, so the "whole" check over the six nullable breakdown columns is left as it is.
alter table trip
  add column stationary_since timestamptz,
  add column stationary_latitude double precision,
  add column stationary_longitude double precision,
  add column abandon_warned_at timestamptz,
  add column recovery_fee_cents integer not null default 0 check (recovery_fee_cents >= 0);

alter table trip drop constraint trip_price_breakdown_adds_up;
alter table trip add constraint trip_price_breakdown_adds_up
  check (unlock_cents is null
         or price_cents = unlock_cents + minutes_cents + overtime_cents + hold_fee_cents
                         + recovery_fee_cents);
