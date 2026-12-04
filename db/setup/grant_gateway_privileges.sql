-- Administrative gateway grants. Apply after backend Flyway migration.
-- This is not a schema migration: the executing DB administrator must be able to create roles/grant privileges.
BEGIN;
DO $$ BEGIN
    IF NOT EXISTS(SELECT 1 FROM pg_roles WHERE rolname='codemesh_gateway') THEN CREATE ROLE codemesh_gateway NOLOGIN; END IF;
END $$;
GRANT USAGE ON SCHEMA public TO codemesh_gateway;
GRANT SELECT ON workspaces,workspace_members,workspace_files TO codemesh_gateway;
-- PostgreSQL requires an UPDATE privilege for SELECT FOR SHARE. Only identity columns are granted.
GRANT UPDATE(id) ON workspaces,workspace_files TO codemesh_gateway;
GRANT UPDATE(user_id) ON workspace_members TO codemesh_gateway;
GRANT SELECT,INSERT ON documents,document_updates,document_snapshots TO codemesh_gateway;
GRANT UPDATE(head_revision,checkpoint_revision,checkpoint_state,head_content,updated_at) ON documents TO codemesh_gateway;
COMMIT;
