-- Restore service_role privileges on the public schema.
-- Found 2026-12-30: edge functions using the service key got "permission
-- denied for table X" — service_role kept only TRUNCATE/REFERENCES/TRIGGER.
-- This also silently broke bot-answer (it queries profiles with the service
-- role). Restore full grants + default privileges for future tables.
grant usage on schema public to service_role;
grant all privileges on all tables in schema public to service_role;
grant all privileges on all sequences in schema public to service_role;
grant all privileges on all functions in schema public to service_role;

alter default privileges for role postgres in schema public
  grant all on tables to service_role;
alter default privileges for role postgres in schema public
  grant all on sequences to service_role;
alter default privileges for role postgres in schema public
  grant all on functions to service_role;
