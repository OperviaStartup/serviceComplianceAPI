package com.api.servicecompliance.compliance.application;

import com.api.servicecompliance.authentication.domain.model.User;
import com.api.servicecompliance.compliance.domain.repository.CorrectiveActionRepository;
import com.api.servicecompliance.shared.domain.FieldValidationException;
import com.api.servicecompliance.shared.domain.Role;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/** Consulta de trabajo asignado independiente de la activación o lectura de los avisos. */
@Service
@Transactional(readOnly = true)
public class AssignedCorrectiveActionQueryService {
    private final CorrectiveActionRepository actions;
    private final Clock clock;

    public AssignedCorrectiveActionQueryService(CorrectiveActionRepository actions, Clock clock) {
        this.actions = actions;
        this.clock = clock;
    }

    public AssignedCorrectiveActionPage query(String cursor, int limit, User actor) {
        if (actor == null || !actor.isActive() || actor.getRole() != Role.OPERATOR
                || actor.getCompanyId() == null || actor.getSiteId() == null) {
            throw new AccessDeniedException("Active operator role and scope required");
        }
        if (limit < 1 || limit > 100) throw invalid("limit", "debe estar entre 1 y 100");
        Instant now = clock.instant();
        Position position = cursor == null || cursor.isBlank()
                ? new Position(now, Long.MAX_VALUE) : decode(cursor, actor, now);
        var rows = actions.findAssignedPage(actor.getCompanyId(), actor.getSiteId(), actor.getId(),
                position.asOf(), position.beforeId(), PageRequest.of(0, limit + 1));
        boolean hasMore = rows.size() > limit;
        var items = rows.subList(0, Math.min(limit, rows.size())).stream()
                .map(action -> CorrectiveActionService.response(action, position.asOf())).toList();
        String next = hasMore ? encode(new Position(position.asOf(), items.get(items.size() - 1).id()), actor) : null;
        return new AssignedCorrectiveActionPage(items, next, hasMore, position.asOf());
    }

    private static String encode(Position position, User actor) {
        String raw = "ca1|" + actor.getId() + "|" + actor.getCompanyId() + "|" + actor.getSiteId()
                + "|" + position.asOf() + "|" + position.beforeId();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static Position decode(String cursor, User actor, Instant now) {
        if (cursor.length() > 1024) throw invalid("cursor", "supera el tamaño permitido");
        try {
            String[] fields = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|", -1);
            if (fields.length != 6 || !fields[0].equals("ca1")
                    || !fields[1].equals(actor.getId().toString())
                    || !fields[2].equals(actor.getCompanyId().toString())
                    || !fields[3].equals(actor.getSiteId().toString())) {
                throw invalid("cursor", "no corresponde a la cuenta o alcance solicitados");
            }
            Position value = new Position(Instant.parse(fields[4]), Long.parseLong(fields[5]));
            if (value.beforeId() < 1 || value.asOf().isAfter(now)) {
                throw invalid("cursor", "contiene una posición inválida");
            }
            return value;
        } catch (IllegalArgumentException | java.time.DateTimeException error) {
            throw invalid("cursor", "no es válido");
        }
    }

    private static FieldValidationException invalid(String field, String message) {
        return new FieldValidationException("Parámetros de correctivas inválidos", Map.of(field, List.of(message)));
    }

    private record Position(Instant asOf, long beforeId) {}

    public record AssignedCorrectiveActionPage(
            List<CorrectiveActionService.CorrectiveActionResponse> items,
            String nextCursor, boolean hasMore, Instant asOf) {}
}
