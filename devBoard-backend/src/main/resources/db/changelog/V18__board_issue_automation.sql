--liquibase formatted sql
--changeset devboard:18-board-issue-automation
ALTER TABLE boards ADD COLUMN create_issue_on_backlog BOOLEAN NOT NULL DEFAULT FALSE;
