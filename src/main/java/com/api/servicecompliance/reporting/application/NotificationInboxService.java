package com.api.servicecompliance.reporting.application;

import com.api.servicecompliance.authentication.domain.model.User;
import com.api.servicecompliance.reporting.domain.model.NotificationType;
import com.api.servicecompliance.reporting.domain.repository.AlertRepository;
import com.api.servicecompliance.reporting.domain.repository.NotificationInboxProjectionRepository;
import com.api.servicecompliance.reporting.domain.repository.OperatorNotificationRepository;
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
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class NotificationInboxService {
    private static final String CURSOR_VERSION = "n1";
    private static final Set<NotificationType> OPERATOR_TYPES = EnumSet.of(
            NotificationType.OBLIGATION_ASSIGNED, NotificationType.OBLIGATION_REASSIGNED,
            NotificationType.CORRECTIVE_ACTION_ASSIGNED, NotificationType.CORRECTIVE_ACTION_RETURNED,
            NotificationType.SYNC_REQUIRES_ATTENTION);
    private static final Set<NotificationType> SUPERVISOR_TYPES = EnumSet.of(
            NotificationType.UPCOMING, NotificationType.OVERDUE, NotificationType.SUBMITTED_FOR_REVIEW,
            NotificationType.EXCEPTION, NotificationType.CORRECTIVE_ASSIGNED,
            NotificationType.CORRECTIVE_SUBMITTED, NotificationType.CORRECTIVE_OVERDUE);

    private final NotificationInboxProjectionRepository projection;
    private final AlertRepository alerts;
    private final OperatorNotificationRepository operatorNotifications;
    private final Clock clock;

    public NotificationInboxService(NotificationInboxProjectionRepository projection,
                                    AlertRepository alerts,
                                    OperatorNotificationRepository operatorNotifications,
                                    Clock clock) {
        this.projection = projection;
        this.alerts = alerts;
        this.operatorNotifications = operatorNotifications;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public NotificationPage list(Set<NotificationType> requestedTypes, Boolean read,
                                 String cursor, int limit, User actor) {
        Set<NotificationType> allowed = allowedTypes(actor);
        Set<NotificationType> types = requestedTypes == null || requestedTypes.isEmpty()
                ? allowed : validatedTypes(requestedTypes, allowed);
        if (limit < 1 || limit > 100) throw validation("limit", "debe estar entre 1 y 100");

        String filterHash = filterHash(actor, types, read);
        Cursor decoded = cursor == null || cursor.isBlank() ? null : decode(cursor, filterHash);
        Instant now = clock.instant();
        Instant asOf = decoded == null ? now : decoded.asOf();
        if (asOf.isAfter(now)) throw validation("cursor", "contiene un instante futuro");

        var filter = new NotificationInboxProjectionRepository.ProjectionFilter(actor.getId(),
                actor.getCompanyId(), actor.getSiteId(), actor.getRole(), types, read, asOf);
        var position = decoded == null ? null
                : new NotificationInboxProjectionRepository.ProjectionPosition(
                        decoded.occurredAt(), decoded.id());
        var result = projection.query(filter, position, limit);
        List<NotificationItem> fetched = result.items().stream().map(NotificationInboxService::map).toList();
        boolean hasMore = fetched.size() > limit;
        List<NotificationItem> items = hasMore ? fetched.subList(0, limit) : fetched;
        String nextCursor = hasMore && !items.isEmpty()
                ? encode(items.get(items.size() - 1), asOf, filterHash) : null;
        return new NotificationPage(items, result.unreadCount(), nextCursor, hasMore, asOf);
    }

    @Transactional
    public NotificationReadState setRead(String notificationId, boolean read, User actor) {
        requireInboxRole(actor);
        ParsedId parsed = parseId(notificationId);
        Instant now = clock.instant();
        Instant readAt;
        if (actor.getRole() == Role.OPERATOR && "operator".equals(parsed.kind())) {
            var notification = operatorNotifications.findByIdAndRecipientId(parsed.id(), actor.getId())
                    .orElseThrow(NotificationInboxService::notFound);
            notification.setRead(read, now);
            readAt = notification.getReadAt();
        } else if (actor.getRole() == Role.SUPERVISOR && "alert".equals(parsed.kind())) {
            var alert = alerts.findByIdAndRecipientId(parsed.id(), actor.getId())
                    .orElseThrow(NotificationInboxService::notFound);
            alert.setRead(read, now);
            readAt = alert.getReadAt();
        } else {
            throw notFound();
        }
        return new NotificationReadState(notificationId, readAt != null, readAt);
    }

    private static NotificationItem map(NotificationInboxProjectionRepository.ProjectionItem item) {
        ResourceReference resource = item.resourceVisible() && item.resourceType() != null
                ? new ResourceReference(item.resourceType(), item.resourceId()) : null;
        SyncReference synchronization = item.clientOperationId() == null ? null
                : new SyncReference(item.clientOperationId(), item.operationType());
        return new NotificationItem(item.kind() + ":" + item.id(), item.type(), item.reasonCode(),
                item.title(), resource, synchronization, item.occurredAt(), item.createdAt(),
                item.readAt() != null, item.readAt());
    }

    private static Set<NotificationType> allowedTypes(User actor) {
        requireInboxRole(actor);
        return actor.getRole() == Role.OPERATOR ? EnumSet.copyOf(OPERATOR_TYPES) : EnumSet.copyOf(SUPERVISOR_TYPES);
    }

    private static Set<NotificationType> validatedTypes(Set<NotificationType> requested,
                                                        Set<NotificationType> allowed) {
        if (!allowed.containsAll(requested)) throw validation("type", "contiene un tipo no permitido para el rol");
        return EnumSet.copyOf(requested);
    }

    private static void requireInboxRole(User actor) {
        if (actor == null || !actor.isActive()
                || (actor.getRole() != Role.OPERATOR && actor.getRole() != Role.SUPERVISOR)) {
            throw new AccessDeniedException("Operator or supervisor role required");
        }
    }

    private static String filterHash(User actor, Set<NotificationType> types, Boolean read) {
        String canonical = actor.getId() + "|" + actor.getCompanyId() + "|" + actor.getSiteId()
                + "|" + actor.getRole() + "|" + read + "|"
                + types.stream().sorted(Comparator.comparing(Enum::name)).map(Enum::name).toList();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static String encode(NotificationItem item, Instant asOf, String filterHash) {
        long id = Long.parseLong(item.id().substring(item.id().indexOf(':') + 1));
        String raw = CURSOR_VERSION + "|" + asOf.getEpochSecond() + "|" + asOf.getNano() + "|"
                + item.occurredAt().getEpochSecond() + "|" + item.occurredAt().getNano() + "|"
                + id + "|" + filterHash;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static Cursor decode(String value, String expectedHash) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
            String[] parts = raw.split("\\|", -1);
            if (parts.length != 7 || !CURSOR_VERSION.equals(parts[0]) || !expectedHash.equals(parts[6]))
                throw validation("cursor", "no corresponde al destinatario o filtros solicitados");
            return new Cursor(Instant.ofEpochSecond(Long.parseLong(parts[1]), Integer.parseInt(parts[2])),
                    Instant.ofEpochSecond(Long.parseLong(parts[3]), Integer.parseInt(parts[4])),
                    Long.parseLong(parts[5]));
        } catch (IllegalArgumentException exception) {
            throw validation("cursor", "no tiene un formato válido");
        }
    }

    private static ParsedId parseId(String value) {
        try {
            String[] parts = value.split(":", -1);
            if (parts.length != 2 || (!"operator".equals(parts[0]) && !"alert".equals(parts[0])))
                throw new IllegalArgumentException();
            long id = Long.parseLong(parts[1]);
            if (id < 1) throw new IllegalArgumentException();
            return new ParsedId(parts[0], id);
        } catch (IllegalArgumentException exception) {
            throw notFound();
        }
    }

    private static FieldValidationException validation(String field, String message) {
        return new FieldValidationException("Filtros de notificaciones inválidos", Map.of(field, List.of(message)));
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Notificación no encontrada");
    }

    private record Cursor(Instant asOf, Instant occurredAt, long id) {}
    private record ParsedId(String kind, long id) {}

    public record ResourceReference(String type, Long id) {}
    public record SyncReference(UUID clientOperationId, String operationType) {}
    public record NotificationItem(String id, NotificationType type, String reasonCode, String title,
                                   ResourceReference resource, SyncReference synchronization,
                                   Instant occurredAt, Instant createdAt, boolean read, Instant readAt) {}
    public record NotificationPage(List<NotificationItem> items, long unreadCount,
                                   String nextCursor, boolean hasMore, Instant asOf) {}
    public record NotificationReadState(String id, boolean read, Instant readAt) {}
}
