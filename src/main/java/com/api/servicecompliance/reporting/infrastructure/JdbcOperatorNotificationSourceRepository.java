package com.api.servicecompliance.reporting.infrastructure;

import com.api.servicecompliance.reporting.domain.model.NotificationType;
import com.api.servicecompliance.reporting.domain.model.OperatorNotificationSource;
import com.api.servicecompliance.reporting.domain.repository.OperatorNotificationSourceRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Repository
public class JdbcOperatorNotificationSourceRepository implements OperatorNotificationSourceRepository {
    private final JdbcTemplate jdbc;

    public JdbcOperatorNotificationSourceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<OperatorNotificationSource> findSince(Instant activatedAt) {
        List<OperatorNotificationSource> sources = new ArrayList<>();
        sources.addAll(assignments(activatedAt));
        sources.addAll(correctives(activatedAt));
        sources.addAll(synchronizations(activatedAt));
        return sources;
    }

    private List<OperatorNotificationSource> assignments(Instant activatedAt) {
        return jdbc.query("""
                SELECT h.id, o.company_id, o.site_id, h.new_operator_id, h.previous_operator_id,
                       h.obligation_id, h.assigned_at
                  FROM obligation_assignment_history h
                  JOIN obligations o ON o.id = h.obligation_id
                 WHERE h.assigned_at >= ?
                   AND NOT EXISTS (
                       SELECT 1 FROM operator_notifications projected
                        WHERE projected.recipient_id = h.new_operator_id
                          AND projected.source_type = 'ASSIGNMENT'
                          AND projected.source_key = CAST(h.id AS VARCHAR))
                 ORDER BY h.id
                """, (result, row) -> new OperatorNotificationSource(
                result.getLong("company_id"), result.getLong("site_id"),
                result.getLong("new_operator_id"),
                result.getObject("previous_operator_id") == null
                        ? NotificationType.OBLIGATION_ASSIGNED : NotificationType.OBLIGATION_REASSIGNED,
                result.getObject("previous_operator_id") == null
                        ? "ASSIGNED_TO_OPERATOR" : "REASSIGNED_TO_OPERATOR",
                "OBLIGATION", result.getLong("obligation_id"), null, null,
                "ASSIGNMENT", Long.toString(result.getLong("id")),
                result.getTimestamp("assigned_at").toInstant()), Timestamp.from(activatedAt));
    }

    private List<OperatorNotificationSource> correctives(Instant activatedAt) {
        return jdbc.query("""
                SELECT event.id, action.company_id, action.site_id, action.assignee_id,
                       action.id AS action_id, event.to_state, event.occurred_at
                  FROM corrective_action_events event
                  JOIN corrective_actions action ON action.id = event.corrective_action_id
                 WHERE event.occurred_at >= ?
                   AND event.to_state IN ('ASSIGNED', 'RETURNED')
                   AND NOT EXISTS (
                       SELECT 1 FROM operator_notifications projected
                        WHERE projected.recipient_id = action.assignee_id
                          AND projected.source_type = 'CORRECTIVE_EVENT'
                          AND projected.source_key = CAST(event.id AS VARCHAR))
                 ORDER BY event.id
                """, (result, row) -> {
            boolean assigned = "ASSIGNED".equals(result.getString("to_state"));
            return new OperatorNotificationSource(result.getLong("company_id"),
                    result.getLong("site_id"), result.getLong("assignee_id"),
                    assigned ? NotificationType.CORRECTIVE_ACTION_ASSIGNED
                            : NotificationType.CORRECTIVE_ACTION_RETURNED,
                    assigned ? "ACTION_ASSIGNED" : "ACTION_RETURNED",
                    "CORRECTIVE_ACTION", result.getLong("action_id"), null, null,
                    "CORRECTIVE_EVENT", Long.toString(result.getLong("id")),
                    result.getTimestamp("occurred_at").toInstant());
        }, Timestamp.from(activatedAt));
    }

    private List<OperatorNotificationSource> synchronizations(Instant activatedAt) {
        return jdbc.query("""
                SELECT operation.id, operation.company_id, actor.site_id, operation.actor_id,
                       operation.client_operation_id, operation.operation_type,
                       operation.result_code, operation.created_at
                  FROM offline_sync_operations operation
                  JOIN users actor ON actor.id = operation.actor_id
                 WHERE operation.created_at >= ?
                   AND operation.outcome = 'REQUIRES_ATTENTION'
                   AND NOT EXISTS (
                       SELECT 1 FROM operator_notifications projected
                        WHERE projected.recipient_id = operation.actor_id
                          AND projected.source_type = 'OFFLINE_SYNC'
                          AND projected.source_key = CAST(operation.client_operation_id AS VARCHAR))
                 ORDER BY operation.id
                """, (result, row) -> new OperatorNotificationSource(
                result.getLong("company_id"), result.getLong("site_id"),
                result.getLong("actor_id"), NotificationType.SYNC_REQUIRES_ATTENTION,
                result.getString("result_code"), null, null,
                UUID.fromString(result.getString("client_operation_id")),
                result.getString("operation_type"), "OFFLINE_SYNC",
                result.getString("client_operation_id"),
                result.getTimestamp("created_at").toInstant()), Timestamp.from(activatedAt));
    }
}
