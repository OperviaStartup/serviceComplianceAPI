package com.api.servicecompliance;

import com.api.servicecompliance.authentication.domain.model.SiteScope;
import com.api.servicecompliance.authentication.domain.model.User;
import com.api.servicecompliance.authentication.domain.repository.SiteScopeRepository;
import com.api.servicecompliance.authentication.domain.repository.UserRepository;
import com.api.servicecompliance.authentication.infrastructure.security.JwtService;
import com.api.servicecompliance.compliance.domain.model.CorrectiveAction;
import com.api.servicecompliance.compliance.domain.model.ComplianceCase;
import com.api.servicecompliance.compliance.domain.model.ComplianceOutcome;
import com.api.servicecompliance.compliance.domain.model.ComplianceResult;
import com.api.servicecompliance.compliance.domain.repository.CorrectiveActionRepository;
import com.api.servicecompliance.compliance.domain.repository.ComplianceCaseRepository;
import com.api.servicecompliance.compliance.domain.repository.ComplianceResultRepository;
import com.api.servicecompliance.executions.domain.model.ExceptionReason;
import com.api.servicecompliance.executions.domain.model.Execution;
import com.api.servicecompliance.executions.domain.model.OperationalException;
import com.api.servicecompliance.executions.domain.repository.ExecutionRepository;
import com.api.servicecompliance.executions.domain.repository.OperationalExceptionRepository;
import com.api.servicecompliance.obligations.domain.model.Obligation;
import com.api.servicecompliance.obligations.domain.repository.ObligationRepository;
import com.api.servicecompliance.reporting.application.AlertDeliveryService;
import com.api.servicecompliance.reporting.application.AlertEmailSender;
import com.api.servicecompliance.reporting.application.AlertGenerationService;
import com.api.servicecompliance.reporting.application.AlertRuleService;
import com.api.servicecompliance.reporting.domain.model.Alert;
import com.api.servicecompliance.reporting.domain.model.AlertDeliveryStatus;
import com.api.servicecompliance.reporting.domain.model.AlertEventType;
import com.api.servicecompliance.reporting.domain.repository.AlertDeliveryRepository;
import com.api.servicecompliance.reporting.domain.repository.AlertRepository;
import com.api.servicecompliance.reporting.domain.repository.AlertRuleRepository;
import com.api.servicecompliance.reporting.domain.repository.AlertOccurrenceRecordRepository;
import com.api.servicecompliance.shared.domain.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.TestConfiguration;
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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(SupervisorAlertIntegrationTests.AlertTestConfiguration.class)
class SupervisorAlertIntegrationTests {
    private static final Instant NOW = Instant.parse("2030-02-10T15:00:00Z");

    @Autowired AlertRuleService ruleService;
    @Autowired AlertGenerationService generation;
    @Autowired AlertDeliveryService deliveryService;
    @Autowired AlertRuleRepository rules;
    @Autowired AlertRepository alerts;
    @Autowired AlertOccurrenceRecordRepository occurrenceRecords;
    @Autowired AlertDeliveryRepository deliveries;
    @Autowired ObligationRepository obligations;
    @Autowired ExecutionRepository executions;
    @Autowired OperationalExceptionRepository exceptions;
    @Autowired CorrectiveActionRepository correctiveActions;
    @Autowired ComplianceCaseRepository complianceCases;
    @Autowired ComplianceResultRepository complianceResults;
    @Autowired UserRepository users;
    @Autowired SiteScopeRepository sites;
    @Autowired PasswordEncoder passwords;
    @Autowired JwtService jwt;
    @Autowired MockMvc mvc;
    @Autowired MutableClock clock;
    @Autowired CapturingAlertEmailSender emailSender;

