--liquibase formatted sql
--changeset devboard:22-issue-creation-origin
ALTER TABLE github_issue_creations ADD COLUMN repository_name VARCHAR(255);
ALTER TABLE github_issue_creations ADD COLUMN remote_issue_id BIGINT;
ALTER TABLE github_issue_creations ADD COLUMN remote_issue_number INTEGER;
ALTER TABLE github_issue_creations ADD COLUMN remote_issue_url VARCHAR(2048);
