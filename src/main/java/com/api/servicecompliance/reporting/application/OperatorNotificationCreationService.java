package com.api.servicecompliance.reporting.application;

import com.api.servicecompliance.reporting.domain.model.OperatorNotification;
import com.api.servicecompliance.reporting.domain.model.OperatorNotificationSource;
import com.api.servicecompliance.reporting.domain.repository.OperatorNotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
@Service
public class OperatorNotificationCreationService {
    private final OperatorNotificationRepository notifications;

    public OperatorNotificationCreationService(OperatorNotificationRepository notifications) {
        this.notifications = notifications;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean create(OperatorNotificationSource source, Instant now) {
        if (notifications.existsByRecipientIdAndSourceTypeAndSourceKey(
                source.recipientId(), source.sourceType(), source.sourceKey())) {
            return false;
        }
        notifications.saveAndFlush(new OperatorNotification(source.companyId(), source.siteId(),
                source.recipientId(), source.eventType(), source.reasonCode(), source.resourceType(),
                source.resourceId(), source.clientOperationId(), source.operationType(),
                source.sourceType(), source.sourceKey(), source.occurredAt(), now));
        return true;
    }
}
