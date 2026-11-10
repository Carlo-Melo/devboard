--liquibase formatted sql
--changeset devboard:13-unique-normalized-user-email splitStatements:false
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM users GROUP BY lower(btrim(email)) HAVING count(*) > 1) THEN
        RAISE EXCEPTION 'SEC-01: existem emails equivalentes; resolva as colisões antes de aplicar a migration';
    END IF;
END $$;
CREATE UNIQUE INDEX uq_users_normalized_email ON users (lower(btrim(email)));
