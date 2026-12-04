DO $$ BEGIN
    IF NOT EXISTS(SELECT 1 FROM pg_roles WHERE rolname='gateway_test') THEN
        CREATE ROLE gateway_test LOGIN PASSWORD 'test-only-password';
    END IF;
END $$;
GRANT codemesh_gateway TO gateway_test;
