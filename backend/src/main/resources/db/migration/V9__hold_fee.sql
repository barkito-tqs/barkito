-- US-19: the hold fee of a reservation that ended without a trip (BR8) is a payment of the
-- reservation, recorded PENDING when the reservation ends and charged later off-session; a declined
-- charge becomes debt (BR2). A payment belongs to exactly one trip or one reservation.
alter table payment alter column trip_id drop not null;
alter table payment add column reservation_id uuid references reservation (id);

alter table payment drop constraint payment_kind_check;
alter table payment add constraint payment_kind_check
  check (kind in ('DEPOSIT', 'CAPTURE', 'RELEASE', 'CHARGE', 'HOLD_FEE'));

alter table payment drop constraint payment_status_check;
alter table payment add constraint payment_status_check
  check (status in ('PENDING', 'AUTHORISED', 'CAPTURED', 'RELEASED', 'FAILED'));

alter table payment add constraint payment_trip_or_reservation
  check ((trip_id is null) <> (reservation_id is null));

create unique index payment_one_hold_fee_per_reservation on payment (reservation_id)
  where kind = 'HOLD_FEE';
