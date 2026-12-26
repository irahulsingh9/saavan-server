-- Saavan least-privilege database roles. Run as PostgreSQL superuser (saavan_admin setup):
--   psql -h 127.0.0.1 -U postgres -d saavan -v ON_ERROR_STOP=1 \
--        -v app_pw=... -v readonly_pw=... -v backup_pw=... -v admin_pw=... -f scripts/db/roles.sql
-- Never commit real passwords. Use long random passwords from a password manager.

\set ON_ERROR_STOP on

SELECT format('CREATE ROLE saavan_app LOGIN PASSWORD %L', :'app_pw')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'saavan_app')
\gexec
SELECT format('ALTER ROLE saavan_app WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD %L', :'app_pw')
\gexec

SELECT format('CREATE ROLE saavan_readonly LOGIN PASSWORD %L', :'readonly_pw')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'saavan_readonly')
\gexec
SELECT format('ALTER ROLE saavan_readonly WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD %L', :'readonly_pw')
\gexec

SELECT format('CREATE ROLE saavan_backup LOGIN PASSWORD %L', :'backup_pw')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'saavan_backup')
\gexec
SELECT format('ALTER ROLE saavan_backup WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD %L', :'backup_pw')
\gexec

SELECT format('CREATE ROLE saavan_admin LOGIN PASSWORD %L', :'admin_pw')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'saavan_admin')
\gexec
SELECT format('ALTER ROLE saavan_admin WITH LOGIN NOSUPERUSER CREATEDB CREATEROLE PASSWORD %L', :'admin_pw')
\gexec

-- Lock down public schema and database access.
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
REVOKE ALL ON DATABASE saavan FROM PUBLIC;

GRANT CONNECT ON DATABASE saavan TO saavan_app, saavan_readonly, saavan_backup, saavan_admin;
GRANT USAGE ON SCHEMA public TO saavan_app, saavan_readonly, saavan_backup;
GRANT CREATE, USAGE ON SCHEMA public TO saavan_admin;

-- Application: DML only, no DDL and no TRUNCATE.
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO saavan_app;
GRANT USAGE, SELECT, UPDATE ON ALL SEQUENCES IN SCHEMA public TO saavan_app;

-- Analytics / reporting: read only.
GRANT SELECT ON ALL TABLES IN SCHEMA public TO saavan_readonly;

-- Backup role: read all data for pg_dump, nothing else.
GRANT pg_read_all_data TO saavan_backup;

-- Future tables created by migrations run as saavan_admin keep the same grants.
ALTER DEFAULT PRIVILEGES FOR ROLE saavan_admin IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO saavan_app;
ALTER DEFAULT PRIVILEGES FOR ROLE saavan_admin IN SCHEMA public
    GRANT USAGE, SELECT, UPDATE ON SEQUENCES TO saavan_app;
ALTER DEFAULT PRIVILEGES FOR ROLE saavan_admin IN SCHEMA public
    GRANT SELECT ON TABLES TO saavan_readonly;
