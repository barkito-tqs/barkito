-- US-28: the SLA deadline of each ticket type, set by the client manager (BR18). One row per type;
-- the checks mirror SlaDeadlines: every deadline is more than 0 minutes, and towing is closed after
-- the 30 minutes its technician has to be on site.
create table sla_deadline (
  ticket_type varchar(16) primary key check (ticket_type in ('TOW', 'CHARGE', 'RETURN', 'REPAIR')),
  deadline_minutes integer not null check (deadline_minutes > 0),
  updated_at timestamptz not null,
  check (ticket_type <> 'TOW' or deadline_minutes > 30)
);
insert into sla_deadline (ticket_type, deadline_minutes, updated_at) values
  ('TOW', 120, now()),
  ('CHARGE', 120, now()),
  ('RETURN', 240, now()),
  ('REPAIR', 1440, now());
