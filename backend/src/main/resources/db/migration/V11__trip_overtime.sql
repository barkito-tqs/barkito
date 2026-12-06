-- BRK-65: a trip keeps the maximum duration it started with (BR12), when the end user was warned
-- before it and at it, and the breakdown of its price once it ends: the unlock fee, the minutes up
-- to the maximum, the overtime minutes past it and the hold fee of its reservation, in cents.
alter table trip add column max_minutes integer not null default 90 check (max_minutes > 0);
alter table trip add column warned_approaching_at timestamptz;
alter table trip add column warned_limit_at timestamptz;
alter table trip add column unlock_cents integer check (unlock_cents >= 0);
alter table trip add column normal_minutes integer check (normal_minutes >= 0);
alter table trip add column minutes_cents integer check (minutes_cents >= 0);
alter table trip add column overtime_minutes integer check (overtime_minutes >= 0);
alter table trip add column overtime_cents integer check (overtime_cents >= 0);
alter table trip add column hold_fee_cents integer check (hold_fee_cents >= 0);
