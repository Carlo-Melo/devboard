--liquibase formatted sql
--changeset devboard:21-issue-creation-retry
ALTER TABLE github_issue_creations ADD COLUMN attempts INTEGER NOT NULL DEFAULT 0;
ALTER TABLE github_issue_creations ADD COLUMN next_attempt_at TIMESTAMP WITH TIME ZONE;
