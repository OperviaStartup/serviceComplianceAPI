package com.api.servicecompliance.reporting.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "operator_notification_projection_state")
public class OperatorNotificationProjectionState {
    @Id
    private Short id;
    @Column(nullable = false)
    private Instant activatedAt;

    protected OperatorNotificationProjectionState() {
    }

    public OperatorNotificationProjectionState(Instant activatedAt) {
        this.id = 1;
        this.activatedAt = activatedAt;
    }

    public Instant getActivatedAt() { return activatedAt; }
}
