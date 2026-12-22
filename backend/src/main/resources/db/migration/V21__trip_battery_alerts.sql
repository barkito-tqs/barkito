-- US-08 (BRK-49), BR7: when the end user was warned of a low battery during the trip and when the
-- operators were alerted, so each is sent once per trip, even across a restart.
alter table trip
  add column low_battery_warned_at timestamptz,
  add column operator_alerted_at timestamptz;
