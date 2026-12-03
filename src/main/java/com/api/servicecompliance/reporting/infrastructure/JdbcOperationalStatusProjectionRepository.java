package com.api.servicecompliance.reporting.infrastructure;

import com.api.servicecompliance.reporting.domain.model.ComplianceReport;
import com.api.servicecompliance.reporting.domain.model.OperationalObligation;
import com.api.servicecompliance.reporting.domain.model.OperationalStatus;
import com.api.servicecompliance.reporting.domain.repository.OperationalStatusProjectionRepository;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Repository
public class JdbcOperationalStatusProjectionRepository implements OperationalStatusProjectionRepository {
    private static final String OBLIGATION_PLAN = """
                FROM obligations obligation
                LEFT JOIN service_plans plan
                  ON plan.id = obligation.source_plan_id
                 AND plan.company_id = obligation.company_id
            """;
    private static final String SITE_SCOPE = """
                WHERE obligation.company_id = :companyId
                  AND obligation.site_id = :siteId
            """;
    private static final String PROJECTION = """
            WITH operational_projection AS (
                SELECT obligation.id AS obligation_id,
                       plan.service_id,
                       obligation.site_id,
                       obligation.site_name,
                       obligation.assigned_operator_id AS operator_id,
                       operator.full_name AS operator_name,
                       obligation.title AS activity,
                       obligation.starts_at,
                       obligation.due_at,
                       COALESCE(obligation.timezone, 'America/Lima') AS timezone,
                       obligation.source_plan_id,
                       obligation.source_plan_version,
                       COALESCE(obligation.starts_at, obligation.due_at) AS sort_at,
                       EXISTS (
                           SELECT 1 FROM executions submitted
                           WHERE submitted.obligation_id = obligation.id AND submitted.state = 'SUBMITTED'
                       ) AS review_ready,
                       CASE
                           WHEN EXISTS (
                               SELECT 1
                               FROM executions execution
                               JOIN operational_exceptions exception
                                 ON exception.execution_id = execution.id
                               WHERE execution.obligation_id = obligation.id
                           ) THEN 'EXCEPTED'
                           WHEN obligation.status = 'SUBMITTED' THEN 'SUBMITTED'
                           WHEN obligation.starts_at IS NOT NULL
                                AND (obligation.status = 'OVERDUE' OR obligation.due_at <= :asOf)
                               THEN 'OVERDUE'
                           WHEN obligation.status = 'IN_PROGRESS' THEN 'IN_PROGRESS'
                           ELSE 'ASSIGNED'
                       END AS operational_status
            """ + OBLIGATION_PLAN + """
                JOIN users operator
                  ON operator.id = obligation.assigned_operator_id
                 AND operator.company_id = obligation.company_id
                 AND operator.site_id = obligation.site_id
            """ + SITE_SCOPE + """
                  AND obligation.assigned_operator_id IS NOT NULL
            """;
    private static final String REPORT_PERIOD = SITE_SCOPE + """
                  AND COALESCE(obligation.starts_at, obligation.due_at) >= :fromInclusive
                  AND COALESCE(obligation.starts_at, obligation.due_at) < :toExclusive
            """;
    private static final String REPORT_FILTER = REPORT_PERIOD + """
                  AND (:allServices = TRUE OR plan.service_id = :serviceId)
            """;
    private static final String CASE_SCOPE = """
                  ON current_case.obligation_id = obligation.id
                 AND current_case.company_id = obligation.company_id
                 AND current_case.site_id = obligation.site_id
            """;
    private static final String REPORT_EVALUATIONS = """
                SELECT COUNT(*) AS obligations,
                       COUNT(decision.id) AS evaluated,
                       COUNT(CASE WHEN decision.outcome = 'COMPLIANT' THEN 1 END) AS compliant,
                       COUNT(CASE WHEN decision.outcome = 'EXCEPTION_ACCEPTED' THEN 1 END) AS accepted,
                       COUNT(CASE WHEN decision.outcome = 'NON_COMPLIANT' THEN 1 END) AS non_compliant,
                       COUNT(CASE WHEN decision.id IS NULL AND EXISTS (
                           SELECT 1 FROM executions submitted
                           WHERE submitted.obligation_id = obligation.id
                             AND submitted.state = 'SUBMITTED'
                       ) THEN 1 END) AS pending
            """ + OBLIGATION_PLAN + " LEFT JOIN compliance_cases current_case\n" + CASE_SCOPE + """
                LEFT JOIN compliance_results decision
                  ON decision.compliance_case_id = current_case.id
                 AND decision.decision_version = current_case.decision_version
            """ + REPORT_FILTER;
    private static final String REPORT_EXCEPTIONS = """
                SELECT COUNT(*) AS recorded_exceptions,
                       COUNT(DISTINCT execution.obligation_id) AS affected_obligations
            """ + OBLIGATION_PLAN + """
                JOIN executions execution ON execution.obligation_id = obligation.id
                JOIN operational_exceptions exception ON exception.execution_id = execution.id
            """ + REPORT_FILTER;
    private static final String REPORT_CORRECTIVES = """
                SELECT COUNT(*) AS total_actions,
                       COUNT(CASE WHEN action.state = 'CLOSED' THEN 1 END) AS closed_actions,
                       COUNT(CASE WHEN action.state = 'ATTENTION_SUBMITTED' THEN 1 END) AS awaiting_verification,
                       COUNT(CASE WHEN action.state IN ('ASSIGNED', 'RETURNED')
                                  AND action.target_date < :limaDate THEN 1 END) AS overdue_actions
            """ + OBLIGATION_PLAN + " JOIN compliance_cases current_case\n" + CASE_SCOPE + """
                JOIN corrective_actions action ON action.compliance_case_id = current_case.id
                  AND action.company_id = obligation.company_id
                  AND action.site_id = obligation.site_id
            """ + REPORT_FILTER;

