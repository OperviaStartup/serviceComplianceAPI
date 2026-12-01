package com.api.servicecompliance.reporting.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "alerts")
public class Alert {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long companyId;
    @Column(nullable = false)
    private Long siteId;
    @Column(nullable = false)
    private Long recipientId;
    @Column(nullable = false)
    private Long occurrenceId;
    @Column(nullable = false)
    private Long ruleId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private AlertEventType eventType;
    @Column(nullable = false, length = 40)
    private String resourceType;
    @Column(nullable = false)
    private Long resourceId;
    @Column(nullable = false, length = 160)
    private String occurrenceKey;
    @Column(nullable = false, length = 255)
    private String title;
    @Column(nullable = false)
    private Instant occurredAt;
    @Column(nullable = false)
    private Instant createdAt;
    private Instant readAt;

    protected Alert() {
    }

    public Alert(Long companyId, Long siteId, Long recipientId, Long occurrenceId, Long ruleId,
                 AlertEventType eventType, String resourceType, Long resourceId,
                 String occurrenceKey, String title, Instant occurredAt, Instant createdAt) {
        this.companyId = companyId;
        this.siteId = siteId;
        this.recipientId = recipientId;
        this.occurrenceId = occurrenceId;
        this.ruleId = ruleId;
        this.eventType = eventType;
        this.resourceType = resourceType;
        this.resourceId = resourceId;
        this.occurrenceKey = occurrenceKey;
        this.title = title;
        this.occurredAt = occurredAt;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public Long getCompanyId() { return companyId; }
    public Long getSiteId() { return siteId; }
    public Long getRecipientId() { return recipientId; }
    public Long getOccurrenceId() { return occurrenceId; }
    public Long getRuleId() { return ruleId; }
    public AlertEventType getEventType() { return eventType; }
    public String getResourceType() { return resourceType; }
    public Long getResourceId() { return resourceId; }
    public String getOccurrenceKey() { return occurrenceKey; }
    public String getTitle() { return title; }
    public Instant getOccurredAt() { return occurredAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getReadAt() { return readAt; }
    public void setRead(boolean read, Instant now) { readAt = read ? now : null; }
}
