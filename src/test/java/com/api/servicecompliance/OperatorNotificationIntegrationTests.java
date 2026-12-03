package com.api.servicecompliance;

import com.api.servicecompliance.authentication.domain.model.SiteScope;
import com.api.servicecompliance.authentication.domain.model.User;
import com.api.servicecompliance.authentication.domain.repository.SiteScopeRepository;
import com.api.servicecompliance.authentication.domain.repository.UserRepository;
import com.api.servicecompliance.authentication.infrastructure.security.JwtService;
import com.api.servicecompliance.compliance.domain.model.ComplianceCase;
import com.api.servicecompliance.compliance.domain.model.ComplianceOutcome;
import com.api.servicecompliance.compliance.domain.model.ComplianceResult;
import com.api.servicecompliance.compliance.domain.model.CorrectiveAction;
import com.api.servicecompliance.compliance.domain.repository.ComplianceCaseRepository;
import com.api.servicecompliance.compliance.domain.repository.ComplianceResultRepository;
import com.api.servicecompliance.compliance.domain.repository.CorrectiveActionRepository;
import com.api.servicecompliance.executions.domain.model.Execution;
import com.api.servicecompliance.executions.domain.model.OfflineSyncOperation;
import com.api.servicecompliance.executions.domain.model.SyncOperationType;
import com.api.servicecompliance.executions.domain.model.SyncOutcome;
import com.api.servicecompliance.executions.domain.repository.ExecutionRepository;
import com.api.servicecompliance.executions.domain.repository.OfflineSyncOperationRepository;
import com.api.servicecompliance.obligations.domain.model.Obligation;
import com.api.servicecompliance.obligations.domain.model.ObligationAssignmentHistory;
import com.api.servicecompliance.obligations.domain.repository.ObligationAssignmentHistoryRepository;
import com.api.servicecompliance.obligations.domain.repository.ObligationRepository;
import com.api.servicecompliance.reporting.application.OperatorNotificationGenerationService;
import com.api.servicecompliance.reporting.domain.model.OperatorNotificationProjectionState;
import com.api.servicecompliance.reporting.domain.repository.OperatorNotificationProjectionStateRepository;
import com.api.servicecompliance.reporting.domain.repository.OperatorNotificationRepository;
import com.api.servicecompliance.shared.domain.Role;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(OperatorNotificationIntegrationTests.NotificationTestConfiguration.class)
class OperatorNotificationIntegrationTests {
    private static final Instant NOW = Instant.parse("2031-01-10T15:00:00Z");

