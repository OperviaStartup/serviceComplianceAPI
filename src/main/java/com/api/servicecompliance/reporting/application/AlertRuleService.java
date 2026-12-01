package com.api.servicecompliance.reporting.application;

import com.api.servicecompliance.authentication.domain.model.User;
import com.api.servicecompliance.authentication.domain.repository.SiteScopeRepository;
import com.api.servicecompliance.reporting.domain.model.AlertEventType;
import com.api.servicecompliance.reporting.domain.model.AlertRule;
import com.api.servicecompliance.reporting.domain.repository.AlertRuleRepository;
import com.api.servicecompliance.shared.domain.ApiConflictException;
import com.api.servicecompliance.shared.domain.FieldValidationException;
import com.api.servicecompliance.shared.domain.ResourceNotFoundException;
import com.api.servicecompliance.shared.domain.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataIntegrityViolationException;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.Clock;
import java.util.List;
import java.util.Map;

@Service
public class AlertRuleService {
    private final AlertRuleRepository rules;
    private final SiteScopeRepository sites;
    private final AlertRulePersistenceService persistence;
    private final Clock clock;

    public AlertRuleService(AlertRuleRepository rules, SiteScopeRepository sites,
                            AlertRulePersistenceService persistence, Clock clock) {
        this.rules = rules;
        this.sites = sites;
        this.persistence = persistence;
        this.clock = clock;
    }

    public AlertRuleResponse create(CreateAlertRuleRequest request, User actor) {
        requireAdmin(actor);
        validateScope(actor, request.siteId());
        Integer leadMinutes = validatedLead(request.eventType(), request.leadMinutes());
        if (duplicate(actor.getCompanyId(), request.siteId(), request.eventType())) {
            throw new ApiConflictException("ALERT_RULE_ALREADY_EXISTS",
                    "Ya existe una regla para el evento y alcance indicados");
        }
        var now = clock.instant();
        AlertRule rule = new AlertRule(actor.getCompanyId(), request.siteId(), request.eventType(),
                leadMinutes, request.emailEnabled(), actor.getId(), now);
        try {
            return response(persistence.create(rule));
        } catch (DataIntegrityViolationException race) {
            throw new ApiConflictException("ALERT_RULE_ALREADY_EXISTS",
                    "Ya existe una regla para el evento y alcance indicados");
        }
    }

    @Transactional(readOnly = true)
    public List<AlertRuleResponse> list(User actor) {
        requireAdmin(actor);
        return rules.findByCompanyIdOrderById(actor.getCompanyId()).stream()
                .map(AlertRuleService::response)
                .toList();
    }

    @Transactional
    public AlertRuleResponse update(Long id, UpdateAlertRuleRequest request, User actor) {
        requireAdmin(actor);
        AlertRule rule = rules.lockByIdAndCompanyId(id, actor.getCompanyId())
                .orElseThrow(() -> new ResourceNotFoundException("Regla de alerta no encontrada"));
        if (rule.getVersion() != request.expectedVersion()) {
            throw new ApiConflictException("ALERT_RULE_VERSION_CONFLICT",
                    "La regla fue modificada por otra operación", rule.getVersion());
        }
        Integer leadMinutes = rule.getEventType() == AlertEventType.UPCOMING && request.leadMinutes() == null
                ? rule.getLeadMinutes() : validatedLead(rule.getEventType(), request.leadMinutes());
        rule.update(leadMinutes, request.emailEnabled(), request.active(), actor.getId(), clock.instant());
        rules.flush();
        return response(rule);
    }

    private void validateScope(User actor, Long siteId) {
        if (siteId != null && !sites.existsByIdAndCompanyId(siteId, actor.getCompanyId())) {
            throw new ResourceNotFoundException("Sede no encontrada");
        }
    }

    private boolean duplicate(Long companyId, Long siteId, AlertEventType eventType) {
        return siteId == null
                ? rules.existsByCompanyIdAndSiteIdIsNullAndEventType(companyId, eventType)
                : rules.existsByCompanyIdAndSiteIdAndEventType(companyId, siteId, eventType);
    }

    private static Integer validatedLead(AlertEventType eventType, Integer leadMinutes) {
        if (eventType == AlertEventType.UPCOMING) {
            int value = leadMinutes == null ? 1_440 : leadMinutes;
            if (value < 1 || value > 10_080) {
                throw new FieldValidationException("La anticipación debe estar entre 1 y 10080 minutos",
                        Map.of("leadMinutes", List.of("debe estar entre 1 y 10080")));
            }
            return value;
        }
        if (leadMinutes != null) {
            throw new FieldValidationException("La anticipación solo aplica a alertas próximas a vencer",
                    Map.of("leadMinutes", List.of("solo aplica a UPCOMING")));
        }
        return null;
    }

    private static void requireAdmin(User actor) {
        if (!actor.isActive() || actor.getRole() != Role.ADMIN) {
            throw new org.springframework.security.access.AccessDeniedException("Admin required");
        }
    }

    private static AlertRuleResponse response(AlertRule rule) {
        return new AlertRuleResponse(rule.getId(), rule.getCompanyId(), rule.getSiteId(),
                rule.getEventType(), rule.getLeadMinutes(), rule.isEmailEnabled(), rule.isActive(),
                rule.getActiveFrom(), rule.getCreatedBy(), rule.getCreatedAt(), rule.getUpdatedBy(), rule.getUpdatedAt(),
                rule.getVersion());
    }

    public record CreateAlertRuleRequest(@NotNull AlertEventType eventType, Long siteId,
                                         Integer leadMinutes, boolean emailEnabled) {
        public CreateAlertRuleRequest {
            if (eventType == null) {
                throw new FieldValidationException("El tipo de evento es obligatorio",
                        Map.of("eventType", List.of("es obligatorio")));
            }
        }
    }

    public record UpdateAlertRuleRequest(Integer leadMinutes, boolean emailEnabled,
                                         boolean active, @PositiveOrZero long expectedVersion) {
    }

    public record AlertRuleResponse(Long id, Long companyId, Long siteId, AlertEventType eventType,
                                    Integer leadMinutes, boolean emailEnabled, boolean active,
                                    java.time.Instant activeFrom, Long createdBy, java.time.Instant createdAt, Long updatedBy,
                                    java.time.Instant updatedAt, long version) {
    }
}
