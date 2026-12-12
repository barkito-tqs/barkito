-- US-25: when the Field Technician arrived on site for a TOW ticket, and when the ticket missed its
-- on-site target (BR18).
alter table ticket add column arrived_at timestamptz;
alter table ticket add column on_site_overdue_at timestamptz;
