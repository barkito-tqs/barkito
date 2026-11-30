create table boat_type (code varchar(16) primary key, capacity int not null);
insert into boat_type (code, capacity) values ('STANDARD', 5), ('XL', 10);

create table dock (
  id uuid primary key,
  name varchar(64) not null,
  district varchar(64),
  latitude double precision not null,
  longitude double precision not null);
create unique index dock_name_ignoring_case on dock (lower(name));

create table berth (
  id uuid primary key,
  dock_id uuid not null references dock(id),
  number int not null check (number >= 1),
  in_service boolean not null default true,
  unique (dock_id, number));

create table boat (
  id uuid primary key,
  code varchar(16) not null unique,
  type_code varchar(16) not null references boat_type(code),
  state varchar(32) not null,
  home_dock_id uuid not null references dock(id),
  berth_id uuid,
  battery_level int check (battery_level between 0 and 100),
  latitude double precision,
  longitude double precision,
  locked boolean,
  plugged_in boolean,
  faults text[],
  version bigint not null);
create index boat_berth on boat (berth_id);
