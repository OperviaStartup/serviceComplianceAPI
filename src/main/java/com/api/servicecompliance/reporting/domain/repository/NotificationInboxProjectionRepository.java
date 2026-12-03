package com.api.servicecompliance.reporting.domain.repository;

import com.api.servicecompliance.reporting.domain.model.NotificationType;
import com.api.servicecompliance.shared.domain.Role;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface NotificationInboxProjectionRepository {
    ProjectionResult query(ProjectionFilter filter, ProjectionPosition position, int limit);

    record ProjectionFilter(Long recipientId, Long companyId, Long siteId, Role role,
                            Set<NotificationType> types, Boolean read, Instant asOf) {}
    record ProjectionPosition(Instant occurredAt, long id) {}
    record ProjectionItem(String kind, long id, NotificationType type, String reasonCode,
                          String title, boolean resourceVisible, String resourceType,
                          Long resourceId, UUID clientOperationId, String operationType,
                          Instant occurredAt, Instant createdAt, Instant readAt) {}
    record ProjectionResult(List<ProjectionItem> items, long unreadCount) {}
}
