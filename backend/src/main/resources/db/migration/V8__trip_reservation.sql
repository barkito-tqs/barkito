-- US-18: the reservation a trip started from, null for a trip unlocked without one. Its hold fee
-- is added to the price of the trip (BR8, BR11); a reservation becomes at most one trip.
alter table trip
  add column reservation_id uuid unique references reservation (id);
