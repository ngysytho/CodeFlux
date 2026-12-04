-- Flyway V1: identity, workspace, membership, file metadata and tasks.
-- No demo data. Flyway owns this migration transaction.
CREATE TABLE users (
    id UUID PRIMARY KEY,
    username VARCHAR(100) NOT NULL UNIQUE,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT normalized_username CHECK (username = lower(btrim(username)) AND username ~ '^[a-z0-9_.-]{1,100}$'),
    CONSTRAINT normalized_email CHECK (email = lower(btrim(email)) AND length(email) > 0)
);
CREATE TABLE workspaces (
    id UUID PRIMARY KEY,
    name VARCHAR(150) NOT NULL CHECK (length(btrim(name)) > 0),
    description TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','ARCHIVED')),
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE workspace_members (
    workspace_id UUID NOT NULL REFERENCES workspaces(id),
    user_id UUID NOT NULL REFERENCES users(id),
    role VARCHAR(20) NOT NULL CHECK (role IN ('OWNER','EDITOR','VIEWER')),
    joined_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (workspace_id,user_id)
);
CREATE UNIQUE INDEX one_owner_per_workspace ON workspace_members(workspace_id) WHERE role = 'OWNER';
CREATE INDEX workspace_members_user_idx ON workspace_members(user_id);
CREATE TABLE workspace_files (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id),
    parent_id UUID,
    name VARCHAR(255) NOT NULL,
    type VARCHAR(10) NOT NULL CHECK (type IN ('FILE','FOLDER')),
    language VARCHAR(20),
    assigned_to UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at TIMESTAMPTZ,
    UNIQUE (workspace_id,id),
    FOREIGN KEY (workspace_id,parent_id) REFERENCES workspace_files(workspace_id,id),
    FOREIGN KEY (workspace_id,assigned_to) REFERENCES workspace_members(workspace_id,user_id),
    CHECK (parent_id IS NULL OR parent_id <> id),
    CHECK (length(btrim(name)) > 0 AND position('/' in name) = 0 AND position(chr(92) in name) = 0 AND position('..' in name) = 0 AND name <> '.' AND name !~ '[[:cntrl:]]'),
    CHECK (type = 'FILE' OR language IS NULL)
);
CREATE UNIQUE INDEX active_root_name ON workspace_files(workspace_id,name) WHERE parent_id IS NULL AND deleted_at IS NULL;
CREATE UNIQUE INDEX active_child_name ON workspace_files(workspace_id,parent_id,name) WHERE parent_id IS NOT NULL AND deleted_at IS NULL;
CREATE INDEX workspace_files_parent_idx ON workspace_files(workspace_id,parent_id);
CREATE INDEX workspace_files_assignee_idx ON workspace_files(workspace_id,assigned_to);
CREATE TABLE tasks (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id),
    title VARCHAR(255) NOT NULL CHECK (length(btrim(title)) > 0),
    description TEXT,
    assigned_to UUID,
    status VARCHAR(20) NOT NULL DEFAULT 'TODO' CHECK (status IN ('TODO','IN_PROGRESS','DONE')),
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (workspace_id,id),
    FOREIGN KEY (workspace_id,assigned_to) REFERENCES workspace_members(workspace_id,user_id)
);
CREATE INDEX tasks_workspace_status_assignee_idx ON tasks(workspace_id,status,assigned_to);
CREATE TABLE task_files (
    workspace_id UUID NOT NULL,
    task_id UUID NOT NULL,
    file_id UUID NOT NULL,
    PRIMARY KEY (task_id,file_id),
    FOREIGN KEY (workspace_id,task_id) REFERENCES tasks(workspace_id,id) ON DELETE CASCADE,
    FOREIGN KEY (workspace_id,file_id) REFERENCES workspace_files(workspace_id,id)
);
CREATE INDEX task_files_file_idx ON task_files(workspace_id,file_id);
