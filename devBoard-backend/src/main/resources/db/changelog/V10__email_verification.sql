--liquibase formatted sql
--changeset devboard:10-email-verification
ALTER TABLE users ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN github_link_verified BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN verification_code_hash VARCHAR(255);
ALTER TABLE users ADD COLUMN verification_expires_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE users ADD COLUMN verification_sent_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE users ADD COLUMN verification_attempts INTEGER NOT NULL DEFAULT 0;
