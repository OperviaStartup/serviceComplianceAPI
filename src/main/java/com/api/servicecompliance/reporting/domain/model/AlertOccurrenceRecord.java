package com.api.servicecompliance.reporting.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "alert_occurrences")
public class AlertOccurrenceRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long ruleId;
    @Column(nullable = false)
    private Long companyId;
    @Column(nullable = false)
    private Long siteId;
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
    private Instant discoveredAt;

    protected AlertOccurrenceRecord() {
    }

    public AlertOccurrenceRecord(Long ruleId, Long companyId, Long siteId, String resourceType,
                                 Long resourceId, String occurrenceKey, String title,
                                 Instant occurredAt, Instant discoveredAt) {
        this.ruleId = ruleId;
        this.companyId = companyId;
        this.siteId = siteId;
        this.resourceType = resourceType;
        this.resourceId = resourceId;
        this.occurrenceKey = occurrenceKey;
        this.title = title;
        this.occurredAt = occurredAt;
        this.discoveredAt = discoveredAt;
    }

    public Long getId() { return id; }
    public Long getRuleId() { return ruleId; }
}
