--liquibase formatted sql
--changeset devboard:12-quarantine-github-links
ALTER TABLE users ADD COLUMN github_historical_id BIGINT;
UPDATE users SET github_historical_id = github_id, github_id = NULL
WHERE github_id IS NOT NULL AND github_link_verified = FALSE;
