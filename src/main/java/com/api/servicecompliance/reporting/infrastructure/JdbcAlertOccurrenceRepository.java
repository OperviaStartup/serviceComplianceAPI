package com.api.servicecompliance.reporting.infrastructure;

import com.api.servicecompliance.reporting.application.AlertOccurrence;
import com.api.servicecompliance.reporting.domain.model.AlertRule;
import com.api.servicecompliance.reporting.domain.repository.AlertOccurrenceRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

@Repository
public class JdbcAlertOccurrenceRepository implements AlertOccurrenceRepository {
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private final JdbcTemplate jdbc;

    public JdbcAlertOccurrenceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<AlertOccurrence> findQualifying(AlertRule rule, Instant now) {
        return (switch (rule.getEventType()) {
            case UPCOMING -> obligations(rule, now, true);
            case OVERDUE -> obligations(rule, now, false);
            case SUBMITTED_FOR_REVIEW -> submittedExecutions(rule);
            case EXCEPTION -> exceptions(rule);
            case CORRECTIVE_ASSIGNED -> correctiveEvents(rule, "ASSIGNED");
            case CORRECTIVE_SUBMITTED -> correctiveEvents(rule, "ATTENTION_SUBMITTED");
            case CORRECTIVE_OVERDUE -> overdueCorrectives(rule, now);
        }).stream().filter(occurrence -> !occurrence.occurredAt().isBefore(rule.getActiveFrom())).toList();
    }

    private List<AlertOccurrence> obligations(AlertRule rule, Instant now, boolean upcoming) {
        String comparison = upcoming
                ? "o.due_at > ? AND o.due_at <= ? AND o.status IN ('ASSIGNED','IN_PROGRESS')"
                : "o.due_at <= ? AND o.status IN ('ASSIGNED','IN_PROGRESS','OVERDUE')";
        String sql = """
                SELECT o.company_id, o.site_id, o.id, o.due_at
                FROM obligations o
                WHERE o.company_id = ? %s AND %s
                ORDER BY o.due_at, o.id
                """.formatted(scope(rule, "o"), comparison);
        List<Object> parameters = new ArrayList<>();
        parameters.add(rule.getCompanyId());
        addSite(parameters, rule);
        parameters.add(Timestamp.from(now));
        if (upcoming) {
            parameters.add(Timestamp.from(now.plusSeconds(rule.getLeadMinutes() * 60L)));
        }
        return jdbc.query(sql, (result, row) -> {
            Instant dueAt = result.getTimestamp("due_at").toInstant();
            String event = upcoming ? "UPCOMING" : "OVERDUE";
            String identity = event + ":" + (upcoming ? rule.getLeadMinutes() + ":" : "") + dueAt;
            return new AlertOccurrence(result.getLong("company_id"), result.getLong("site_id"),
                    "OBLIGATION", result.getLong("id"), identity,
                    upcoming ? "Obligación próxima a vencer" : "Obligación vencida", dueAt);
        }, parameters.toArray());
    }

    private List<AlertOccurrence> submittedExecutions(AlertRule rule) {
        String sql = """
                SELECT o.company_id, o.site_id, e.id, e.submitted_at, e.version
                FROM executions e
                JOIN obligations o ON o.id = e.obligation_id
                WHERE o.company_id = ? %s
                  AND e.state = 'SUBMITTED' AND e.submitted_at IS NOT NULL
                ORDER BY e.submitted_at, e.id
                """.formatted(scope(rule, "o"));
        return jdbc.query(sql, (result, row) -> new AlertOccurrence(
                        result.getLong("company_id"), result.getLong("site_id"), "EXECUTION",
                        result.getLong("id"), "SUBMITTED:" + result.getLong("version"),
                        "Ejecución enviada a revisión", result.getTimestamp("submitted_at").toInstant()),
                parameters(rule));
    }

    private List<AlertOccurrence> exceptions(AlertRule rule) {
        String sql = """
                SELECT o.company_id, o.site_id, x.id, x.reported_at
                FROM operational_exceptions x
                JOIN executions e ON e.id = x.execution_id
                JOIN obligations o ON o.id = e.obligation_id
                WHERE o.company_id = ? %s
                ORDER BY x.reported_at, x.id
                """.formatted(scope(rule, "o"));
        return jdbc.query(sql, (result, row) -> new AlertOccurrence(
                        result.getLong("company_id"), result.getLong("site_id"), "OPERATIONAL_EXCEPTION",
                        result.getLong("id"), "EXCEPTION:" + result.getLong("id"),
                        "Excepción operativa reportada", result.getTimestamp("reported_at").toInstant()),
                parameters(rule));
    }

    private List<AlertOccurrence> correctiveEvents(AlertRule rule, String state) {
        String sql = """
                SELECT a.company_id, a.site_id, a.id, ev.action_version, ev.occurred_at
                FROM corrective_action_events ev
                JOIN corrective_actions a ON a.id = ev.corrective_action_id
                WHERE a.company_id = ? %s AND ev.to_state = ?
                ORDER BY ev.occurred_at, ev.id
                """.formatted(scope(rule, "a"));
        String title = state.equals("ASSIGNED")
                ? "Acción correctiva asignada" : "Atención correctiva enviada";
        String occurrence = state.equals("ASSIGNED") ? "ASSIGNED:" : "SUBMITTED:";
        return jdbc.query(sql, (result, row) -> new AlertOccurrence(
                        result.getLong("company_id"), result.getLong("site_id"), "CORRECTIVE_ACTION",
                        result.getLong("id"), occurrence + result.getLong("action_version"), title,
                        result.getTimestamp("occurred_at").toInstant()),
                parameters(rule, state));
    }

    private List<AlertOccurrence> overdueCorrectives(AlertRule rule, Instant now) {
        LocalDate today = now.atZone(LIMA).toLocalDate();
        String sql = """
                SELECT a.company_id, a.site_id, a.id, a.target_date
                FROM corrective_actions a
                WHERE a.company_id = ? %s
                  AND a.state IN ('ASSIGNED','RETURNED') AND a.target_date < ?
                ORDER BY a.target_date, a.id
                """.formatted(scope(rule, "a"));
        return jdbc.query(sql, (result, row) -> {
            LocalDate targetDate = result.getDate("target_date").toLocalDate();
            Instant occurredAt = targetDate.plusDays(1).atStartOfDay(LIMA).toInstant();
            return new AlertOccurrence(result.getLong("company_id"), result.getLong("site_id"),
                    "CORRECTIVE_ACTION", result.getLong("id"), "OVERDUE:" + targetDate,
                    "Acción correctiva vencida", occurredAt);
        }, parameters(rule, Date.valueOf(today)));
    }

    private static String scope(AlertRule rule, String alias) {
        return rule.getSiteId() == null ? "" : "AND " + alias + ".site_id = ?";
    }

    private static void addSite(List<Object> parameters, AlertRule rule) {
        if (rule.getSiteId() != null) {
            parameters.add(rule.getSiteId());
        }
    }

    private static Object[] parameters(AlertRule rule, Object... trailing) {
        List<Object> parameters = new ArrayList<>();
        parameters.add(rule.getCompanyId());
        addSite(parameters, rule);
        parameters.addAll(List.of(trailing));
        return parameters.toArray();
    }
}
