package com.api.servicecompliance;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfEnvironmentVariable(named = "FIELD_OPERATIONS_TEST_JDBC_URL",
        matches = "jdbc:postgresql://127[.]0[.]0[.]1:[0-9]+/field_operations_test")
class SupervisorAlertMigrationTests {
    @Test
    void addsScopedOccurrenceDeduplicationAndDeliveryStateInvariants() throws Exception {
        String schema = "supervisor_alerts_" + UUID.randomUUID().toString().replace("-", "");
        assertThat(flyway(schema, "25").migrate().migrationsExecuted).isEqualTo(25);
        assertThat(flyway(schema, "26").migrate().migrationsExecuted).isEqualTo(1);
        flyway(schema, "26").validate();

        try (Connection connection = connection(schema); Statement statement = connection.createStatement()) {
            long admin = user(statement, "Admin", "ADMIN");
            long supervisor = user(statement, "Supervisor", "SUPERVISOR");
            long rule = id(statement, ruleSql(admin, "UPCOMING", "1440"));
            long occurrence = id(statement, """
                    INSERT INTO alert_occurrences(rule_id,company_id,site_id,resource_type,resource_id,
                        occurrence_key,title,occurred_at,discovered_at)
                    VALUES (%d,1,1,'OBLIGATION',10,'UPCOMING:1440:2031-01-01T15:00:00Z',
                        'Obligación próxima a vencer','2031-01-01T15:00:00Z',CURRENT_TIMESTAMP)
                    RETURNING id
                    """.formatted(rule));
            long alert = id(statement, """
                    INSERT INTO alerts(company_id,site_id,recipient_id,occurrence_id,rule_id,event_type,
                        resource_type,resource_id,occurrence_key,title,occurred_at,created_at)
                    VALUES (1,1,%d,%d,%d,'UPCOMING','OBLIGATION',10,
                        'UPCOMING:1440:2031-01-01T15:00:00Z','Obligación próxima a vencer',
                        '2031-01-01T15:00:00Z',CURRENT_TIMESTAMP) RETURNING id
                    """.formatted(supervisor, occurrence, rule));
            statement.executeUpdate("""
                    INSERT INTO alert_deliveries(alert_id,status,attempt_count,next_attempt_at)
                    VALUES (%d,'PENDING',0,CURRENT_TIMESTAMP)
                    """.formatted(alert));

            rejects(statement, ruleSql(admin, "UPCOMING", "60"), "23505");
            rejects(statement, ruleSql(admin, "OVERDUE", "5"), "23514");
            rejects(statement, """
                    INSERT INTO alert_occurrences(rule_id,company_id,site_id,resource_type,resource_id,
                        occurrence_key,title,occurred_at,discovered_at)
                    VALUES (%d,1,1,'OBLIGATION',10,'UPCOMING:1440:2031-01-01T15:00:00Z',
                        'Duplicate','2031-01-01T15:00:00Z',CURRENT_TIMESTAMP)
                    """.formatted(rule), "23505");
            rejects(statement, """
                    INSERT INTO alerts(company_id,site_id,recipient_id,occurrence_id,rule_id,event_type,
                        resource_type,resource_id,occurrence_key,title,occurred_at,created_at)
                    VALUES (1,1,%d,%d,%d,'UPCOMING','OBLIGATION',10,'duplicate','Duplicate',
                        CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
                    """.formatted(supervisor, occurrence, rule), "23505");
            rejects(statement, """
                    UPDATE alert_deliveries SET status='SENT', sent_at=CURRENT_TIMESTAMP
                    WHERE alert_id=%d
                    """.formatted(alert), "23514");
        }
    }

    private String ruleSql(long actor, String eventType, String leadMinutes) {
        String lead = leadMinutes == null ? "NULL" : leadMinutes;
        return """
                INSERT INTO alert_rules(company_id,site_id,event_type,lead_minutes,email_enabled,active,
                    active_from,created_by,created_at,updated_by,updated_at)
                VALUES (1,NULL,'%s',%s,FALSE,TRUE,CURRENT_TIMESTAMP,%d,CURRENT_TIMESTAMP,%d,CURRENT_TIMESTAMP)
                RETURNING id
                """.formatted(eventType, lead, actor, actor);
    }

    private long user(Statement statement, String name, String role) throws SQLException {
        return id(statement, """
                INSERT INTO users(full_name,email,password_hash,role,created_at,company_id,site_id)
                VALUES ('%s','%s-%s@example.test','not-a-password','%s',CURRENT_TIMESTAMP,1,1)
                RETURNING id
                """.formatted(name, name.toLowerCase(), UUID.randomUUID(), role));
    }

    private void rejects(Statement statement, String sql, String state) {
        assertThatThrownBy(() -> statement.execute(sql)).isInstanceOf(SQLException.class)
                .satisfies(error -> assertThat(((SQLException) error).getSQLState()).isEqualTo(state));
    }

    private long id(Statement statement, String sql) throws SQLException {
        try (var result = statement.executeQuery(sql)) {
            assertThat(result.next()).isTrue();
            return result.getLong(1);
        }
    }

    private Flyway flyway(String schema, String target) {
        return Flyway.configure().dataSource(url(), user(), password()).schemas(schema)
                .locations("classpath:db/migration").target(target).load();
    }

    private Connection connection(String schema) throws SQLException {
        Connection connection = DriverManager.getConnection(url(), user(), password());
        connection.setSchema(schema);
        return connection;
    }

    private String url() { return System.getenv("FIELD_OPERATIONS_TEST_JDBC_URL"); }
    private String user() { return System.getenv("FIELD_OPERATIONS_TEST_DB_USER"); }
    private String password() { return System.getenv().getOrDefault("FIELD_OPERATIONS_TEST_DB_PASSWORD", ""); }
}
