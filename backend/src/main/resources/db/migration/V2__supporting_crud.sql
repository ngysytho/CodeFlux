-- Flyway V2: supporting document, AI metadata and execution-history persistence.
-- No demo data. Flyway owns this migration transaction.

CREATE TABLE documents (
    file_id UUID PRIMARY KEY REFERENCES workspace_files(id),
    head_revision BIGINT NOT NULL DEFAULT 0 CHECK (head_revision >= 0),
    checkpoint_revision BIGINT NOT NULL DEFAULT 0 CHECK (checkpoint_revision >= 0 AND checkpoint_revision <= head_revision),
    checkpoint_state BYTEA NOT NULL,
    head_content TEXT NOT NULL,
    indexed_revision BIGINT CHECK (indexed_revision >= 0 AND indexed_revision <= head_revision),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
-- The type rule cannot be expressed as a cross-table CHECK. Do not manufacture CRDT bytes.
CREATE FUNCTION check_document_file_type() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM workspace_files WHERE id = NEW.file_id AND type = 'FILE') THEN
        RAISE EXCEPTION 'A document must reference a FILE record' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER document_file_type BEFORE INSERT OR UPDATE OF file_id ON documents
    FOR EACH ROW EXECUTE FUNCTION check_document_file_type();
CREATE FUNCTION protect_document_file_type() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.type <> 'FILE' AND EXISTS (SELECT 1 FROM documents WHERE file_id = OLD.id) THEN
        RAISE EXCEPTION 'A file with a document must remain FILE' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER existing_document_file_type BEFORE UPDATE OF type ON workspace_files
    FOR EACH ROW EXECUTE FUNCTION protect_document_file_type();

CREATE TABLE document_updates (
    file_id UUID NOT NULL REFERENCES documents(file_id),
    revision BIGINT NOT NULL CHECK (revision > 0),
    operation_id UUID NOT NULL,
    actor_user_id UUID NOT NULL REFERENCES users(id),
    origin VARCHAR(20) NOT NULL CHECK (origin IN ('USER','AI','RESTORE')),
    update_data BYTEA NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (file_id,revision),
    UNIQUE (file_id,operation_id)
);
CREATE FUNCTION reject_document_update_changes() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Document updates are immutable' USING ERRCODE = '23514';
END;
$$;
CREATE TRIGGER immutable_document_update BEFORE UPDATE ON document_updates
    FOR EACH ROW EXECUTE FUNCTION reject_document_update_changes();
-- DELETE remains available to the future retention/checkpoint implementation.

CREATE TABLE document_snapshots (
    id UUID PRIMARY KEY,
    file_id UUID NOT NULL REFERENCES workspace_files(id),
    revision BIGINT NOT NULL CHECK (revision >= 0),
    content TEXT NOT NULL,
    label VARCHAR(150) NOT NULL,
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX document_snapshots_file_created_idx ON document_snapshots(file_id,created_at DESC);

CREATE TABLE ai_conversations (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id),
    user_id UUID NOT NULL REFERENCES users(id),
    title VARCHAR(255) NOT NULL CHECK (length(btrim(title)) > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ai_conversations_workspace_user_idx ON ai_conversations(workspace_id,user_id);
CREATE TABLE ai_messages (
    id UUID PRIMARY KEY,
    conversation_id UUID NOT NULL REFERENCES ai_conversations(id) ON DELETE CASCADE,
    role VARCHAR(20) NOT NULL CHECK (role IN ('USER','ASSISTANT')),
    content TEXT NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING','COMPLETED','FAILED')),
    sources JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ai_messages_conversation_created_idx ON ai_messages(conversation_id,created_at);

CREATE TABLE ai_suggestions (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id),
    file_id UUID NOT NULL,
    requested_by UUID NOT NULL REFERENCES users(id),
    base_revision BIGINT NOT NULL CHECK (base_revision >= 0),
    patch JSONB NOT NULL,
    explanation TEXT NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING','APPLIED','REJECTED','STALE')),
    applied_revision BIGINT CHECK (applied_revision >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (workspace_id,file_id) REFERENCES workspace_files(workspace_id,id)
);
CREATE INDEX ai_suggestions_workspace_status_idx ON ai_suggestions(workspace_id,status);
CREATE TABLE conflict_alerts (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id),
    source_file_id UUID NOT NULL,
    target_file_id UUID,
    source_revision BIGINT NOT NULL CHECK (source_revision >= 0),
    target_revision BIGINT CHECK (target_revision >= 0),
    type VARCHAR(30) NOT NULL,
    severity VARCHAR(10) NOT NULL,
    description TEXT NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('OPEN','RESOLVED','DISMISSED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (workspace_id,source_file_id) REFERENCES workspace_files(workspace_id,id),
    FOREIGN KEY (workspace_id,target_file_id) REFERENCES workspace_files(workspace_id,id),
    CHECK ((target_file_id IS NULL) = (target_revision IS NULL))
);
CREATE INDEX conflict_alerts_workspace_status_idx ON conflict_alerts(workspace_id,status);

CREATE TABLE execution_jobs (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id),
    user_id UUID NOT NULL REFERENCES users(id),
    entry_file_id UUID NOT NULL,
    source_bundle JSONB NOT NULL CHECK (octet_length(source_bundle::text) <= 1048576),
    source_hash TEXT NOT NULL,
    stdin TEXT CHECK (octet_length(stdin) <= 65536),
    stdout TEXT,
    stderr TEXT,
    status VARCHAR(20) NOT NULL CHECK (status IN ('QUEUED','RUNNING','SUCCEEDED','FAILED','TIMED_OUT','CANCELLED')),
    exit_code INT,
    attempts INT NOT NULL CHECK (attempts >= 0),
    lease_token UUID,
    lease_until TIMESTAMPTZ,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    last_dispatched_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at TIMESTAMPTZ,
    FOREIGN KEY (workspace_id,entry_file_id) REFERENCES workspace_files(workspace_id,id),
    CHECK (octet_length(coalesce(stdout,'')) + octet_length(coalesce(stderr,'')) <= 65536)
);
CREATE INDEX execution_jobs_status_next_attempt_idx ON execution_jobs(status,next_attempt_at);
CREATE INDEX execution_jobs_workspace_created_idx ON execution_jobs(workspace_id,created_at DESC);
-- code_embeddings and CREATE EXTENSION vector are intentionally deferred.
