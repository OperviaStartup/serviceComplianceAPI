package com.api.servicecompliance.reporting.domain.repository;

import com.api.servicecompliance.reporting.domain.model.AlertDelivery;
import com.api.servicecompliance.reporting.domain.model.AlertDeliveryStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AlertDeliveryRepository extends JpaRepository<AlertDelivery, Long> {
    @Query("select delivery.id from AlertDelivery delivery where delivery.status = :status "
            + "and delivery.nextAttemptAt <= :now order by delivery.nextAttemptAt, delivery.id")
    List<Long> findDueIds(@Param("status") AlertDeliveryStatus status,
                          @Param("now") Instant now, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select delivery from AlertDelivery delivery where delivery.id = :id")
    Optional<AlertDelivery> lockById(@Param("id") Long id);
}
