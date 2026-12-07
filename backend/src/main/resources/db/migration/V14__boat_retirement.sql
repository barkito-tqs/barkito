-- US-06: why a boat left the fleet for good; set only when it is RETIRED.
alter table boat add column retirement_reason varchar(16);
alter table boat add constraint boat_retirement_reason_check
  check (retirement_reason in ('IRREPARABLE', 'LOST', 'SUNK', 'STOLEN'));
