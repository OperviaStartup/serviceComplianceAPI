package com.api.servicecompliance.reporting.domain.repository;

import com.api.servicecompliance.reporting.domain.model.OperatorNotification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OperatorNotificationRepository extends JpaRepository<OperatorNotification, Long> {
    boolean existsByRecipientIdAndSourceTypeAndSourceKey(Long recipientId, String sourceType, String sourceKey);
    Optional<OperatorNotification> findByIdAndRecipientId(Long id, Long recipientId);
}
