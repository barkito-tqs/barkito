-- US-29 (BRK-71): the dock a trip started from, the dock of the berth the boat left when it was
-- unlocked, so the user dashboard shows where each trip went from and to. Null for the trips that
-- started before this migration.
alter table trip add column start_dock_id uuid references dock (id);
