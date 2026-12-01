package com.api.servicecompliance.reporting.domain.repository;

import com.api.servicecompliance.reporting.domain.model.AlertEventType;
import com.api.servicecompliance.reporting.domain.model.AlertRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;

public interface AlertRuleRepository extends JpaRepository<AlertRule, Long> {
    List<AlertRule> findByCompanyIdOrderById(Long companyId);
    List<AlertRule> findByActiveTrueOrderById();
    Optional<AlertRule> findByIdAndCompanyId(Long id, Long companyId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select rule from AlertRule rule where rule.id = :id and rule.companyId = :companyId")
    Optional<AlertRule> lockByIdAndCompanyId(@Param("id") Long id, @Param("companyId") Long companyId);
    boolean existsByCompanyIdAndSiteIdAndEventType(Long companyId, Long siteId, AlertEventType eventType);
    boolean existsByCompanyIdAndSiteIdIsNullAndEventType(Long companyId, AlertEventType eventType);
}
