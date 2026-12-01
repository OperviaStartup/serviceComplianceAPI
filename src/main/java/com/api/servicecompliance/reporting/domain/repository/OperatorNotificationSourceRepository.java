package com.api.servicecompliance.reporting.domain.repository;

import com.api.servicecompliance.reporting.domain.model.OperatorNotificationSource;

import java.time.Instant;
import java.util.List;

public interface OperatorNotificationSourceRepository {
    List<OperatorNotificationSource> findSince(Instant activatedAt);
}
