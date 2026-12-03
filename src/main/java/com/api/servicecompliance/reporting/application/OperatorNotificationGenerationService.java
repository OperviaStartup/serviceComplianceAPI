package com.api.servicecompliance.reporting.application;

import com.api.servicecompliance.reporting.domain.repository.OperatorNotificationProjectionStateRepository;
import com.api.servicecompliance.reporting.domain.repository.OperatorNotificationSourceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;

@Service
public class OperatorNotificationGenerationService {
    private static final Logger LOGGER = LoggerFactory.getLogger(OperatorNotificationGenerationService.class);

    private final OperatorNotificationSourceRepository sources;
    private final OperatorNotificationCreationService creation;
    private final OperatorNotificationProjectionStateRepository projectionState;
    private final Clock clock;

    public OperatorNotificationGenerationService(OperatorNotificationSourceRepository sources,
                                                 OperatorNotificationCreationService creation,
                                                 OperatorNotificationProjectionStateRepository projectionState,
                                                 Clock clock) {
        this.sources = sources;
        this.creation = creation;
        this.projectionState = projectionState;
        this.clock = clock;
    }

    public GenerationResult evaluate() {
        Instant activatedAt = projectionState.findById((short) 1)
                .orElseThrow(() -> new IllegalStateException("Operator notification projection is not initialized"))
                .getActivatedAt();
        int created = 0;
        int duplicates = 0;
        Instant now = clock.instant();
        for (var source : sources.findSince(activatedAt)) {
            try {
                if (creation.create(source, now)) created++;
                else duplicates++;
            } catch (DataIntegrityViolationException race) {
                duplicates++;
                LOGGER.debug("Operator notification already projected for {} {}",
                        source.sourceType(), source.sourceKey());
            }
        }
        return new GenerationResult(created, duplicates);
    }

    public record GenerationResult(int created, int duplicates) {
    }
}
