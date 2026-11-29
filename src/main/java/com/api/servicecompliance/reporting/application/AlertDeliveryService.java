package com.api.servicecompliance.reporting.application;

import com.api.servicecompliance.authentication.domain.repository.UserRepository;
import com.api.servicecompliance.reporting.domain.model.AlertDeliveryStatus;
import com.api.servicecompliance.reporting.domain.repository.AlertDeliveryRepository;
import com.api.servicecompliance.reporting.domain.repository.AlertRepository;
import com.api.servicecompliance.shared.domain.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

@Service
public class AlertDeliveryService {
    private static final Logger LOGGER = LoggerFactory.getLogger(AlertDeliveryService.class);

    private final AlertDeliveryRepository deliveries;
    private final AlertRepository alerts;
    private final UserRepository users;
    private final AlertEmailSender emailSender;
    private final Clock clock;

    public AlertDeliveryService(AlertDeliveryRepository deliveries, AlertRepository alerts,
                                UserRepository users, AlertEmailSender emailSender, Clock clock) {
        this.deliveries = deliveries;
        this.alerts = alerts;
        this.users = users;
        this.emailSender = emailSender;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Long> dueIds(int limit) {
        return deliveries.findDueIds(AlertDeliveryStatus.PENDING, clock.instant(), PageRequest.of(0, limit));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deliver(Long deliveryId) {
        var now = clock.instant();
        var delivery = deliveries.lockById(deliveryId).orElse(null);
        if (delivery == null || delivery.getStatus() != AlertDeliveryStatus.PENDING
                || delivery.getNextAttemptAt().isAfter(now)) {
            return;
        }
        var alert = alerts.findById(delivery.getAlertId()).orElse(null);
        var recipient = alert == null ? null : users.findById(alert.getRecipientId()).orElse(null);
        if (alert == null || recipient == null || !recipient.isActive()
                || recipient.getRole() != Role.SUPERVISOR
                || !recipient.getCompanyId().equals(alert.getCompanyId())
                || !recipient.getSiteId().equals(alert.getSiteId())) {
            delivery.failPermanently(now);
            LOGGER.warn("Alert delivery {} stopped because recipient scope is no longer valid", deliveryId);
            return;
        }
        try {
            delivery.sent(emailSender.send(alert, recipient), now);
        } catch (RuntimeException failure) {
            delivery.failed(now);
            LOGGER.warn("Alert delivery {} failed on attempt {}", deliveryId, delivery.getAttemptCount());
        }
    }
}