    @Autowired MockMvc mvc;
    @Autowired JwtService jwt;
    @Autowired PasswordEncoder passwords;
    @Autowired UserRepository users;
    @Autowired SiteScopeRepository sites;
    @Autowired ObligationRepository obligations;
    @Autowired ObligationAssignmentHistoryRepository assignments;
    @Autowired ExecutionRepository executions;
    @Autowired ComplianceCaseRepository complianceCases;
    @Autowired ComplianceResultRepository complianceResults;
    @Autowired CorrectiveActionRepository correctiveActions;
    @Autowired OfflineSyncOperationRepository syncOperations;
    @Autowired OperatorNotificationRepository notifications;
    @Autowired OperatorNotificationProjectionStateRepository projectionState;
    @Autowired OperatorNotificationGenerationService generation;
    @Autowired MutableClock clock;

    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private User admin;
    private User supervisor;
    private User formerOperator;
    private User currentOperator;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        if (!sites.existsById(1L)) sites.saveAndFlush(new SiteScope(1L, 1L, "Main site"));
        admin = user("Admin", Role.ADMIN);
        supervisor = user("Supervisor", Role.SUPERVISOR);
        formerOperator = user("Former operator", Role.OPERATOR);
        currentOperator = user("Current operator", Role.OPERATOR);
        projectionState.saveAndFlush(new OperatorNotificationProjectionState(NOW.minusSeconds(3_600)));
    }

    @AfterEach
    void cleanUp() {
        notifications.deleteAll();
        projectionState.deleteAll();
        correctiveActions.deleteAll();
        complianceResults.deleteAll();
        complianceCases.deleteAll();
        syncOperations.deleteAll();
        executions.deleteAll();
        assignments.deleteAll();
        obligations.deleteAll();
        users.deleteAll();
    }

    @Test
    void projectsTypedOperatorEventsOnceAndKeepsFormerAssignmentPrivate() throws Exception {
        createSources();

        assertThat(generation.evaluate().created()).isEqualTo(5);
        assertThat(generation.evaluate().created()).isZero();
        assertThat(notifications.count()).isEqualTo(5);

        mvc.perform(get("/api/v1/notifications")
                        .header("Authorization", bearer(formerOperator)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].type").value("OBLIGATION_ASSIGNED"))
                .andExpect(jsonPath("$.items[0].reasonCode").value("ASSIGNED_TO_OPERATOR"))
                .andExpect(jsonPath("$.items[0].resource").doesNotExist())
                .andExpect(jsonPath("$.unreadCount").value(1));

        mvc.perform(get("/api/v1/notifications")
                        .header("Authorization", bearer(currentOperator))
                        .param("type", "SYNC_REQUIRES_ATTENTION"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].reasonCode").value("VERSION_CONFLICT"))
                .andExpect(jsonPath("$.items[0].resource").doesNotExist())
                .andExpect(jsonPath("$.items[0].synchronization.operationType").value("UPDATE_STEP"))
                .andExpect(jsonPath("$.items[0].synchronization.clientOperationId").isNotEmpty());

        mvc.perform(get("/api/v1/notifications")
                        .header("Authorization", bearer(currentOperator))
                        .param("type", "UPCOMING"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(get("/api/v1/notifications").header("Authorization", bearer(admin)))
                .andExpect(status().isForbidden());
    }

    @Test
    void cursorUnreadCountAndReadStateUseTheSameRecipientScope() throws Exception {
        createSources();
        generation.evaluate();

        JsonNode firstPage = response(get("/api/v1/notifications")
                .header("Authorization", bearer(currentOperator)).param("limit", "2"));
        assertThat(firstPage.path("items")).hasSize(2);
        assertThat(firstPage.path("unreadCount").asLong()).isEqualTo(4);
        assertThat(firstPage.path("hasMore").asBoolean()).isTrue();

        JsonNode secondPage = response(get("/api/v1/notifications")
                .header("Authorization", bearer(currentOperator)).param("limit", "2")
                .param("cursor", firstPage.path("nextCursor").asText()));
        assertThat(secondPage.path("items")).hasSize(2);
        assertThat(secondPage.path("unreadCount").asLong()).isEqualTo(4);
        String notificationId = firstPage.path("items").get(0).path("id").asText();

        mvc.perform(patch("/api/v1/notifications/{id}", notificationId)
                        .header("Authorization", bearer(currentOperator))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"read\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true))
                .andExpect(jsonPath("$.readAt").isNotEmpty());

        mvc.perform(get("/api/v1/notifications")
                        .header("Authorization", bearer(currentOperator)).param("read", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.unreadCount").value(3));
        mvc.perform(patch("/api/v1/notifications/{id}", notificationId)
                        .header("Authorization", bearer(formerOperator))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"read\":true}"))
                .andExpect(status().isNotFound());
    }

    private void createSources() {
        Obligation obligation = obligations.saveAndFlush(new Obligation("Private work", "Protected details",
                "Main site", formerOperator.getId(), NOW.plusSeconds(7_200), 1L, 1L));
        assignments.saveAndFlush(new ObligationAssignmentHistory(obligation.getId(), null,
                formerOperator.getId(), supervisor.getId(), NOW.minusSeconds(500), "Initial assignment"));
        obligation.assignTo(currentOperator.getId());
        obligations.saveAndFlush(obligation);
        assignments.saveAndFlush(new ObligationAssignmentHistory(obligation.getId(), formerOperator.getId(),
                currentOperator.getId(), supervisor.getId(), NOW.minusSeconds(400), "Coverage change"));

        Execution execution = executions.saveAndFlush(Execution.start(obligation.getId(),
                currentOperator.getId(), NOW.minusSeconds(350)));
        ComplianceCase complianceCase = new ComplianceCase(obligation.getId(), 1L, 1L,
                supervisor.getId(), NOW.minusSeconds(340));
        complianceCase.appendDecision(NOW.minusSeconds(330));
        complianceCase = complianceCases.saveAndFlush(complianceCase);
        ComplianceResult result = complianceResults.saveAndFlush(new ComplianceResult(
                complianceCase.getId(), execution.getId(), 1, null, ComplianceOutcome.NON_COMPLIANT,
                "execution-v0", 0, null, null, null, null,
                "Corrective work required", null, null, supervisor.getId(), NOW.minusSeconds(330),
                List.of(), List.of()));
        CorrectiveAction action = new CorrectiveAction(complianceCase.getId(), result.getId(), 1L, 1L,
                currentOperator.getId(), "Private corrective details", LocalDate.of(2031, 1, 12),
                supervisor.getId(), NOW.minusSeconds(300));
        action.submitAttention(currentOperator.getId(), "Completed privately", NOW.minusSeconds(250));
        action.returnForCorrection(supervisor.getId(), "Private return reason", NOW.minusSeconds(200));
        assertThat(action.getEvents())
                .extracting(event -> event.getActionVersion())
                .containsExactly(0L, 1L, 2L);
        correctiveActions.saveAndFlush(action);

        syncOperations.saveAndFlush(new OfflineSyncOperation(1L, currentOperator.getId(), UUID.randomUUID(),
                SyncOperationType.UPDATE_STEP, "a".repeat(64), SyncOutcome.REQUIRES_ATTENTION,
                "VERSION_CONFLICT", null, null, 3L, NOW.minusSeconds(100), NOW.plusSeconds(604_800)));
    }

    private JsonNode response(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        return json.readTree(mvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private User user(String name, Role role) {
        return users.saveAndFlush(new User(name, UUID.randomUUID() + "@example.test",
                passwords.encode("Password123!"), role, 1L, 1L));
    }

    private String bearer(User user) {
        return "Bearer " + jwt.createToken(user);
    }

    @TestConfiguration
    static class NotificationTestConfiguration {
        @Bean
        @Primary
        MutableClock notificationClock() {
            return new MutableClock();
        }
    }

    static class MutableClock extends Clock {
        private final AtomicReference<Instant> now = new AtomicReference<>(NOW);
        void set(Instant value) { now.set(value); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    }
}
