--liquibase formatted sql
--changeset devboard:20-github-issue-state
ALTER TABLE tasks ADD COLUMN github_issue_state VARCHAR(50);
