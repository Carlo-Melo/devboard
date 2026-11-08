--liquibase formatted sql
--changeset devboard:16-separate-login-accounts
ALTER TABLE users DROP CONSTRAINT IF EXISTS uq_users_email;
DROP INDEX IF EXISTS uq_users_normalized_email;
CREATE UNIQUE INDEX uq_users_provider_normalized_email
    ON users (auth_provider, lower(btrim(email)));
