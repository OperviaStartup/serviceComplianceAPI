package com.api.servicecompliance.reporting.infrastructure;

import com.api.servicecompliance.reporting.application.AlertDeliveryService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.alerts.delivery-enabled", havingValue = "true", matchIfMissing = true)
public class AlertDeliveryJob {
    private final AlertDeliveryService deliveries;

    public AlertDeliveryJob(AlertDeliveryService deliveries) {
        this.deliveries = deliveries;
    }

    @Scheduled(fixedDelayString = "${app.alerts.delivery-delay-ms:30000}")
    public void deliver() {
        for (Long deliveryId : deliveries.dueIds(100)) {
            deliveries.deliver(deliveryId);
        }
    }
}
