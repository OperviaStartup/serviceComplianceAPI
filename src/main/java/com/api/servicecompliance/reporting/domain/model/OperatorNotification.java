package com.api.servicecompliance.reporting.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "operator_notifications", uniqueConstraints = @UniqueConstraint(
        name = "uq_operator_notification_source",
        columnNames = {"recipient_id", "source_type", "source_key"}))
public class OperatorNotification {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long companyId;
    @Column(nullable = false)
    private Long siteId;
    @Column(nullable = false)
    private Long recipientId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private NotificationType eventType;
    @Column(nullable = false, length = 80)
    private String reasonCode;
    @Column(length = 40)
    private String resourceType;
    private Long resourceId;
    private UUID clientOperationId;
    @Column(length = 40)
    private String operationType;
    @Column(nullable = false, length = 40)
    private String sourceType;
    @Column(nullable = false, length = 160)
    private String sourceKey;
    @Column(nullable = false)
    private Instant occurredAt;
    @Column(nullable = false)
    private Instant createdAt;
    private Instant readAt;

    protected OperatorNotification() {
    }

    public OperatorNotification(Long companyId, Long siteId, Long recipientId,
                                NotificationType eventType, String reasonCode,
                                String resourceType, Long resourceId,
                                UUID clientOperationId, String operationType,
                                String sourceType, String sourceKey,
                                Instant occurredAt, Instant createdAt) {
        this.companyId = companyId;
        this.siteId = siteId;
        this.recipientId = recipientId;
        this.eventType = eventType;
        this.reasonCode = reasonCode;
        this.resourceType = resourceType;
        this.resourceId = resourceId;
        this.clientOperationId = clientOperationId;
        this.operationType = operationType;
        this.sourceType = sourceType;
        this.sourceKey = sourceKey;
        this.occurredAt = occurredAt;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public Long getRecipientId() { return recipientId; }
    public Instant getReadAt() { return readAt; }
    public void setRead(boolean read, Instant now) { readAt = read ? now : null; }
}
