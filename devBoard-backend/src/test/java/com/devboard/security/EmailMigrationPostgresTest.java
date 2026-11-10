package com.devboard.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "SEC01_TEST_DB_URL", matches = ".+")
class EmailMigrationPostgresTest {
    @Test void colisaoHistoricaBloqueiaMigrationSemAlterarContas() throws Exception {
        String schema = "sec01_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = DriverManager.getConnection(System.getenv("SEC01_TEST_DB_URL"), System.getenv("SEC01_TEST_DB_USER"), "");
             var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
            try {
                statement.execute("SET search_path TO " + schema);
                statement.execute("CREATE TABLE users (id bigint primary key, email text not null)");
                statement.execute("INSERT INTO users VALUES (1, 'Pessoa@example.com'), (2, 'pessoa@example.com')");
                String sql;
                try (var resource = getClass().getResourceAsStream("/db/changelog/V13__unique_normalized_user_email.sql")) {
                    sql = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
                }
                assertThatThrownBy(() -> statement.execute(sql)).isInstanceOf(SQLException.class).hasMessageContaining("SEC-01");
                try (var rows = statement.executeQuery("SELECT count(*) FROM users")) {
                    rows.next(); assertThat(rows.getInt(1)).isEqualTo(2);
                }
            } finally {
                statement.execute("SET search_path TO public");
                statement.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }
}
