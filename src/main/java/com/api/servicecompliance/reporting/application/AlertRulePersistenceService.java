package com.api.servicecompliance.reporting.application;

import com.api.servicecompliance.reporting.domain.model.AlertRule;
import com.api.servicecompliance.reporting.domain.repository.AlertRuleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AlertRulePersistenceService {
    private final AlertRuleRepository rules;

    public AlertRulePersistenceService(AlertRuleRepository rules) {
        this.rules = rules;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AlertRule create(AlertRule rule) {
        return rules.saveAndFlush(rule);
    }
}
