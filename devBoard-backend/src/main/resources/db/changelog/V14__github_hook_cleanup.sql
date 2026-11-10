--liquibase formatted sql
--changeset devboard:14-github-hook-cleanup
CREATE TABLE github_hook_cleanups (
    id BIGSERIAL PRIMARY KEY,
    board_id BIGINT REFERENCES boards(id) ON DELETE SET NULL,
    repository_id BIGINT NOT NULL,
    hook_id BIGINT,
    encrypted_token TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempts INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_github_hook_cleanups_status ON github_hook_cleanups(status);
CREATE INDEX idx_github_hook_cleanups_board_id ON github_hook_cleanups(board_id);
