package com.api.servicecompliance.reporting.domain.repository;

import com.api.servicecompliance.reporting.domain.model.AlertOccurrenceRecord;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AlertOccurrenceRecordRepository extends JpaRepository<AlertOccurrenceRecord, Long> {
    boolean existsByRuleIdAndResourceTypeAndResourceIdAndOccurrenceKey(
            Long ruleId, String resourceType, Long resourceId, String occurrenceKey);
}
