package com.api.servicecompliance.reporting.application;

import com.api.servicecompliance.reporting.domain.repository.AlertOccurrenceRepository;
import com.api.servicecompliance.reporting.domain.repository.AlertRuleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Clock;

@Service
public class AlertGenerationService {
    private static final Logger LOGGER = LoggerFactory.getLogger(AlertGenerationService.class);

    private final AlertRuleRepository rules;
    private final AlertOccurrenceRepository occurrences;
    private final AlertCreationService creation;
    private final Clock clock;

    public AlertGenerationService(AlertRuleRepository rules, AlertOccurrenceRepository occurrences,
                                  AlertCreationService creation, Clock clock) {
        this.rules = rules;
        this.occurrences = occurrences;
        this.creation = creation;
        this.clock = clock;
    }

    public GenerationResult evaluate() {
        var now = clock.instant();
        int created = 0;
        int duplicates = 0;
        for (var rule : rules.findByActiveTrueOrderById()) {
            for (var occurrence : occurrences.findQualifying(rule, now)) {
                try {
                    int result = creation.create(rule.getId(), occurrence, now);
                    if (result >= 0) {
                        created += result;
                    } else {
                        duplicates++;
                    }
                } catch (DataIntegrityViolationException race) {
                    duplicates++;
                    LOGGER.debug("Alert occurrence already created for rule {}", rule.getId());
                }
            }
        }
        return new GenerationResult(created, duplicates);
    }

    public record GenerationResult(int created, int duplicates) {
    }
}
