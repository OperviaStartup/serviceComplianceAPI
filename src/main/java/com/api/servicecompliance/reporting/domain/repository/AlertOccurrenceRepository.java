package com.api.servicecompliance.reporting.domain.repository;

import com.api.servicecompliance.reporting.application.AlertOccurrence;
import com.api.servicecompliance.reporting.domain.model.AlertRule;

import java.time.Instant;
import java.util.List;

public interface AlertOccurrenceRepository {
    List<AlertOccurrence> findQualifying(AlertRule rule, Instant now);
}
