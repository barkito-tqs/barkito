-- US-11: why a reservation ended without becoming a trip, the hold fee it pays in cents (BR8,
-- BR10), and the row version that lets only one of a cancel, the expiry and a fault end it.
alter table reservation
  add column end_reason varchar(32),
  add column hold_fee_cents integer check (hold_fee_cents >= 0),
  add column version bigint not null default 0;

create index reservation_active_by_expiry on reservation (expires_at) where status = 'ACTIVE';
