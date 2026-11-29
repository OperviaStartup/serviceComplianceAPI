package com.api.servicecompliance.reporting.application;

import java.time.Instant;

public record AlertOccurrence(Long companyId, Long siteId, String resourceType, Long resourceId,
                              String occurrenceKey, String title, Instant occurredAt) {
}
