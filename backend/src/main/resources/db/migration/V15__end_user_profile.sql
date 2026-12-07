alter table customer
  add column name varchar(255),
  add column email varchar(255),
  add column birth_date date,
  add column created_at timestamptz;

update customer
set name = 'Unknown',
    email = idp_subject || '@invalid',
    birth_date = date '1990-01-01',
    created_at = now();

alter table customer
  alter column name set not null,
  alter column email set not null,
  alter column birth_date set not null,
  alter column created_at set not null;
