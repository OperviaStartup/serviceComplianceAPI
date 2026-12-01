package com.api.servicecompliance.reporting.infrastructure;

import com.api.servicecompliance.reporting.application.AlertGenerationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.alerts.generation-enabled", havingValue = "true", matchIfMissing = true)
public class AlertGenerationJob {
    private final AlertGenerationService alerts;

    public AlertGenerationJob(AlertGenerationService alerts) {
        this.alerts = alerts;
    }

    @Scheduled(fixedDelayString = "${app.alerts.generation-delay-ms:30000}")
    public void generate() {
        alerts.evaluate();
    }
}
