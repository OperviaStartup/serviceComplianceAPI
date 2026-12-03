package com.api.servicecompliance.reporting.infrastructure;

import com.api.servicecompliance.reporting.domain.model.NotificationType;
import com.api.servicecompliance.reporting.domain.repository.NotificationInboxProjectionRepository;
import com.api.servicecompliance.shared.domain.Role;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.UUID;

@Repository
public class JdbcNotificationInboxProjectionRepository implements NotificationInboxProjectionRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public JdbcNotificationInboxProjectionRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public ProjectionResult query(ProjectionFilter filter, ProjectionPosition position, int limit) {
        QueryParts query = filter.role() == Role.OPERATOR
                ? operatorQuery(filter, position, limit)
                : supervisorQuery(filter, position, limit);
        var items = jdbc.query(query.sql(), query.parameters(), (result, row) -> map(result));
        long unreadCount = jdbc.queryForObject(
                query.unreadCountSql(), query.countParameters(), Long.class);
        return new ProjectionResult(items, unreadCount);
    }

    private QueryParts operatorQuery(ProjectionFilter filter, ProjectionPosition position, int limit) {
        String visibility = """
                ((notification.resource_type = 'OBLIGATION' AND EXISTS (
                    SELECT 1 FROM obligations obligation
                     WHERE obligation.id = notification.resource_id
                       AND obligation.company_id = notification.company_id
                       AND obligation.site_id = notification.site_id
                       AND obligation.assigned_operator_id = notification.recipient_id))
                 OR (notification.resource_type = 'CORRECTIVE_ACTION' AND EXISTS (
                    SELECT 1 FROM corrective_actions action
                     WHERE action.id = notification.resource_id
                       AND action.company_id = notification.company_id
                       AND action.site_id = notification.site_id
                       AND action.assignee_id = notification.recipient_id)))
                """;
        String base = """
                 FROM operator_notifications notification
                WHERE notification.recipient_id = :recipientId
                  AND notification.company_id = :companyId
                  AND notification.site_id = :siteId
                  AND notification.created_at <= :asOf
                  AND notification.event_type IN (:types)
                """ + readPredicate(filter.read());
        MapSqlParameterSource params = parameters(filter);
        String page = cursorPredicate(position, params)
                + " ORDER BY notification.occurred_at DESC, notification.id DESC LIMIT :pageSize";
        params.addValue("pageSize", limit + 1);
        String sql = "SELECT 'operator' AS kind, notification.id, notification.event_type, "
                + "notification.reason_code, CASE notification.event_type "
                + "WHEN 'OBLIGATION_ASSIGNED' THEN 'Nueva obligación asignada' "
                + "WHEN 'OBLIGATION_REASSIGNED' THEN 'Obligación reasignada' "
                + "WHEN 'CORRECTIVE_ACTION_ASSIGNED' THEN 'Nueva acción correctiva' "
                + "WHEN 'CORRECTIVE_ACTION_RETURNED' THEN 'Acción correctiva devuelta' "
                + "ELSE 'Sincronización requiere atención' END AS title, "
                + visibility + " AS resource_visible, notification.resource_type, notification.resource_id, "
                + "CAST(notification.client_operation_id AS VARCHAR) AS client_operation_id, "
                + "notification.operation_type, notification.occurred_at, notification.created_at, notification.read_at "
                + base + page;
        return new QueryParts(sql, params, "SELECT COUNT(*) " + base
                + " AND notification.read_at IS NULL", parameters(filter));
    }

    private QueryParts supervisorQuery(ProjectionFilter filter, ProjectionPosition position, int limit) {
        String base = """
                 FROM alerts notification
                WHERE notification.recipient_id = :recipientId
                  AND notification.company_id = :companyId
                  AND notification.site_id = :siteId
                  AND notification.created_at <= :asOf
                  AND notification.event_type IN (:types)
                """ + readPredicate(filter.read());
        MapSqlParameterSource params = parameters(filter);
        String page = cursorPredicate(position, params)
                + " ORDER BY notification.occurred_at DESC, notification.id DESC LIMIT :pageSize";
        params.addValue("pageSize", limit + 1);
        String sql = "SELECT 'alert' AS kind, notification.id, notification.event_type, "
                + "notification.event_type AS reason_code, notification.title, TRUE AS resource_visible, "
                + "notification.resource_type, notification.resource_id, NULL AS client_operation_id, "
                + "NULL AS operation_type, notification.occurred_at, notification.created_at, notification.read_at "
                + base + page;
        return new QueryParts(sql, params, "SELECT COUNT(*) " + base
                + " AND notification.read_at IS NULL", parameters(filter));
    }

    private static MapSqlParameterSource parameters(ProjectionFilter filter) {
        return new MapSqlParameterSource().addValue("recipientId", filter.recipientId())
                .addValue("companyId", filter.companyId()).addValue("siteId", filter.siteId())
                .addValue("asOf", Timestamp.from(filter.asOf()))
                .addValue("types", filter.types().stream().map(Enum::name).toList());
    }

    private static String readPredicate(Boolean read) {
        if (read == null) return "";
        return read ? " AND notification.read_at IS NOT NULL" : " AND notification.read_at IS NULL";
    }

    private static String cursorPredicate(ProjectionPosition position, MapSqlParameterSource params) {
        if (position == null) return "";
        params.addValue("cursorOccurredAt", Timestamp.from(position.occurredAt()))
                .addValue("cursorId", position.id());
        return " AND (notification.occurred_at < :cursorOccurredAt OR "
                + "(notification.occurred_at = :cursorOccurredAt AND notification.id < :cursorId))";
    }

    private static ProjectionItem map(ResultSet result) throws SQLException {
        String clientOperationId = result.getString("client_operation_id");
        return new ProjectionItem(result.getString("kind"), result.getLong("id"),
                NotificationType.valueOf(result.getString("event_type")),
                result.getString("reason_code"), result.getString("title"),
                result.getBoolean("resource_visible"), result.getString("resource_type"),
                nullableLong(result, "resource_id"),
                clientOperationId == null ? null : UUID.fromString(clientOperationId),
                result.getString("operation_type"), result.getTimestamp("occurred_at").toInstant(),
                result.getTimestamp("created_at").toInstant(),
                result.getTimestamp("read_at") == null ? null : result.getTimestamp("read_at").toInstant());
    }

    private static Long nullableLong(ResultSet result, String column) throws SQLException {
        long value = result.getLong(column);
        return result.wasNull() ? null : value;
    }

    private record QueryParts(String sql, MapSqlParameterSource parameters,
                              String unreadCountSql, MapSqlParameterSource countParameters) {}
}
