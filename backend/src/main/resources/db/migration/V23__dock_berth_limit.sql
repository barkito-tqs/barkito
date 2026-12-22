-- US-27 (BRK-69): how many boats the client lets moor at each dock (BR14). It is apart from
-- berth.in_service, which says whether one berth works. Every dock starts with the number of its
-- physical berths, so nothing changes until the client manager lowers it.
alter table dock add column berth_limit int;

update dock
set berth_limit = (select count(*) from berth where berth.dock_id = dock.id);

alter table dock alter column berth_limit set not null;
alter table dock add constraint dock_berth_limit_not_negative check (berth_limit >= 0);
