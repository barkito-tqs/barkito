-- US-24: when a ticket was found past its SLA deadline (BR18); null while it is within it.
alter table ticket add column overdue_at timestamptz;