    private final NamedParameterJdbcTemplate jdbc;

    public JdbcOperationalStatusProjectionRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public ProjectionResult query(ProjectionFilter filter, ProjectionPosition position, int limit) {
        MapSqlParameterSource parameters = parameters(filter).addValue("pageSize", limit + 1);
        String cte = projection(filter);
        String statusPredicate = " operational_status IN (:statuses)";
        String cursorPredicate = position == null ? "" : """
                 AND (sort_at > :cursorTime OR (sort_at = :cursorTime AND obligation_id > :cursorId))
                """;
        if (position != null) {
            parameters.addValue("cursorTime", Timestamp.from(position.sortAt()));
            parameters.addValue("cursorId", position.obligationId());
        }

        List<OperationalObligation> items = jdbc.query(cte + """
                SELECT * FROM operational_projection
                WHERE""" + statusPredicate + cursorPredicate + """
                ORDER BY sort_at, obligation_id
                LIMIT :pageSize
                """, parameters, this::map);

        EnumMap<OperationalStatus, Long> counts = new EnumMap<>(OperationalStatus.class);
        for (OperationalStatus status : OperationalStatus.values()) counts.put(status, 0L);
        jdbc.query(cte + """
                SELECT operational_status, COUNT(*) AS status_count
                FROM operational_projection
                WHERE""" + statusPredicate + """
                GROUP BY operational_status
                """, parameters, (RowCallbackHandler) result -> counts.put(
                OperationalStatus.valueOf(result.getString("operational_status")), result.getLong("status_count")));
        return new ProjectionResult(items, counts);
    }