    private User admin;
    private User supervisor;
    private User otherSiteSupervisor;
    private User operator;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        emailSender.reset();
        if (!sites.existsById(1L)) sites.saveAndFlush(new SiteScope(1L, 1L, "Main site"));
        if (!sites.existsById(2L)) sites.saveAndFlush(new SiteScope(2L, 1L, "Other site"));
        admin = user("Admin", Role.ADMIN, 1L);
        supervisor = user("Supervisor", Role.SUPERVISOR, 1L);
        otherSiteSupervisor = user("Other supervisor", Role.SUPERVISOR, 2L);
        operator = user("Operator", Role.OPERATOR, 1L);
    }

    @AfterEach
    void cleanUp() {
        deliveries.deleteAll();
        alerts.deleteAll();
        occurrenceRecords.deleteAll();
        rules.deleteAll();
        correctiveActions.deleteAll();
        complianceResults.deleteAll();
        complianceCases.deleteAll();
        exceptions.deleteAll();
        executions.deleteAll();
        obligations.deleteAll();
        users.deleteAll();
        sites.findById(2L).ifPresent(sites::delete);
    }

    @Test
    void administratorConfiguresCompanyRulesAndOtherRolesAreForbidden() throws Exception {
        String body = """
                {"eventType":"UPCOMING","siteId":1,"leadMinutes":120,"emailEnabled":true}
                """;
        mvc.perform(post("/api/v1/alert-rules")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.eventType").value("UPCOMING"))
                .andExpect(jsonPath("$.leadMinutes").value(120))
                .andExpect(jsonPath("$.emailEnabled").value(true))
                .andExpect(jsonPath("$.version").value(0));

        mvc.perform(get("/api/v1/alert-rules").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].companyId").value(1))
                .andExpect(jsonPath("$[0].siteId").value(1));
        mvc.perform(post("/api/v1/alert-rules")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALERT_RULE_ALREADY_EXISTS"));
        mvc.perform(post("/api/v1/alert-rules")
                        .header("Authorization", bearer(supervisor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    void createsEveryConfiguredOccurrenceOnceForActiveScopedSupervisors() {
        clock.set(NOW.minusSeconds(172_800));
        for (AlertEventType type : AlertEventType.values()) {
            createRule(type, false);
        }
        clock.set(NOW);

        obligation(NOW.plusSeconds(3_600));
        obligation(NOW.minusSeconds(60));
        Obligation submitted = obligation(NOW.plusSeconds(3_600));
        submitted.markSubmitted();
        obligations.saveAndFlush(submitted);
        Execution execution = Execution.start(submitted.getId(), operator.getId(), NOW.minusSeconds(300));
        execution.submit("Completed", NOW.minusSeconds(120));
        execution = executions.saveAndFlush(execution);
        exceptions.saveAndFlush(new OperationalException(execution.getId(), null, ExceptionReason.OTHER,
                "Operational issue", operator.getId(), NOW.minusSeconds(180), UUID.randomUUID()));
        ComplianceCase complianceCase = new ComplianceCase(submitted.getId(), 1L, 1L,
                supervisor.getId(), NOW.minusSeconds(100));
        complianceCase.appendDecision(NOW.minusSeconds(90));
        complianceCase = complianceCases.saveAndFlush(complianceCase);
        ComplianceResult result = complianceResults.saveAndFlush(new ComplianceResult(
                complianceCase.getId(), execution.getId(), 1, null, ComplianceOutcome.NON_COMPLIANT,
                "execution-v" + execution.getVersion(), execution.getVersion(), null, null, null, null,
                "Corrective work required", null, null, supervisor.getId(), NOW.minusSeconds(90),
                List.of(), List.of()));

        correctiveActions.saveAndFlush(corrective(complianceCase, result, NOW, LocalDate.of(2030, 2, 12)));
        CorrectiveAction submittedAction = corrective(complianceCase, result,
                NOW.minusSeconds(300), LocalDate.of(2030, 2, 12));
        submittedAction.submitAttention(operator.getId(), "Completed", NOW.minusSeconds(60));
        correctiveActions.saveAndFlush(submittedAction);
        correctiveActions.saveAndFlush(corrective(complianceCase, result,
                NOW.minusSeconds(600), LocalDate.of(2030, 2, 8)));

        var first = generation.evaluate();
        var second = generation.evaluate();
        User lateSupervisor = user("Late supervisor", Role.SUPERVISOR, 1L);
        var afterRecipientChange = generation.evaluate();

        assertThat(first.created()).isEqualTo(9);
        assertThat(second.created()).isZero();
        assertThat(afterRecipientChange.created()).isZero();
        assertThat(alerts.findAll()).hasSize(9)
                .allSatisfy(alert -> assertThat(alert.getRecipientId()).isEqualTo(supervisor.getId()));
        assertThat(alerts.findAll()).extracting(Alert::getEventType)
                .containsAll(Set.of(AlertEventType.values()));
        assertThat(alerts.findAll()).noneMatch(alert -> alert.getRecipientId().equals(otherSiteSupervisor.getId()));
        assertThat(alerts.findAll()).noneMatch(alert -> alert.getRecipientId().equals(lateSupervisor.getId()));
    }

    @Test
    void staleSubmittedObligationDoesNotCreateUpcomingAlert() {
        createRule(AlertEventType.UPCOMING, false);
        Obligation submitted = obligation(NOW.plusSeconds(3_600));
        submitted.markSubmitted();
        obligations.saveAndFlush(submitted);

        assertThat(generation.evaluate().created()).isZero();
        assertThat(alerts.count()).isZero();
    }

    @Test
    void reactivatedRuleDoesNotBackfillEventsThatOccurredWhileDisabled() {
        var rule = createRule(AlertEventType.SUBMITTED_FOR_REVIEW, false);
        ruleService.update(rule.id(), new AlertRuleService.UpdateAlertRuleRequest(
                null, false, false, rule.version()), admin);
        Obligation submitted = obligation(NOW.plusSeconds(3_600));
        submitted.markSubmitted();
        obligations.saveAndFlush(submitted);
        Execution execution = Execution.start(submitted.getId(), operator.getId(), NOW.plusSeconds(10));
        execution.submit("Completed", NOW.plusSeconds(20));
        executions.saveAndFlush(execution);

        clock.set(NOW.plusSeconds(60));
        ruleService.update(rule.id(), new AlertRuleService.UpdateAlertRuleRequest(
                null, false, true, 1), admin);

        assertThat(generation.evaluate().created()).isZero();
        assertThat(alerts.count()).isZero();
    }

    @Test
    void emailDeliveryUsesPersistentRetriesAndBecomesTerminalWithoutDuplicates() {
        createRule(AlertEventType.UPCOMING, true);
        obligation(NOW.plusSeconds(3_600));
        assertThat(generation.evaluate().created()).isEqualTo(1);
        Long deliveryId = deliveries.findAll().get(0).getId();

        for (int attempt = 1; attempt <= 6; attempt++) {
            var current = deliveries.findById(deliveryId).orElseThrow();
            clock.set(current.getNextAttemptAt());
            deliveryService.deliver(deliveryId);
            var updated = deliveries.findById(deliveryId).orElseThrow();
            assertThat(updated.getAttemptCount()).isEqualTo(attempt);
            if (attempt < 6) {
                assertThat(updated.getStatus()).isEqualTo(AlertDeliveryStatus.PENDING);
            }
        }

        assertThat(deliveries.findById(deliveryId).orElseThrow().getStatus())
                .isEqualTo(AlertDeliveryStatus.FAILED);
        assertThat(emailSender.calls).isEqualTo(6);
        assertThat(alerts.count()).isEqualTo(1);
        assertThat(generation.evaluate().created()).isZero();
    }

    @Test
    void supervisorReadsTheDurableInAppAlertThroughTheUnifiedInbox() throws Exception {
        createRule(AlertEventType.UPCOMING, false);
        obligation(NOW.plusSeconds(3_600));
        assertThat(generation.evaluate().created()).isEqualTo(1);
        Long alertId = alerts.findAll().get(0).getId();

        mvc.perform(get("/api/v1/notifications").header("Authorization", bearer(supervisor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value("alert:" + alertId))
                .andExpect(jsonPath("$.items[0].type").value("UPCOMING"))
                .andExpect(jsonPath("$.unreadCount").value(1));
        mvc.perform(patch("/api/v1/notifications/{id}", "alert:" + alertId)
                        .header("Authorization", bearer(supervisor))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"read\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));
    }

    private AlertRuleService.AlertRuleResponse createRule(AlertEventType type, boolean email) {
        return ruleService.create(new AlertRuleService.CreateAlertRuleRequest(
                type, 1L, type == AlertEventType.UPCOMING ? 1_440 : null, email), admin);
    }

    private Obligation obligation(Instant dueAt) {
        return obligations.saveAndFlush(new Obligation("Work", "Safe description", "Main site",
                operator.getId(), dueAt, 1L, 1L));
    }

    private CorrectiveAction corrective(ComplianceCase complianceCase, ComplianceResult result,
                                        Instant createdAt, LocalDate targetDate) {
        return new CorrectiveAction(complianceCase.getId(), result.getId(), 1L, 1L, operator.getId(),
                "Correct the finding", targetDate, supervisor.getId(), createdAt);
    }

    private User user(String name, Role role, Long siteId) {
        return users.saveAndFlush(new User(name, UUID.randomUUID() + "@example.test",
                passwords.encode("Password123!"), role, 1L, siteId));
    }

    private String bearer(User user) {
        return "Bearer " + jwt.createToken(user);
    }

    @TestConfiguration
    static class AlertTestConfiguration {
        @Bean
        @Primary
        MutableClock alertClock() {
            return new MutableClock();
        }

        @Bean
        @Primary
        CapturingAlertEmailSender capturingAlertEmailSender() {
            return new CapturingAlertEmailSender();
        }
    }

    static class MutableClock extends Clock {
        private final AtomicReference<Instant> now = new AtomicReference<>(NOW);
        void set(Instant value) { now.set(value); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    }

    static class CapturingAlertEmailSender implements AlertEmailSender {
        int calls;
        void reset() { calls = 0; }
        @Override
        public String send(Alert alert, User recipient) {
            calls++;
            throw new IllegalStateException("simulated provider failure");
        }
    }
}
