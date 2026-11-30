create table field_technician (
  id uuid primary key,
  idp_subject varchar(255) not null unique,
  name varchar(255) not null);

create table technician_dock (
  technician_id uuid not null references field_technician(id),
  dock_id uuid not null references dock(id),
  primary key (technician_id, dock_id));

create table ticket (
  id uuid primary key,
  boat_id uuid not null references boat(id),
  technician_id uuid references field_technician(id),
  type varchar(16) not null,
  status varchar(16) not null,
  opened_at timestamptz not null,
  due_at timestamptz not null,
  on_site_due_at timestamptz,
  closed_at timestamptz);
create index ticket_open_by_technician on ticket (technician_id) where status = 'OPEN';

create table ticket_note (
  id uuid primary key,
  ticket_id uuid not null references ticket(id),
  technician_id uuid not null references field_technician(id),
  text varchar(1000) not null,
  created_at timestamptz not null);
