-- Explicit psql administrative setup, not an automatic init script.
-- Supply -v gateway_password=... using a local secret. Never commit an actual password.
\set ON_ERROR_STOP on
SELECT format('CREATE ROLE codemesh_gateway_user LOGIN PASSWORD %L', :'gateway_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='codemesh_gateway_user') \gexec
GRANT codemesh_gateway TO codemesh_gateway_user;
