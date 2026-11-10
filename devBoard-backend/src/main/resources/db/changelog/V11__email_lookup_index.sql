--liquibase formatted sql
--changeset devboard:11-email-lookup-index
CREATE INDEX idx_users_email_lower ON users (lower(email));
