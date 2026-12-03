package com.api.servicecompliance.reporting.infrastructure;

import com.api.servicecompliance.reporting.application.OperatorNotificationGenerationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.notifications.generation-enabled", havingValue = "true", matchIfMissing = true)
public class OperatorNotificationGenerationJob {
    private final OperatorNotificationGenerationService notifications;

    public OperatorNotificationGenerationJob(OperatorNotificationGenerationService notifications) {
        this.notifications = notifications;
    }

    @Scheduled(fixedDelayString = "${app.notifications.generation-delay-ms:30000}")
    public void generate() {
        notifications.evaluate();
    }
}
