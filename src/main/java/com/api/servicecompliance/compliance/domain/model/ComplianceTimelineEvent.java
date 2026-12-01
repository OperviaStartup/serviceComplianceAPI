package com.api.servicecompliance.compliance.domain.model;

import java.time.Instant;
import java.util.Map;

public record ComplianceTimelineEvent(
        String eventId,
        ComplianceTimelineEventType eventType,
        int eventVersion,
        TimelineActor actor,
        Instant occurredAt,
        TimelineReferences references,
        Map<String, Object> attributes) {

    public ComplianceTimelineEvent {
        attributes = Map.copyOf(attributes);
    }

    public record TimelineActor(TimelineActorKind kind, Long userId) {}

    public record TimelineReferences(
            Long obligationId,
            Long executionId,
            Long evidenceId,
            Long exceptionId,
            Long resultId,
            Long observationId,
            Long correctiveActionId,
            Long submissionId) {}
}
