package com.api.servicecompliance.authentication.application;

import com.api.servicecompliance.authentication.domain.model.InvitationStatus;
import com.api.servicecompliance.authentication.domain.model.InvitationDeliveryStatus;
import com.api.servicecompliance.authentication.domain.model.User;
import com.api.servicecompliance.authentication.domain.repository.CompanySubscriptionRepository;
import com.api.servicecompliance.authentication.domain.repository.SiteScopeRepository;
import com.api.servicecompliance.authentication.domain.repository.UserInvitationRepository;
import com.api.servicecompliance.authentication.domain.repository.UserRepository;
import com.api.servicecompliance.shared.domain.Role;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class UserAdministrationService {
    private final UserRepository users;
    private final UserInvitationRepository invitations;
    private final CompanySubscriptionRepository subscriptions;
    private final SiteScopeRepository sites;
    private final RefreshService refreshService;

    public UserAdministrationService(UserRepository users, UserInvitationRepository invitations,
                                     CompanySubscriptionRepository subscriptions, SiteScopeRepository sites,
                                     RefreshService refreshService) {
        this.users = users;
        this.invitations = invitations;
        this.subscriptions = subscriptions;
        this.sites = sites;
        this.refreshService = refreshService;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdministrationOverview overview(User actor) {
        requireAdministrator(actor);
        Long companyId = actor.getCompanyId();
        List<UserSummary> accounts = users.findByCompanyIdOrderByFullNameAscIdAsc(companyId).stream()
                .map(user -> new UserSummary(user.getId(), user.getFullName(), user.getEmail(),
                        user.getRole(), user.getSiteId(), user.isActive()))
                .toList();
        List<PendingInvitation> pending = invitations
                .findByCompanyIdAndStatusAndExpiresAtAfterOrderByCreatedAtDescIdDesc(
                        companyId, InvitationStatus.PENDING, Instant.now())
                .stream()
                .map(invitation -> new PendingInvitation(invitation.getId(), invitation.getFullName(),
                        invitation.getEmail(), invitation.getRole(), invitation.getSiteId(),
                        invitation.getDeliveryStatus(), invitation.getExpiresAt()))
                .toList();
        List<SiteOption> options = sites.findByCompanyIdOrderByNameAscIdAsc(companyId).stream()
                .map(site -> new SiteOption(site.getId(), site.getName())).toList();
        long activeCount = accounts.stream().filter(UserSummary::active).count();
        var subscription = subscriptions.findById(companyId);
        SeatUsage capacity = subscription
                .map(value -> new SeatUsage(true, value.isActive(), value.getSeatLimit(), activeCount,
                        pending.size(), value.isActive()
                                ? Math.max(0, value.getSeatLimit() - activeCount - pending.size()) : 0))
                .orElseGet(() -> new SeatUsage(false, false, 0, activeCount, pending.size(), 0));
        return new AdministrationOverview(actor.getId(), capacity, options, accounts, pending);
    }

    @Transactional
    public void suspend(Long userId, User actor) {
        requireAdministrator(actor);
        User target = targetInCompany(userId, actor);
        if (target.getId().equals(actor.getId())) {
            throw new ConflictException("SELF_SUSPENSION_FORBIDDEN", "Un administrador no puede suspender su propia cuenta");
        }
        refreshService.suspend(target.getId());
    }

    @Transactional
    public UserResponse reactivate(Long userId, User actor) {
        requireAdministrator(actor);
        var subscription = subscriptions.lockByCompanyId(actor.getCompanyId())
                .orElseThrow(() -> new ConflictException("SUBSCRIPTION_NOT_FOUND", "La empresa no tiene una suscripción"));
        if (!subscription.isActive()) {
            throw new ConflictException("SUBSCRIPTION_INACTIVE", "La suscripción de la empresa no está activa");
        }
        User target = targetInCompanyForUpdate(userId, actor);
        if (target.isActive()) return UserResponse.from(target);
        long occupied = users.countByCompanyIdAndActiveTrue(actor.getCompanyId())
                + invitations.countByCompanyIdAndStatusAndExpiresAtAfter(
                actor.getCompanyId(), InvitationStatus.PENDING, Instant.now());
        if (occupied >= subscription.getSeatLimit()) {
            throw new ConflictException("SEAT_LIMIT_REACHED", "La suscripción no tiene asientos disponibles");
        }
        target.reactivate();
        return UserResponse.from(target);
    }

    @Transactional
    public UserResponse updateAccess(Long userId, UpdateAccessRequest request, User actor) {
        requireAdministrator(actor);
        if (!sites.existsByIdAndCompanyId(request.siteId(), actor.getCompanyId())) {
            throw new AccessDeniedException("Site outside administrator company");
        }
        User target = targetInCompanyForUpdate(userId, actor);
        if (target.getId().equals(actor.getId())) {
            throw new ConflictException("SELF_ACCESS_CHANGE_FORBIDDEN", "Un administrador no puede cambiar su propio acceso");
        }
        target.changeAccess(request.role(), request.siteId());
        refreshService.revokeSessions(target.getId());
        return UserResponse.from(target);
    }

    private User targetInCompany(Long userId, User actor) {
        User target = users.findById(userId)
                .orElseThrow(() -> new ConflictException("USER_NOT_FOUND", "El usuario no existe"));
        requireSameCompany(actor, target);
        return target;
    }

    private User targetInCompanyForUpdate(Long userId, User actor) {
        User target = users.lockById(userId)
                .orElseThrow(() -> new ConflictException("USER_NOT_FOUND", "El usuario no existe"));
        requireSameCompany(actor, target);
        return target;
    }

    private void requireAdministrator(User actor) {
        if (actor == null || !actor.isActive() || actor.getRole() != Role.ADMIN) {
            throw new AccessDeniedException("Active administrator required");
        }
    }

    private void requireSameCompany(User actor, User target) {
        if (!actor.getCompanyId().equals(target.getCompanyId())) {
            throw new AccessDeniedException("User outside administrator company");
        }
    }

    public record AdministrationOverview(Long administratorId, SeatUsage seats, List<SiteOption> sites,
                                         List<UserSummary> users, List<PendingInvitation> invitations) {}

    public record SeatUsage(boolean subscribed, boolean activeSubscription, int limit,
                            long activeUsers, int pendingInvitations, long available) {}

    public record SiteOption(Long id, String name) {}

    public record UserSummary(Long id, String fullName, String email, Role role, Long siteId, boolean active) {}

    public record PendingInvitation(String id, String fullName, String email, Role role, Long siteId,
                                    InvitationDeliveryStatus deliveryStatus, Instant expiresAt) {}

    public record UpdateAccessRequest(@NotNull Role role, @NotNull Long siteId) {
    }

    public record UserResponse(Long id, String fullName, String email, String documentNumber,
                               Role role, Long companyId, Long siteId, String status) {
        static UserResponse from(User user) {
            return new UserResponse(user.getId(), user.getFullName(), user.getEmail(),
                    user.getDocumentNumber(), user.getRole(), user.getCompanyId(), user.getSiteId(),
                    user.isActive() ? "ACTIVE" : "SUSPENDED");
        }
    }
}
