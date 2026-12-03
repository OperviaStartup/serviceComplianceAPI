package com.api.servicecompliance.compliance.domain.repository;

import com.api.servicecompliance.compliance.domain.model.CorrectiveAction;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;

import java.util.Optional;
import java.util.List;
import java.time.Instant;

public interface CorrectiveActionRepository extends JpaRepository<CorrectiveAction, Long> {
    Optional<CorrectiveAction> findByIdAndCompanyIdAndSiteId(Long id, Long companyId, Long siteId);

    List<CorrectiveAction> findByComplianceCaseIdAndCompanyIdAndSiteIdOrderByIdDesc(
            Long caseId, Long companyId, Long siteId);

    @Query("select action from CorrectiveAction action where action.companyId = :companyId "
            + "and action.siteId = :siteId and action.assigneeId = :assigneeId "
            + "and action.createdAt <= :asOf and action.id < :beforeId order by action.id desc")
    List<CorrectiveAction> findAssignedPage(@Param("companyId") Long companyId,
                                           @Param("siteId") Long siteId,
                                           @Param("assigneeId") Long assigneeId,
                                           @Param("asOf") Instant asOf,
                                           @Param("beforeId") Long beforeId,
                                           Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select action from CorrectiveAction action where action.id = :id "
            + "and action.companyId = :companyId and action.siteId = :siteId")
    Optional<CorrectiveAction> lockInScope(@Param("id") Long id,
                                           @Param("companyId") Long companyId,
                                           @Param("siteId") Long siteId);
}
