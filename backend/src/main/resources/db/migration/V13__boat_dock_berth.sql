-- BRK-1263: telemetry reports the dock a boat is at, never the berth (fleet telemetry contract).
-- The berth is chosen by a person (the end user when a trip ends, the operator on activation) and
-- kept on the boat; dock_id is part of the latest reading.
-- No foreign key: a reading is stored as reported, even from a dock Barkito does not know.
alter table boat add column dock_id uuid;

update boat
set dock_id = berth.dock_id
from berth
where berth.id = boat.berth_id;

-- A boat on a trip is not moored, so it has no berth.
update boat set berth_id = null where state = 'IN_USE';

alter table boat add constraint boat_berth_fk foreign key (berth_id) references berth (id);

-- One boat at most per berth.
drop index boat_berth;
create unique index boat_berth on boat (berth_id) where berth_id is not null;
create index boat_dock on boat (dock_id);
