-- US-38: the problem an end user reported when ending a trip, kept on the boat's REPAIR ticket for
-- the Field Technician: a category and an optional note (null when the user wrote none).
alter table ticket
  add column reported_category varchar(16)
    check (reported_category in ('ENGINE', 'HULL', 'BATTERY', 'OTHER')),
  add column reported_note varchar(1000);
