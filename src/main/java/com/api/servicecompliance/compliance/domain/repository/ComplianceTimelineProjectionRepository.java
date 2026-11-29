package com.api.servicecompliance.compliance.domain.repository;

import com.api.servicecompliance.compliance.domain.model.ComplianceTimelineEvent;
import com.api.servicecompliance.compliance.domain.model.ComplianceTimelineEventType;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ComplianceTimelineProjectionRepository {
    Optional<CaseSnapshot> findCaseInScope(Long caseId, Long companyId, Long siteId);

    List<ComplianceTimelineEvent> findEvents(Long caseId, Long obligationId, Instant asOf,
                                             TimelinePosition position, int limit);

    record CaseSnapshot(
            Long caseId,
            Long obligationId,
            long decisionVersion,
            Long caseCreatedBy,
            Instant caseCreatedAt,
            String obligationTitle,
            Instant obligationStartsAt,
            Instant obligationDueAt,
            String obligationStatus,
            Long sourcePlanId,
            Integer sourcePlanVersion,
            Long sourceDefinitionId,
            Long sourceDefinitionVersion) {}

    record TimelinePosition(
            Instant occurredAt,
            ComplianceTimelineEventType eventType,
            String eventId) {}
}
