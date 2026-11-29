package com.api.servicecompliance.reporting.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;

@Entity
@Table(name = "alert_rules")
public class AlertRule {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long companyId;
    private Long siteId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private AlertEventType eventType;
    private Integer leadMinutes;
    @Column(nullable = false)
    private boolean emailEnabled;
    @Column(nullable = false)
    private boolean active;
    @Column(nullable = false)
    private Instant activeFrom;
    @Column(nullable = false)
    private Long createdBy;
    @Column(nullable = false)
    private Instant createdAt;
    @Column(nullable = false)
    private Long updatedBy;
    @Column(nullable = false)
    private Instant updatedAt;
    @Version
    @Column(nullable = false)
    private long version;

    protected AlertRule() {
    }

    public AlertRule(Long companyId, Long siteId, AlertEventType eventType, Integer leadMinutes,
                     boolean emailEnabled, Long actorId, Instant now) {
        this.companyId = companyId;
        this.siteId = siteId;
        this.eventType = eventType;
        this.leadMinutes = leadMinutes;
        this.emailEnabled = emailEnabled;
        this.active = true;
        this.activeFrom = now;
        this.createdBy = actorId;
        this.createdAt = now;
        this.updatedBy = actorId;
        this.updatedAt = now;
    }

    public void update(Integer leadMinutes, boolean emailEnabled, boolean active,
                       Long actorId, Instant now) {
        this.leadMinutes = leadMinutes;
        this.emailEnabled = emailEnabled;
        if (active && !this.active) {
            this.activeFrom = now;
        }
        this.active = active;
        this.updatedBy = actorId;
        this.updatedAt = now;
    }

    public Long getId() { return id; }
    public Long getCompanyId() { return companyId; }
    public Long getSiteId() { return siteId; }
    public AlertEventType getEventType() { return eventType; }
    public Integer getLeadMinutes() { return leadMinutes; }
    public boolean isEmailEnabled() { return emailEnabled; }
    public boolean isActive() { return active; }
    public Instant getActiveFrom() { return activeFrom; }
    public Long getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Long getUpdatedBy() { return updatedBy; }
    public Instant getUpdatedAt() { return updatedAt; }
    public long getVersion() { return version; }
}
