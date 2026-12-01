package com.api.servicecompliance.reporting.application;

import com.api.servicecompliance.reporting.domain.model.Alert;
import com.api.servicecompliance.reporting.domain.model.AlertDelivery;
import com.api.servicecompliance.reporting.domain.repository.AlertDeliveryRepository;
import com.api.servicecompliance.reporting.domain.model.AlertOccurrenceRecord;
import com.api.servicecompliance.reporting.domain.repository.AlertOccurrenceRecordRepository;
import com.api.servicecompliance.reporting.domain.repository.AlertRepository;
import com.api.servicecompliance.reporting.domain.repository.AlertRuleRepository;
import com.api.servicecompliance.authentication.domain.repository.UserRepository;
import com.api.servicecompliance.shared.domain.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class AlertCreationService {
    private final AlertRuleRepository rules;
    private final AlertOccurrenceRecordRepository occurrenceRecords;
    private final AlertRepository alerts;
    private final AlertDeliveryRepository deliveries;
    private final UserRepository users;

    public AlertCreationService(AlertRuleRepository rules,
                                AlertOccurrenceRecordRepository occurrenceRecords,
                                AlertRepository alerts, AlertDeliveryRepository deliveries,
                                UserRepository users) {
        this.rules = rules;
        this.occurrenceRecords = occurrenceRecords;
        this.alerts = alerts;
        this.deliveries = deliveries;
        this.users = users;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int create(Long ruleId, AlertOccurrence occurrence, Instant now) {
        var rule = rules.findById(ruleId).orElse(null);
        if (rule == null || !rule.isActive() || !rule.getCompanyId().equals(occurrence.companyId())
                || (rule.getSiteId() != null && !rule.getSiteId().equals(occurrence.siteId()))) {
            return -1;
        }
        if (occurrenceRecords.existsByRuleIdAndResourceTypeAndResourceIdAndOccurrenceKey(
                ruleId, occurrence.resourceType(), occurrence.resourceId(), occurrence.occurrenceKey())) {
            return -1;
        }
        AlertOccurrenceRecord record = occurrenceRecords.saveAndFlush(new AlertOccurrenceRecord(
                ruleId, occurrence.companyId(), occurrence.siteId(), occurrence.resourceType(),
                occurrence.resourceId(), occurrence.occurrenceKey(), occurrence.title(),
                occurrence.occurredAt(), now));
        var recipients = users.findByCompanyIdAndSiteIdAndRoleAndActiveTrueOrderById(
                occurrence.companyId(), occurrence.siteId(), Role.SUPERVISOR);
        for (var recipient : recipients) {
            Alert alert = alerts.saveAndFlush(new Alert(occurrence.companyId(), occurrence.siteId(),
                    recipient.getId(), record.getId(), ruleId, rule.getEventType(), occurrence.resourceType(),
                    occurrence.resourceId(), occurrence.occurrenceKey(), occurrence.title(),
                    occurrence.occurredAt(), now));
            if (rule.isEmailEnabled()) {
                deliveries.save(new AlertDelivery(alert.getId(), now));
            }
        }
        return recipients.size();
    }
}
