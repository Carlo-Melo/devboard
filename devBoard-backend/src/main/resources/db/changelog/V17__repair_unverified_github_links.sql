--liquibase formatted sql
--changeset devboard:17-repair-unverified-github-links
-- Older application instances could write a legacy link after V12/V15 ran.
-- Suspend those integrations before releasing the GitHub identity for a new login.
INSERT INTO github_hook_cleanups(board_id, repository_id, hook_id, encrypted_token, status)
SELECT b.id, b.github_repo_id, b.github_hook_id, u.github_token,
       CASE WHEN u.github_token IS NULL THEN 'FAILED' ELSE 'PENDING' END
FROM boards b JOIN users u ON u.id = b.github_user_id
WHERE u.github_id IS NOT NULL AND (NOT u.github_link_verified OR NOT u.email_verified)
AND b.github_repo_id IS NOT NULL AND NOT b.github_reauth_required;

UPDATE boards b SET github_reauth_required = TRUE,
    github_generation = github_generation + 1, github_hook_id = NULL
FROM users u WHERE u.id = b.github_user_id
AND u.github_id IS NOT NULL AND (NOT u.github_link_verified OR NOT u.email_verified)
AND b.github_repo_id IS NOT NULL AND NOT b.github_reauth_required;

UPDATE users SET github_historical_id = github_id, github_id = NULL,
    github_link_verified = FALSE, github_username = NULL, github_token = NULL
WHERE github_id IS NOT NULL AND (NOT github_link_verified OR NOT email_verified);

-- Prevent an older backend from recreating an active, unverified association.
ALTER TABLE users ADD CONSTRAINT ck_users_verified_github_link
    CHECK (github_id IS NULL OR (github_link_verified AND email_verified));
