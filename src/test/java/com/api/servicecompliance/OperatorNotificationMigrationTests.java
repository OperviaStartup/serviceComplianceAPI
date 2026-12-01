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
class OperatorNotificationMigrationTests {
    @Test
    void addsRecipientDeduplicationReadStateAndTypedPayloadConstraints() throws Exception {
        String schema = "operator_notifications_" + UUID.randomUUID().toString().replace("-", "");
        assertThat(flyway(schema, "26").migrate().migrationsExecuted).isEqualTo(26);
        assertThat(flyway(schema, "27").migrate().migrationsExecuted).isEqualTo(1);
        flyway(schema, "27").validate();

        try (Connection connection = connection(schema); Statement statement = connection.createStatement()) {
            long operator = user(statement);
            statement.executeUpdate(obligationNotification(operator, "assignment-1"));
            statement.executeUpdate("""
                    INSERT INTO operator_notifications(company_id,site_id,recipient_id,event_type,
                        reason_code,client_operation_id,operation_type,source_type,source_key,
                        occurred_at,created_at)
                    VALUES (1,1,%d,'SYNC_REQUIRES_ATTENTION','VERSION_CONFLICT',
                        '%s','UPDATE_STEP','OFFLINE_SYNC','sync-1',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
                    """.formatted(operator, UUID.randomUUID()));

            rejects(statement, obligationNotification(operator, "assignment-1"), "23505");
            rejects(statement, """
                    INSERT INTO operator_notifications(company_id,site_id,recipient_id,event_type,
                        reason_code,source_type,source_key,occurred_at,created_at)
                    VALUES (1,1,%d,'SYNC_REQUIRES_ATTENTION','VERSION_CONFLICT',
                        'OFFLINE_SYNC','invalid-sync',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
                    """.formatted(operator), "23514");
            rejects(statement, """
                    INSERT INTO operator_notifications(company_id,site_id,recipient_id,event_type,
                        reason_code,resource_type,resource_id,client_operation_id,operation_type,
                        source_type,source_key,occurred_at,created_at)
                    VALUES (1,1,%d,'SYNC_REQUIRES_ATTENTION','VERSION_CONFLICT','OBLIGATION',99,
                        '%s','UPDATE_STEP','OFFLINE_SYNC','invalid-resource',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
                    """.formatted(operator, UUID.randomUUID()), "23514");

            try (var result = statement.executeQuery(
                    "SELECT COUNT(*) FROM operator_notification_projection_state WHERE id=1")) {
                assertThat(result.next()).isTrue();
                assertThat(result.getLong(1)).isEqualTo(1);
            }
        }
    }

    private String obligationNotification(long operator, String sourceKey) {
        return """
                INSERT INTO operator_notifications(company_id,site_id,recipient_id,event_type,
                    reason_code,resource_type,resource_id,source_type,source_key,occurred_at,created_at)
                VALUES (1,1,%d,'OBLIGATION_ASSIGNED','ASSIGNED_TO_OPERATOR','OBLIGATION',99,
                    'ASSIGNMENT','%s',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
                """.formatted(operator, sourceKey);
    }

    private long user(Statement statement) throws SQLException {
        try (var result = statement.executeQuery("""
                INSERT INTO users(full_name,email,password_hash,role,created_at,company_id,site_id)
                VALUES ('Operator','operator-%s@example.test','not-a-password','OPERATOR',CURRENT_TIMESTAMP,1,1)
                RETURNING id
                """.formatted(UUID.randomUUID()))) {
            assertThat(result.next()).isTrue();
            return result.getLong(1);
        }
    }

    private void rejects(Statement statement, String sql, String state) {
        assertThatThrownBy(() -> statement.execute(sql)).isInstanceOf(SQLException.class)
                .satisfies(error -> assertThat(((SQLException) error).getSQLState()).isEqualTo(state));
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
