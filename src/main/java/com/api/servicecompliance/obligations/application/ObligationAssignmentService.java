package com.api.servicecompliance.obligations.application;

import com.api.servicecompliance.authentication.domain.model.User;
import com.api.servicecompliance.authentication.domain.repository.UserRepository;
import com.api.servicecompliance.obligations.domain.model.*;
import com.api.servicecompliance.obligations.domain.repository.*;
import com.api.servicecompliance.shared.domain.ApiConflictException;
import com.api.servicecompliance.shared.domain.ResourceNotFoundException;
import com.api.servicecompliance.shared.domain.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Service
public class ObligationAssignmentService {
    private static final int PAGE_SIZE = 50;
    private final ObligationRepository obligations;
    private final ObligationAssignmentHistoryRepository history;
    private final UserRepository users;
    private final Clock clock;

    public ObligationAssignmentService(ObligationRepository obligations, ObligationAssignmentHistoryRepository history,
                                       UserRepository users, Clock clock) {
        this.obligations = obligations;
        this.history = history;
        this.users = users;
        this.clock = clock;
    }

    @Transactional
    public AssignmentResponse assign(Long obligationId, AssignmentRequest request, User actor) {
        requireSupervisorOrAdministrator(actor);
        Obligation obligation = obligations.lockInScope(obligationId, actor.getCompanyId(), actor.getSiteId())
                .orElseThrow(() -> new ResourceNotFoundException("Obligación no encontrada"));
        if (obligation.statusAt(clock.instant()) != ObligationStatus.ASSIGNED || obligations.hasExecution(obligationId)) {
            throw new ApiConflictException("OBLIGATION_NOT_ASSIGNABLE",
                    "Solo se puede asignar o reasignar una obligación sin iniciar");
        }
        User assignee = users.findById(request.operatorId())
                .orElseThrow(() -> new AccessDeniedException("Operator is not eligible"));
        if (!assignee.isActive() || assignee.getRole() != Role.OPERATOR
                || !actor.getCompanyId().equals(assignee.getCompanyId())
                || !actor.getSiteId().equals(assignee.getSiteId())) {
            throw new AccessDeniedException("Operator is not eligible");
        }
        Long previous = obligation.getAssignedOperatorId();
        if (request.operatorId().equals(previous)) {
            return AssignmentResponse.from(obligation);
        }
        if (request.expectedVersion() != null && request.expectedVersion() != obligation.getAssignmentVersion()) {
            throw new ApiConflictException("ASSIGNMENT_VERSION_CONFLICT", "La asignación ya cambió",
                    obligation.getAssignmentVersion());
        }
        obligation.assignTo(assignee.getId());
        obligations.saveAndFlush(obligation);
        history.save(new ObligationAssignmentHistory(obligation.getId(), previous, assignee.getId(),
                actor.getId(), clock.instant(), request.reason().trim()));
        return AssignmentResponse.from(obligation);
    }

    @Transactional(readOnly = true)
    public AssignmentOverview overview(Long afterId, User actor) {
        requireSupervisorOrAdministrator(actor);
        var candidates = users.findByCompanyIdAndSiteIdAndRoleAndActiveTrueOrderById(
                actor.getCompanyId(), actor.getSiteId(), Role.OPERATOR).stream()
                .map(user -> new OperatorOption(user.getId(), user.getFullName())).toList();
        var obligationsInScope = obligations.findAssignable(actor.getCompanyId(), actor.getSiteId(), clock.instant(),
                afterId == null ? 0L : afterId, PageRequest.of(0, PAGE_SIZE + 1));
        var page = obligationsInScope.stream().limit(PAGE_SIZE).map(AssignableObligation::from).toList();
        Long next = obligationsInScope.size() > PAGE_SIZE ? page.get(PAGE_SIZE - 1).id() : null;
        return new AssignmentOverview(candidates, page, next);
    }

    private static void requireSupervisorOrAdministrator(User actor) {
        if (actor == null || !actor.isActive() || (actor.getRole() != Role.ADMIN && actor.getRole() != Role.SUPERVISOR)) {
            throw new AccessDeniedException("Supervisor or administrator role required");
        }
    }

    public record AssignmentOverview(List<OperatorOption> operators, List<AssignableObligation> obligations,
                                     Long nextAfterId) {}
    public record OperatorOption(Long id, String name) {}
    public record AssignableObligation(Long id, String title, Long operatorId, Long sourcePlanId,
                                       Instant startsAt, Instant dueAt, long assignmentVersion) {
        static AssignableObligation from(Obligation obligation) {
            return new AssignableObligation(obligation.getId(), obligation.getTitle(),
                    obligation.getAssignedOperatorId(), obligation.getSourcePlanId(), obligation.getStartsAt(),
                    obligation.getDueAt(), obligation.getAssignmentVersion());
        }
    }

    public record AssignmentRequest(@NotNull Long operatorId, @NotBlank @Size(max = 2000) String reason,
                                    @PositiveOrZero Long expectedVersion) {
        public AssignmentRequest(Long operatorId, String reason) {
            this(operatorId, reason, null);
        }
    }
    public record AssignmentResponse(Long obligationId, Long operatorId, long assignmentVersion) {
        static AssignmentResponse from(Obligation obligation) {
            return new AssignmentResponse(obligation.getId(), obligation.getAssignedOperatorId(), obligation.getAssignmentVersion());
        }
    }
}
