--liquibase formatted sql
--changeset devboard:15-suspend-unverified-github-boards
INSERT INTO github_hook_cleanups(board_id, repository_id, hook_id, encrypted_token, status)
SELECT b.id, b.github_repo_id, b.github_hook_id, u.github_token,
       CASE WHEN u.github_token IS NULL THEN 'FAILED' ELSE 'PENDING' END
FROM boards b JOIN users u ON u.id = b.github_user_id
WHERE b.github_repo_id IS NOT NULL AND NOT u.github_link_verified AND NOT b.github_reauth_required;
UPDATE boards b SET github_reauth_required = TRUE, github_generation = github_generation + 1, github_hook_id = NULL
FROM users u WHERE u.id = b.github_user_id AND b.github_repo_id IS NOT NULL
AND NOT u.github_link_verified AND NOT b.github_reauth_required;
