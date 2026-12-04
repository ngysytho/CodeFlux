-- PostgreSQL LOCAL DEVELOPMENT seed. Run explicitly after Spring Boot/Flyway has applied V1 and V2.
-- No extensions required. Not a Flyway migration and never run automatically by the application.
-- Login password for these three demo users: password
-- BCrypt test/example value from Spring Security's password-storage documentation:
-- https://github.com/spring-projects/spring-security/blob/6.5.x/docs/modules/ROOT/pages/features/authentication/password-storage.adoc
-- Re-running preserves existing rows/passwords; it does not reset modified demo data.
BEGIN;
INSERT INTO users (id,username,email,password_hash) VALUES
('10000000-0000-4000-8000-000000000001','demo_owner','owner@codemesh.local','$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG'),
('10000000-0000-4000-8000-000000000002','demo_editor','editor@codemesh.local','$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG'),
('10000000-0000-4000-8000-000000000003','demo_viewer','viewer@codemesh.local','$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG')
ON CONFLICT (id) DO NOTHING;

INSERT INTO workspaces (id,name,description,status,created_by) VALUES
('20000000-0000-4000-8000-000000000001','CodeMesh Local Demo','Local CRUD data; supporting engine tables remain empty.','ACTIVE','10000000-0000-4000-8000-000000000001')
ON CONFLICT (id) DO NOTHING;
INSERT INTO workspace_members (workspace_id,user_id,role) VALUES
('20000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000001','OWNER'),
('20000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000002','EDITOR'),
('20000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000003','VIEWER')
ON CONFLICT (workspace_id,user_id) DO NOTHING;

INSERT INTO workspace_files (id,workspace_id,parent_id,name,type,language,assigned_to) VALUES
('30000000-0000-4000-8000-000000000001','20000000-0000-4000-8000-000000000001',NULL,'src','FOLDER',NULL,NULL)
ON CONFLICT (id) DO NOTHING;
INSERT INTO workspace_files (id,workspace_id,parent_id,name,type,language,assigned_to) VALUES
('30000000-0000-4000-8000-000000000002','20000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001','main.py','FILE','python','10000000-0000-4000-8000-000000000002'),
('30000000-0000-4000-8000-000000000003','20000000-0000-4000-8000-000000000001',NULL,'README.md','FILE','markdown','10000000-0000-4000-8000-000000000001')
ON CONFLICT (id) DO NOTHING;

INSERT INTO tasks (id,workspace_id,title,description,assigned_to,status,created_by) VALUES
('40000000-0000-4000-8000-000000000001','20000000-0000-4000-8000-000000000001','Implement discount','Sample TODO task linked to file metadata.','10000000-0000-4000-8000-000000000002','TODO','10000000-0000-4000-8000-000000000001'),
('40000000-0000-4000-8000-000000000002','20000000-0000-4000-8000-000000000001','Write project notes',NULL,'10000000-0000-4000-8000-000000000001','IN_PROGRESS','10000000-0000-4000-8000-000000000001'),
('40000000-0000-4000-8000-000000000003','20000000-0000-4000-8000-000000000001','Review workspace setup',NULL,'10000000-0000-4000-8000-000000000001','DONE','10000000-0000-4000-8000-000000000001')
ON CONFLICT (id) DO NOTHING;
INSERT INTO task_files (workspace_id,task_id,file_id) VALUES
('20000000-0000-4000-8000-000000000001','40000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000002'),
('20000000-0000-4000-8000-000000000001','40000000-0000-4000-8000-000000000002','30000000-0000-4000-8000-000000000003')
ON CONFLICT (task_id,file_id) DO NOTHING;
-- No documents, updates, snapshots, AI content, alerts or execution fixtures are seeded.
COMMIT;
