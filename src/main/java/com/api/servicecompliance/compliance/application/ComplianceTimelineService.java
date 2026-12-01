package com.api.servicecompliance.compliance.application;

import com.api.servicecompliance.authentication.domain.model.User;
import com.api.servicecompliance.compliance.domain.model.ComplianceTimelineEvent;
import com.api.servicecompliance.compliance.domain.model.ComplianceTimelineEventType;
import com.api.servicecompliance.compliance.domain.repository.ComplianceTimelineProjectionRepository;
import com.api.servicecompliance.shared.domain.FieldValidationException;
import com.api.servicecompliance.shared.domain.ResourceNotFoundException;
import com.api.servicecompliance.shared.domain.Role;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ComplianceTimelineService {
    private static final String CURSOR_VERSION = "ct1";
    private static final int MAX_LIMIT = 100;

    private final ComplianceTimelineProjectionRepository projection;
    private final Clock clock;

    public ComplianceTimelineService(ComplianceTimelineProjectionRepository projection, Clock clock) {
        this.projection = projection;
        this.clock = clock;
    }

    public TimelinePage get(Long caseId, String cursor, int limit, User actor) {
        requireSupervisor(actor);
        validate(caseId, limit);
        var complianceCase = projection.findCaseInScope(caseId, actor.getCompanyId(), actor.getSiteId())
                .orElseThrow(ComplianceTimelineService::notFound);
        String scopeHash = scopeHash(actor, caseId);
        Cursor decoded = cursor == null || cursor.isBlank() ? null : decode(cursor, scopeHash);
        Instant now = clock.instant();
        Instant asOf = decoded == null ? now : decoded.asOf();
        if (asOf.isAfter(now)) {
            throw validation("cursor", "contiene un instante futuro");
        }
        var position = decoded == null ? null
                : new ComplianceTimelineProjectionRepository.TimelinePosition(
                decoded.occurredAt(), decoded.eventType(), decoded.eventId());
        List<ComplianceTimelineEvent> fetched = projection.findEvents(
                caseId, complianceCase.obligationId(), asOf, position, limit + 1);
        boolean hasMore = fetched.size() > limit;
        List<ComplianceTimelineEvent> items = hasMore ? fetched.subList(0, limit) : fetched;
        String nextCursor = hasMore && !items.isEmpty()
                ? encode(asOf, items.get(items.size() - 1), scopeHash) : null;
        return new TimelinePage(caseSummary(complianceCase), obligationSummary(complianceCase),
                items, nextCursor, hasMore, asOf);
    }

    private static void requireSupervisor(User actor) {
        if (actor == null || !actor.isActive() || actor.getRole() != Role.SUPERVISOR) {
            throw new AccessDeniedException("Active supervisor required");
        }
    }

    private static void validate(Long caseId, int limit) {
        if (caseId == null || caseId < 1) throw validation("caseId", "debe ser positivo");
        if (limit < 1 || limit > MAX_LIMIT) {
            throw validation("limit", "debe estar entre 1 y " + MAX_LIMIT);
        }
    }

    private static String scopeHash(User actor, Long caseId) {
        String canonical = actor.getId() + "|" + actor.getCompanyId() + "|" + actor.getSiteId()
                + "|" + caseId;
        try {
            byte[] value = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static String encode(Instant asOf, ComplianceTimelineEvent event, String scopeHash) {
        String raw = CURSOR_VERSION + "|" + asOf.getEpochSecond() + "|" + asOf.getNano() + "|"
                + event.occurredAt().getEpochSecond() + "|" + event.occurredAt().getNano() + "|"
                + event.eventType().name() + "|" + event.eventId() + "|" + scopeHash;
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static Cursor decode(String value, String expectedScopeHash) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
            String[] parts = raw.split("\\|", -1);
            if (parts.length != 8 || !CURSOR_VERSION.equals(parts[0])
                    || !expectedScopeHash.equals(parts[7])) {
                throw validation("cursor", "no corresponde al caso o supervisor autenticado");
            }
            return new Cursor(
                    Instant.ofEpochSecond(Long.parseLong(parts[1]), Integer.parseInt(parts[2])),
                    Instant.ofEpochSecond(Long.parseLong(parts[3]), Integer.parseInt(parts[4])),
                    ComplianceTimelineEventType.valueOf(parts[5]), parts[6]);
        } catch (IllegalArgumentException exception) {
            throw validation("cursor", "no tiene un formato válido");
        }
    }

    private static CaseSummary caseSummary(
            ComplianceTimelineProjectionRepository.CaseSnapshot complianceCase) {
        return new CaseSummary(complianceCase.caseId(), complianceCase.decisionVersion(),
                complianceCase.caseCreatedBy(), complianceCase.caseCreatedAt());
    }

    private static ObligationSummary obligationSummary(
            ComplianceTimelineProjectionRepository.CaseSnapshot complianceCase) {
        return new ObligationSummary(complianceCase.obligationId(), complianceCase.obligationTitle(),
                complianceCase.obligationStartsAt(), complianceCase.obligationDueAt(),
                complianceCase.obligationStatus(), complianceCase.sourcePlanId(),
                complianceCase.sourcePlanVersion(), complianceCase.sourceDefinitionId(),
                complianceCase.sourceDefinitionVersion());
    }

    private static FieldValidationException validation(String field, String message) {
        return new FieldValidationException("La consulta del timeline no es válida",
                Map.of(field, List.of(message)));
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Caso de cumplimiento no encontrado");
    }

    private record Cursor(Instant asOf, Instant occurredAt,
                          ComplianceTimelineEventType eventType, String eventId) {}

    public record TimelinePage(
            CaseSummary complianceCase,
            ObligationSummary obligation,
            List<ComplianceTimelineEvent> items,
            String nextCursor,
            boolean hasMore,
            Instant asOf) {}

    public record CaseSummary(Long id, long decisionVersion, Long createdBy, Instant createdAt) {}

    public record ObligationSummary(
            Long id,
            String title,
            Instant startsAt,
            Instant dueAt,
            String status,
            Long sourcePlanId,
            Integer sourcePlanVersion,
            Long sourceDefinitionId,
            Long sourceDefinitionVersion) {}
}
