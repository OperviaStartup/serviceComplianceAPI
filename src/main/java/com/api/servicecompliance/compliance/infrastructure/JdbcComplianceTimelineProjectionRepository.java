package com.api.servicecompliance.compliance.infrastructure;

import com.api.servicecompliance.compliance.domain.model.ComplianceTimelineEvent;
import com.api.servicecompliance.compliance.domain.model.ComplianceTimelineEventType;
import com.api.servicecompliance.compliance.domain.model.TimelineActorKind;
import com.api.servicecompliance.compliance.domain.repository.ComplianceTimelineProjectionRepository;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class JdbcComplianceTimelineProjectionRepository implements ComplianceTimelineProjectionRepository {
    private static final String EVENT_PROJECTION = """
            SELECT 'execution:' || CAST(execution.id AS VARCHAR) || ':started' AS event_id,
                   'EXECUTION_STARTED' AS event_type, execution.started_at AS occurred_at,
                   execution.operator_id AS actor_id, 'USER' AS actor_kind,
                   execution.obligation_id, execution.id AS execution_id,
                   CAST(NULL AS BIGINT) AS evidence_id, CAST(NULL AS BIGINT) AS exception_id,
                   CAST(NULL AS BIGINT) AS result_id, CAST(NULL AS BIGINT) AS observation_id,
                   CAST(NULL AS BIGINT) AS action_id, CAST(NULL AS BIGINT) AS submission_id,
                   'IN_PROGRESS' AS text_value, CAST(NULL AS BIGINT) AS number_value,
                   CAST(NULL AS BIGINT) AS related_value
              FROM executions execution
             WHERE execution.obligation_id = :obligationId AND execution.started_at IS NOT NULL
            UNION ALL
            SELECT 'execution:' || CAST(execution.id AS VARCHAR) || ':submitted',
                   'EXECUTION_SUBMITTED', execution.submitted_at, execution.operator_id, 'USER',
                   execution.obligation_id, execution.id,
                   CAST(NULL AS BIGINT), CAST(NULL AS BIGINT), CAST(NULL AS BIGINT),
                   CAST(NULL AS BIGINT), CAST(NULL AS BIGINT), CAST(NULL AS BIGINT),
                   'SUBMITTED', CAST(NULL AS BIGINT), CAST(NULL AS BIGINT)
              FROM executions execution
             WHERE execution.obligation_id = :obligationId AND execution.submitted_at IS NOT NULL
            UNION ALL
            SELECT 'execution:' || CAST(execution.id AS VARCHAR) || ':recorded',
                   'EXECUTION_RECORDED', execution.executed_at, execution.operator_id, 'USER',
                   execution.obligation_id, execution.id,
                   CAST(NULL AS BIGINT), CAST(NULL AS BIGINT), CAST(NULL AS BIGINT),
                   CAST(NULL AS BIGINT), CAST(NULL AS BIGINT), CAST(NULL AS BIGINT),
                   CAST(execution.state AS VARCHAR), CAST(NULL AS BIGINT), CAST(NULL AS BIGINT)
              FROM executions execution
             WHERE execution.obligation_id = :obligationId AND execution.state = 'LEGACY'
            UNION ALL
            SELECT 'evidence:' || CAST(evidence.id AS VARCHAR) || ':attached',
                   'EVIDENCE_ATTACHED', evidence.created_at, evidence.created_by,
                   CASE WHEN evidence.created_by IS NULL THEN 'LEGACY_UNKNOWN' ELSE 'USER' END,
                   execution.obligation_id, execution.id, evidence.id,
                   CAST(NULL AS BIGINT), CAST(NULL AS BIGINT), CAST(NULL AS BIGINT),
                   CAST(NULL AS BIGINT), CAST(NULL AS BIGINT), CAST(evidence.type AS VARCHAR),
                   COALESCE(evidence.evidence_requirement_id, evidence.photo_requirement_id),
                   CAST(NULL AS BIGINT)
              FROM evidences evidence
              JOIN executions execution ON execution.id = evidence.execution_id
             WHERE execution.obligation_id = :obligationId
            UNION ALL
            SELECT 'exception:' || CAST(exception_record.id AS VARCHAR) || ':reported',
                   'EXCEPTION_REPORTED', exception_record.reported_at, exception_record.reported_by, 'USER',
                   execution.obligation_id, execution.id, CAST(NULL AS BIGINT), exception_record.id,
                   CAST(NULL AS BIGINT), CAST(NULL AS BIGINT), CAST(NULL AS BIGINT),
                   CAST(NULL AS BIGINT), CAST(exception_record.reason AS VARCHAR), exception_record.step_id,
                   CAST(NULL AS BIGINT)
              FROM operational_exceptions exception_record
              JOIN executions execution ON execution.id = exception_record.execution_id
             WHERE execution.obligation_id = :obligationId
            UNION ALL
            SELECT 'result:' || CAST(result.id AS VARCHAR) || ':recorded',
                   'COMPLIANCE_RESULT_RECORDED', result.decided_at, result.decided_by, 'USER',
                   :obligationId, result.execution_id, CAST(NULL AS BIGINT), CAST(NULL AS BIGINT),
                   result.id, result.source_observation_id, CAST(NULL AS BIGINT), CAST(NULL AS BIGINT),
                   CAST(result.outcome AS VARCHAR), result.decision_version, result.predecessor_result_id
              FROM compliance_results result
             WHERE result.compliance_case_id = :caseId
            UNION ALL
            SELECT 'observation:' || CAST(observation.id AS VARCHAR) || ':recorded',
                   CASE WHEN observation.revision = 1 THEN 'CLIENT_OBSERVATION_RECORDED'
                        ELSE 'CLIENT_OBSERVATION_AMENDED' END,
                   observation.recorded_at, observation.recorded_by, 'USER', :obligationId,
                   CAST(NULL AS BIGINT), CAST(NULL AS BIGINT), CAST(NULL AS BIGINT),
                   CAST(NULL AS BIGINT), observation.id, CAST(NULL AS BIGINT), CAST(NULL AS BIGINT),
                   CAST(observation.origin AS VARCHAR), observation.revision, observation.supersedes_observation_id
              FROM client_observations observation
             WHERE observation.compliance_case_id = :caseId
            UNION ALL
            SELECT 'action-event:' || CAST(action_event.id AS VARCHAR),
                   CASE WHEN action_event.action_version = 0 THEN 'CORRECTIVE_ACTION_ASSIGNED'
                        WHEN action_event.to_state = 'RETURNED' THEN 'CORRECTIVE_ACTION_RETURNED'
                        ELSE 'CORRECTIVE_ACTION_VERIFIED' END,
                   action_event.occurred_at, action_event.actor_id, 'USER', :obligationId,
                   CAST(NULL AS BIGINT), CAST(NULL AS BIGINT), CAST(NULL AS BIGINT),
                   CAST(NULL AS BIGINT), CAST(NULL AS BIGINT), action.id, CAST(NULL AS BIGINT),
                   CAST(action_event.to_state AS VARCHAR), action_event.action_version,
                   action.source_compliance_result_id
              FROM corrective_action_events action_event
              JOIN corrective_actions action ON action.id = action_event.corrective_action_id
             WHERE action.compliance_case_id = :caseId
               AND (action_event.action_version = 0 OR action_event.to_state IN ('RETURNED','CLOSED'))
            UNION ALL
            SELECT 'submission:' || CAST(submission.id AS VARCHAR) || ':submitted',
                   'CORRECTIVE_ATTENTION_SUBMITTED', submission.submitted_at,
                   submission.submitted_by, 'USER', :obligationId, CAST(NULL AS BIGINT),
                   CAST(NULL AS BIGINT), CAST(NULL AS BIGINT), CAST(NULL AS BIGINT),
                   CAST(NULL AS BIGINT), action.id, submission.id, 'ATTENTION_SUBMITTED',
                   submission.submission_number, submission.action_version
              FROM corrective_action_submissions submission
              JOIN corrective_actions action ON action.id = submission.corrective_action_id
             WHERE action.compliance_case_id = :caseId
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public JdbcComplianceTimelineProjectionRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<CaseSnapshot> findCaseInScope(Long caseId, Long companyId, Long siteId) {
        String sql = """
                SELECT compliance_case.id AS case_id, compliance_case.obligation_id,
                       compliance_case.decision_version, compliance_case.created_by,
                       compliance_case.created_at, obligation.title, obligation.starts_at,
                       obligation.due_at, obligation.status, obligation.source_plan_id,
                       obligation.source_plan_version, obligation.source_definition_id,
                       obligation.source_definition_version
                  FROM compliance_cases compliance_case
                  JOIN obligations obligation ON obligation.id = compliance_case.obligation_id
                 WHERE compliance_case.id = :caseId AND compliance_case.company_id = :companyId
                   AND compliance_case.site_id = :siteId
                """;
        var parameters = new MapSqlParameterSource().addValue("caseId", caseId)
                .addValue("companyId", companyId).addValue("siteId", siteId);
        return jdbc.query(sql, parameters, (result, row) -> new CaseSnapshot(
                result.getLong("case_id"), result.getLong("obligation_id"),
                result.getLong("decision_version"), result.getLong("created_by"),
                instant(result, "created_at"), result.getString("title"),
                instant(result, "starts_at"), instant(result, "due_at"),
                result.getString("status"), nullableLong(result, "source_plan_id"),
                nullableInteger(result, "source_plan_version"),
                nullableLong(result, "source_definition_id"),
                nullableLong(result, "source_definition_version"))).stream().findFirst();
    }

    @Override
    public List<ComplianceTimelineEvent> findEvents(Long caseId, Long obligationId, Instant asOf,
                                                     TimelinePosition position, int limit) {
        String cursorPredicate = position == null ? "" : """
                AND (occurred_at > :cursorAt
                     OR (occurred_at = :cursorAt AND event_type > :cursorType)
                     OR (occurred_at = :cursorAt AND event_type = :cursorType AND event_id > :cursorId))
                """;
        String sql = "SELECT * FROM (" + EVENT_PROJECTION + ") timeline WHERE occurred_at <= :asOf "
                + cursorPredicate + " ORDER BY occurred_at, event_type, event_id LIMIT :limit";
        var parameters = new MapSqlParameterSource().addValue("caseId", caseId)
                .addValue("obligationId", obligationId).addValue("asOf", Timestamp.from(asOf))
                .addValue("limit", limit);
        if (position != null) {
            parameters.addValue("cursorAt", Timestamp.from(position.occurredAt()))
                    .addValue("cursorType", position.eventType().name())
                    .addValue("cursorId", position.eventId());
        }
        return jdbc.query(sql, parameters, (result, row) -> event(result));
    }

    private static ComplianceTimelineEvent event(ResultSet result) throws SQLException {
        ComplianceTimelineEventType type = ComplianceTimelineEventType.valueOf(result.getString("event_type"));
        Map<String, Object> attributes = attributes(type, result.getString("text_value"),
                nullableLong(result, "number_value"), nullableLong(result, "related_value"));
        return new ComplianceTimelineEvent(result.getString("event_id"), type, 1,
                new ComplianceTimelineEvent.TimelineActor(
                        TimelineActorKind.valueOf(result.getString("actor_kind")),
                        nullableLong(result, "actor_id")),
                instant(result, "occurred_at"), new ComplianceTimelineEvent.TimelineReferences(
                nullableLong(result, "obligation_id"), nullableLong(result, "execution_id"),
                nullableLong(result, "evidence_id"), nullableLong(result, "exception_id"),
                nullableLong(result, "result_id"), nullableLong(result, "observation_id"),
                nullableLong(result, "action_id"), nullableLong(result, "submission_id")), attributes);
    }

    private static Map<String, Object> attributes(ComplianceTimelineEventType type, String text,
                                                   Long number, Long related) {
        Map<String, Object> values = new LinkedHashMap<>();
        switch (type) {
            case EXECUTION_STARTED, EXECUTION_SUBMITTED, EXECUTION_RECORDED -> values.put("state", text);
            case EVIDENCE_ATTACHED -> {
                values.put("evidenceType", text);
                put(values, "requirementId", number);
            }
            case EXCEPTION_REPORTED -> {
                values.put("reason", text);
                put(values, "stepId", number);
            }
            case COMPLIANCE_RESULT_RECORDED -> {
                values.put("outcome", text);
                values.put("decisionVersion", number);
                put(values, "predecessorResultId", related);
            }
            case CLIENT_OBSERVATION_RECORDED, CLIENT_OBSERVATION_AMENDED -> {
                values.put("origin", text);
                values.put("revision", number);
                put(values, "supersedesObservationId", related);
            }
            case CORRECTIVE_ACTION_ASSIGNED, CORRECTIVE_ACTION_RETURNED, CORRECTIVE_ACTION_VERIFIED -> {
                values.put("state", text);
                values.put("actionVersion", number);
                put(values, "sourceComplianceResultId", related);
            }
            case CORRECTIVE_ATTENTION_SUBMITTED -> {
                values.put("state", text);
                values.put("submissionNumber", number);
                put(values, "actionVersion", related);
            }
        }
        return values;
    }

    private static void put(Map<String, Object> values, String key, Object value) {
        if (value != null) values.put(key, value);
    }

    private static Instant instant(ResultSet result, String column) throws SQLException {
        var timestamp = result.getTimestamp(column);
        return timestamp == null ? null : timestamp.toInstant();
    }

    private static Long nullableLong(ResultSet result, String column) throws SQLException {
        long value = result.getLong(column);
        return result.wasNull() ? null : value;
    }

    private static Integer nullableInteger(ResultSet result, String column) throws SQLException {
        int value = result.getInt(column);
        return result.wasNull() ? null : value;
    }
}
