package com.api.servicecompliance.reporting.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Entity
@Table(name = "alert_deliveries")
public class AlertDelivery {
    private static final List<Duration> RETRY_DELAYS = List.of(
            Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30),
            Duration.ofMinutes(120), Duration.ofMinutes(720));

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true)
    private Long alertId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AlertDeliveryStatus status;
    @Column(nullable = false)
    private int attemptCount;
    private Instant nextAttemptAt;
    private String providerMessageId;
    private Instant lastFailureAt;
    private Instant sentAt;

    protected AlertDelivery() {
    }

    public AlertDelivery(Long alertId, Instant now) {
        this.alertId = alertId;
        this.status = AlertDeliveryStatus.PENDING;
        this.nextAttemptAt = now;
    }

    public void sent(String providerMessageId, Instant now) {
        this.attemptCount++;
        this.status = AlertDeliveryStatus.SENT;
        this.providerMessageId = providerMessageId;
        this.sentAt = now;
        this.nextAttemptAt = null;
    }

    public void failed(Instant now) {
        this.attemptCount++;
        this.lastFailureAt = now;
        if (attemptCount > RETRY_DELAYS.size()) {
            this.status = AlertDeliveryStatus.FAILED;
            this.nextAttemptAt = null;
            return;
        }
        this.status = AlertDeliveryStatus.PENDING;
        this.nextAttemptAt = now.plus(RETRY_DELAYS.get(attemptCount - 1));
    }

    public void failPermanently(Instant now) {
        this.attemptCount++;
        this.lastFailureAt = now;
        this.status = AlertDeliveryStatus.FAILED;
        this.nextAttemptAt = null;
    }

    public Long getId() { return id; }
    public Long getAlertId() { return alertId; }
    public AlertDeliveryStatus getStatus() { return status; }
    public int getAttemptCount() { return attemptCount; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public String getProviderMessageId() { return providerMessageId; }
    public Instant getLastFailureAt() { return lastFailureAt; }
    public Instant getSentAt() { return sentAt; }
}