    @Override
    public ComplianceReport report(ReportFilter filter) {
        var parameters = new MapSqlParameterSource()
                .addValue("companyId", filter.companyId())
                .addValue("siteId", filter.siteId())
                .addValue("fromInclusive", Timestamp.from(filter.fromInclusive()))
                .addValue("toExclusive", Timestamp.from(filter.toExclusive()))
                .addValue("limaDate", Date.valueOf(filter.limaDate()))
                .addValue("allServices", filter.serviceId() == null)
                .addValue("serviceId", filter.serviceId(), java.sql.Types.BIGINT);
        String siteName = jdbc.queryForObject("SELECT name FROM sites WHERE id = :siteId AND company_id = :companyId",
                parameters, String.class);
        var services = jdbc.query("""
                SELECT DISTINCT service.id, service.name
                """ + OBLIGATION_PLAN + """
                JOIN company_services service ON service.id = plan.service_id
                                             AND service.company_id = obligation.company_id
                """ + REPORT_PERIOD + """
                ORDER BY service.name, service.id
                """, parameters, (row, index) -> new ComplianceReport.ServiceOption(row.getLong("id"), row.getString("name")));
        var exceptions = jdbc.queryForObject(REPORT_EXCEPTIONS, parameters, (row, index) ->
                new ComplianceReport.Exceptions(row.getLong("recorded_exceptions"), row.getLong("affected_obligations")));
        var correctives = jdbc.queryForObject(REPORT_CORRECTIVES, parameters, (row, index) -> {
            long total = row.getLong("total_actions");
            long closed = row.getLong("closed_actions");
            return new ComplianceReport.CorrectiveActions(total, total - closed,
                    row.getLong("awaiting_verification"), closed, row.getLong("overdue_actions"));
        });
        return jdbc.queryForObject(REPORT_EVALUATIONS, parameters, (row, index) -> {
            long obligations = row.getLong("obligations");
            long pending = row.getLong("pending");
            return new ComplianceReport(siteName, services, obligations,
                    new ComplianceReport.Evaluations(row.getLong("compliant"), row.getLong("accepted"),
                            row.getLong("non_compliant"), pending, obligations - row.getLong("evaluated") - pending),
                    exceptions, correctives);
        });
    }

    private String projection(ProjectionFilter filter) {
        StringBuilder sql = new StringBuilder(PROJECTION);
        if (filter.serviceId() != null) sql.append(" AND plan.service_id = :serviceId\n");
        if (filter.operatorId() != null) sql.append(" AND obligation.assigned_operator_id = :operatorId\n");
        if (filter.fromInclusive() != null)
            sql.append(" AND COALESCE(obligation.starts_at, obligation.due_at) >= :fromInclusive\n");
        if (filter.toExclusive() != null)
            sql.append(" AND COALESCE(obligation.starts_at, obligation.due_at) < :toExclusive\n");
        return sql.append(")\n").toString();
    }

    private MapSqlParameterSource parameters(ProjectionFilter filter) {
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("companyId", filter.companyId())
                .addValue("siteId", filter.siteId())
                .addValue("asOf", Timestamp.from(filter.asOf()))
                .addValue("statuses", filter.statuses().stream().map(Enum::name).toList());
        if (filter.serviceId() != null) parameters.addValue("serviceId", filter.serviceId());
        if (filter.operatorId() != null) parameters.addValue("operatorId", filter.operatorId());
        if (filter.fromInclusive() != null) parameters.addValue("fromInclusive", Timestamp.from(filter.fromInclusive()));
        if (filter.toExclusive() != null) parameters.addValue("toExclusive", Timestamp.from(filter.toExclusive()));
        return parameters;
    }

    private OperationalObligation map(ResultSet result, int row) throws SQLException {
        return new OperationalObligation(result.getLong("obligation_id"), nullableLong(result, "service_id"),
                result.getLong("site_id"), result.getString("site_name"), result.getLong("operator_id"),
                result.getString("operator_name"), result.getString("activity"),
                instant(result, "starts_at"), instant(result, "due_at"), result.getString("timezone"),
                nullableLong(result, "source_plan_id"), nullableInteger(result, "source_plan_version"),
                OperationalStatus.valueOf(result.getString("operational_status")), instant(result, "sort_at"),
                result.getBoolean("review_ready"));
    }

    private static Long nullableLong(ResultSet result, String column) throws SQLException {
        long value = result.getLong(column);
        return result.wasNull() ? null : value;
    }

    private static Integer nullableInteger(ResultSet result, String column) throws SQLException {
        int value = result.getInt(column);
        return result.wasNull() ? null : value;
    }

    private static Instant instant(ResultSet result, String column) throws SQLException {
        Timestamp value = result.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
