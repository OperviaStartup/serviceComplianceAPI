package com.api.servicecompliance.reporting.domain.model;

import java.time.Instant;
import java.util.UUID;

public record OperatorNotificationSource(Long companyId, Long siteId, Long recipientId,
                                         NotificationType eventType, String reasonCode,
                                         String resourceType, Long resourceId,
                                         UUID clientOperationId, String operationType,
                                         String sourceType, String sourceKey,
                                         Instant occurredAt) {
}
