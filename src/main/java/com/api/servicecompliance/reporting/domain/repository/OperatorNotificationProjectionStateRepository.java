package com.api.servicecompliance.reporting.domain.repository;

import com.api.servicecompliance.reporting.domain.model.OperatorNotificationProjectionState;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OperatorNotificationProjectionStateRepository
        extends JpaRepository<OperatorNotificationProjectionState, Short> {
}
