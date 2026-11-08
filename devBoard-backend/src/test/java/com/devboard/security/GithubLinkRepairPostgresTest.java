package com.devboard.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfEnvironmentVariable(named = "SEC01_TEST_DB_URL", matches = ".+")
class GithubLinkRepairPostgresTest {
    @Test
    void migrationLiberaIdentidadeSemVerificarNemMesclarContaLocal() throws Exception {
        String schema = "github_repair_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = DriverManager.getConnection(System.getenv("SEC01_TEST_DB_URL"),
                System.getenv("SEC01_TEST_DB_USER"), System.getenv().getOrDefault("SEC01_TEST_DB_PASSWORD", ""));
             var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
            try {
                statement.execute("SET search_path TO " + schema);
                statement.execute("""
                        CREATE TABLE users (id bigint primary key, auth_provider text, email text,
                            password text, email_verified boolean not null, github_link_verified boolean not null,
                            github_id bigint unique, github_historical_id bigint, github_username text, github_token text);
                        CREATE TABLE boards (id bigint primary key, github_user_id bigint references users(id),
                            github_repo_id bigint, github_hook_id bigint, github_reauth_required boolean not null,
                            github_generation bigint not null);
                        CREATE TABLE github_hook_cleanups (board_id bigint, repository_id bigint,
                            hook_id bigint, encrypted_token text, status text);
                        INSERT INTO users VALUES
                            (1, 'TRADITIONAL', 'person@example.com', 'password-hash', false, false, 101, null, 'legacy', 'ciphertext'),
                            (2, 'GITHUB', 'verified@example.com', null, true, true, 202, null, 'verified', 'valid-ciphertext'),
                            (3, 'GITHUB', 'historical@example.com', null, false, false, 303, null, 'historical', null),
                            (4, 'TRADITIONAL', 'pending@example.com', 'hash', false, true, 404, null, 'pending', null);
                        INSERT INTO boards VALUES
                            (10, 1, 1000, 1001, false, 4),
                            (20, 2, 2000, 2001, false, 2),
                            (30, 3, 3000, 3001, false, 0),
                            (40, 1, 4000, null, true, 7);
                        """);

                try (var resource = getClass().getResourceAsStream("/db/changelog/V17__repair_unverified_github_links.sql")) {
                    statement.execute(new String(resource.readAllBytes(), StandardCharsets.UTF_8));
                }

                try (var rows = statement.executeQuery("SELECT * FROM users WHERE id=1")) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getString("auth_provider")).isEqualTo("TRADITIONAL");
                    assertThat(rows.getString("password")).isEqualTo("password-hash");
                    assertThat(rows.getBoolean("email_verified")).isFalse();
                    assertThat(rows.getObject("github_id")).isNull();
                    assertThat(rows.getLong("github_historical_id")).isEqualTo(101);
                    assertThat(rows.getString("github_token")).isNull();
                    assertThat(rows.getString("github_username")).isNull();
                }
                try (var rows = statement.executeQuery("SELECT * FROM users WHERE id=2")) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getLong("github_id")).isEqualTo(202);
                    assertThat(rows.getString("github_token")).isEqualTo("valid-ciphertext");
                    assertThat(rows.getBoolean("github_link_verified")).isTrue();
                }
                try (var rows = statement.executeQuery("SELECT * FROM users WHERE id=3")) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getString("auth_provider")).isEqualTo("GITHUB");
                    assertThat(rows.getLong("github_historical_id")).isEqualTo(303);
                    assertThat(rows.getObject("github_id")).isNull();
                }
                try (var rows = statement.executeQuery("SELECT * FROM users WHERE id=4")) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getObject("github_id")).isNull();
                    assertThat(rows.getBoolean("github_link_verified")).isFalse();
                }
                try (var rows = statement.executeQuery("SELECT id, github_generation, github_reauth_required, github_hook_id FROM boards ORDER BY id")) {
                    rows.next();
                    assertThat(rows.getLong("github_generation")).isEqualTo(5);
                    assertThat(rows.getBoolean("github_reauth_required")).isTrue();
                    assertThat(rows.getObject("github_hook_id")).isNull();
                    rows.next();
                    assertThat(rows.getLong("github_generation")).isEqualTo(2);
                    assertThat(rows.getBoolean("github_reauth_required")).isFalse();
                    assertThat(rows.getLong("github_hook_id")).isEqualTo(2001);
                    rows.next(); rows.next();
                    assertThat(rows.getLong("github_generation")).isEqualTo(7);
                }
                try (var rows = statement.executeQuery("SELECT * FROM github_hook_cleanups ORDER BY board_id")) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getLong("board_id")).isEqualTo(10);
                    assertThat(rows.getString("encrypted_token")).isEqualTo("ciphertext");
                    assertThat(rows.getString("status")).isEqualTo("PENDING");
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getLong("board_id")).isEqualTo(30);
                    assertThat(rows.getString("status")).isEqualTo("FAILED");
                    assertThat(rows.next()).isFalse();
                }

                // A verified GitHub account may now use the identity and email independently.
                statement.execute("INSERT INTO users (id,auth_provider,email,email_verified,github_link_verified,github_id) "
                        + "VALUES (5,'GITHUB','person@example.com',true,true,101)");
                assertThatThrownBy(() -> statement.execute("UPDATE users SET github_id=999 WHERE id=1"))
                        .isInstanceOf(SQLException.class).hasMessageContaining("ck_users_verified_github_link");
            } finally {
                statement.execute("SET search_path TO public");
                statement.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }
}
