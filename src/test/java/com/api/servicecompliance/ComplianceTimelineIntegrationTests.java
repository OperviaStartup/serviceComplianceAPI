package com.api.servicecompliance;

import com.api.servicecompliance.authentication.domain.model.User;
import com.api.servicecompliance.authentication.domain.model.SiteScope;
import com.api.servicecompliance.authentication.domain.repository.UserRepository;
import com.api.servicecompliance.authentication.domain.repository.SiteScopeRepository;
import com.api.servicecompliance.authentication.infrastructure.security.JwtService;
import com.api.servicecompliance.compliance.application.ComplianceTimelineService;
import com.api.servicecompliance.compliance.domain.model.ClientObservation;
import com.api.servicecompliance.compliance.domain.model.ClientObservationOrigin;
import com.api.servicecompliance.compliance.domain.model.ComplianceCase;
import com.api.servicecompliance.compliance.domain.model.ComplianceOutcome;
import com.api.servicecompliance.compliance.domain.model.ComplianceResult;
import com.api.servicecompliance.compliance.domain.model.ComplianceTimelineEvent;
import com.api.servicecompliance.compliance.domain.model.ComplianceTimelineEventType;
import com.api.servicecompliance.compliance.domain.model.CorrectiveAction;
import com.api.servicecompliance.compliance.domain.model.CorrectiveActionSubmission;
import com.api.servicecompliance.compliance.domain.model.TimelineActorKind;
import com.api.servicecompliance.compliance.domain.repository.ClientObservationRepository;
import com.api.servicecompliance.compliance.domain.repository.ComplianceCaseRepository;
import com.api.servicecompliance.compliance.domain.repository.ComplianceResultRepository;
import com.api.servicecompliance.compliance.domain.repository.CorrectiveActionRepository;
import com.api.servicecompliance.compliance.domain.repository.CorrectiveActionSubmissionRepository;
import com.api.servicecompliance.executions.domain.model.Evidence;
import com.api.servicecompliance.executions.domain.model.ExceptionReason;
import com.api.servicecompliance.executions.domain.model.Execution;
import com.api.servicecompliance.executions.domain.model.OperationalException;
import com.api.servicecompliance.executions.domain.repository.EvidenceRepository;
import com.api.servicecompliance.executions.domain.repository.ExecutionRepository;
import com.api.servicecompliance.executions.domain.repository.OperationalExceptionRepository;
import com.api.servicecompliance.obligations.domain.model.Obligation;
import com.api.servicecompliance.obligations.domain.repository.ObligationRepository;
import com.api.servicecompliance.shared.domain.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import(ComplianceTimelineIntegrationTests.ClockConfiguration.class)
class ComplianceTimelineIntegrationTests {
    private static final Instant BASE = Instant.parse("2031-04-05T14:00:00Z");

    @Autowired ComplianceTimelineService timelines;
    @Autowired ComplianceCaseRepository cases;
    @Autowired ComplianceResultRepository results;
    @Autowired ClientObservationRepository observations;
    @Autowired CorrectiveActionRepository actions;
    @Autowired CorrectiveActionSubmissionRepository submissions;
    @Autowired ObligationRepository obligations;
    @Autowired ExecutionRepository executions;
    @Autowired EvidenceRepository evidence;
    @Autowired OperationalExceptionRepository exceptions;
    @Autowired UserRepository users;
    @Autowired SiteScopeRepository sites;
    @Autowired PasswordEncoder passwords;
    @Autowired JwtService jwt;
    @Autowired MockMvc mvc;
    @Autowired MutableClock clock;
    @Autowired JdbcTemplate jdbc;

    private User supervisor;
    private User operator;
    private ComplianceCase complianceCase;
    private ComplianceResult originalResult;
    private ComplianceResult reevaluatedResult;

    @BeforeEach
    void setUp() {
        clock.set(BASE.plusSeconds(1_000));
        supervisor = user("Timeline supervisor", Role.SUPERVISOR, 1L);
        operator = user("Timeline operator", Role.OPERATOR, 1L);

        Obligation obligation = obligations.saveAndFlush(new Obligation(
                "Inspect service", "Inspect completed cleaning", "Main site", operator.getId(),
                BASE, BASE.plusSeconds(3_600), 1L, 1L, List.of(), List.of()));
        Execution execution = executions.saveAndFlush(Execution.start(
                obligation.getId(), operator.getId(), BASE.plusSeconds(10)));
        Evidence storedEvidence = evidence.saveAndFlush(Evidence.photo(execution.getId(), null,
                "company/1/timeline.png", "image/png", 12, "a".repeat(64),
                BASE.plusSeconds(19), BASE.plusSeconds(20)));
        exceptions.saveAndFlush(new OperationalException(execution.getId(), null,
                ExceptionReason.OTHER, "Client-area issue", operator.getId(),
                BASE.plusSeconds(20), UUID.randomUUID()));
        execution.evidenceAttached(BASE.plusSeconds(20));
        execution.exceptionReported(BASE.plusSeconds(20));
        execution.submit("Submitted", BASE.plusSeconds(30));
        executions.saveAndFlush(execution);
        obligation.markInProgress();
        obligation.markSubmitted();
        obligations.saveAndFlush(obligation);

        complianceCase = new ComplianceCase(obligation.getId(), 1L, 1L,
                supervisor.getId(), BASE.plusSeconds(40));
        long firstVersion = complianceCase.appendDecision(BASE.plusSeconds(40));
        complianceCase = cases.saveAndFlush(complianceCase);
        originalResult = results.saveAndFlush(new ComplianceResult(
                complianceCase.getId(), execution.getId(), firstVersion, null,
                ComplianceOutcome.NON_COMPLIANT, "execution-v3", execution.getVersion(),
                null, null, null, null, "Initial non-compliance", null, null,
                supervisor.getId(), BASE.plusSeconds(40), List.of(), List.of()));

        UUID observationSeries = UUID.randomUUID();
        ClientObservation observation = observations.saveAndFlush(new ClientObservation(
                complianceCase.getId(), observationSeries, 1, null, "Client called",
                ClientObservationOrigin.PHONE, LocalDate.of(2031, 4, 5), null,
                supervisor.getId(), BASE.plusSeconds(50)));
        ClientObservation amendment = observations.saveAndFlush(new ClientObservation(
                complianceCase.getId(), observationSeries, 2, observation.getId(),
                "Client confirmed by email", ClientObservationOrigin.EMAIL,
                LocalDate.of(2031, 4, 5), "Corrected origin", supervisor.getId(),
                BASE.plusSeconds(50)));
        long secondVersion = complianceCase.appendDecision(BASE.plusSeconds(60));
        cases.saveAndFlush(complianceCase);
        reevaluatedResult = results.saveAndFlush(new ComplianceResult(
                complianceCase.getId(), execution.getId(), secondVersion, originalResult.getId(),
                ComplianceOutcome.COMPLIANT, "execution-v3", execution.getVersion(),
                null, null, null, null, "Reevaluation passed", "Client observation",
                amendment.getId(), supervisor.getId(), BASE.plusSeconds(60), List.of(), List.of()));

        CorrectiveAction action = actions.saveAndFlush(new CorrectiveAction(
                complianceCase.getId(), originalResult.getId(), 1L, 1L, operator.getId(),
                "Correct service defect", LocalDate.of(2031, 4, 6), supervisor.getId(),
                BASE.plusSeconds(70)));
        action.submitAttention(operator.getId(), "First correction", BASE.plusSeconds(80));
        action = actions.saveAndFlush(action);
        submissions.saveAndFlush(new CorrectiveActionSubmission(action.getId(), 1,
                action.getVersion(), "First submission", operator.getId(),
                BASE.plusSeconds(80), List.of()));
        action.returnForCorrection(supervisor.getId(), "Needs more work", BASE.plusSeconds(90));
        action = actions.saveAndFlush(action);
        action.submitAttention(operator.getId(), "Second correction", BASE.plusSeconds(100));
        action = actions.saveAndFlush(action);
        submissions.saveAndFlush(new CorrectiveActionSubmission(action.getId(), 2,
                action.getVersion(), "Second submission", operator.getId(),
                BASE.plusSeconds(100), List.of()));
        action.verifyAndClose(supervisor.getId(), "Verified", BASE.plusSeconds(110));
        actions.saveAndFlush(action);

        assertThat(storedEvidence.getCreatedBy()).isNull();
    }

    @Test
    void returnsCompleteOrderedTimelineAndPreservesEveryResult() throws Exception {
        var page = timelines.get(complianceCase.getId(), null, 100, supervisor);

        assertThat(page.items()).extracting(ComplianceTimelineEvent::eventType)
                .contains(ComplianceTimelineEventType.EXECUTION_STARTED,
                        ComplianceTimelineEventType.EXECUTION_SUBMITTED,
                        ComplianceTimelineEventType.EVIDENCE_ATTACHED,
                        ComplianceTimelineEventType.EXCEPTION_REPORTED,
                        ComplianceTimelineEventType.COMPLIANCE_RESULT_RECORDED,
                        ComplianceTimelineEventType.CLIENT_OBSERVATION_RECORDED,
                        ComplianceTimelineEventType.CLIENT_OBSERVATION_AMENDED,
                        ComplianceTimelineEventType.CORRECTIVE_ACTION_ASSIGNED,
                        ComplianceTimelineEventType.CORRECTIVE_ATTENTION_SUBMITTED,
                        ComplianceTimelineEventType.CORRECTIVE_ACTION_RETURNED,
                        ComplianceTimelineEventType.CORRECTIVE_ACTION_VERIFIED);
        assertThat(page.items().stream()
                .filter(item -> item.eventType() == ComplianceTimelineEventType.COMPLIANCE_RESULT_RECORDED)
                .map(item -> item.references().resultId()))
                .containsExactly(originalResult.getId(), reevaluatedResult.getId());
        assertThat(page.items()).isSortedAccordingTo(Comparator
                .comparing(ComplianceTimelineEvent::occurredAt)
                .thenComparing(item -> item.eventType().name())
                .thenComparing(ComplianceTimelineEvent::eventId));
        assertThat(page.items().stream()
                .filter(item -> item.eventType() == ComplianceTimelineEventType.EVIDENCE_ATTACHED)
                .findFirst().orElseThrow().actor().kind()).isEqualTo(TimelineActorKind.LEGACY_UNKNOWN);

        String response = mvc.perform(get("/api/v1/compliance-cases/{id}/timeline", complianceCase.getId())
                        .header("Authorization", "Bearer " + jwt.createToken(supervisor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.complianceCase.id").value(complianceCase.getId()))
                .andExpect(jsonPath("$.obligation.id").isNumber())
                .andReturn().getResponse().getContentAsString();
        assertThat(response).doesNotContain("storageKey", "company/1/timeline.png");
    }

    @Test
    void cursorPagesStableOrderWithoutOmissionsOrDuplicates() {
        var expected = timelines.get(complianceCase.getId(), null, 100, supervisor);
        List<ComplianceTimelineEvent> collected = new ArrayList<>();
        String cursor = null;
        Instant asOf = null;
        do {
            var page = timelines.get(complianceCase.getId(), cursor, 3, supervisor);
            if (asOf == null) asOf = page.asOf();
            assertThat(page.asOf()).isEqualTo(asOf);
            collected.addAll(page.items());
            cursor = page.nextCursor();
        } while (cursor != null);

        assertThat(collected).extracting(ComplianceTimelineEvent::eventId)
                .containsExactlyElementsOf(expected.items().stream()
                        .map(ComplianceTimelineEvent::eventId).toList());
        assertThat(new HashSet<>(collected.stream().map(ComplianceTimelineEvent::eventId).toList()))
                .hasSameSizeAs(collected);
    }

    @Test
    void enforcesRoleSiteScopeAndActorBoundCursor() throws Exception {
        var first = timelines.get(complianceCase.getId(), null, 2, supervisor);
        User sameSiteSupervisor = user("Second supervisor", Role.SUPERVISOR, 1L);
        if (!sites.existsById(2L)) sites.saveAndFlush(new SiteScope(2L, 1L, "Other site"));
        User otherSiteSupervisor = user("Other site supervisor", Role.SUPERVISOR, 2L);
        Integer companyTables = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE lower(table_name) = 'companies'",
                Integer.class);
        if (companyTables != null && companyTables > 0) {
            jdbc.update("INSERT INTO companies(id,name) VALUES (?,?)", 99L, "Other company");
        }
        sites.saveAndFlush(new SiteScope(99L, 99L, "Other company site"));
        User otherCompanySupervisor = users.saveAndFlush(new User("Other company supervisor",
                UUID.randomUUID() + "@example.test", passwords.encode("Password123!"),
                Role.SUPERVISOR, 99L, 99L));

        mvc.perform(get("/api/v1/compliance-cases/{id}/timeline", complianceCase.getId())
                        .header("Authorization", "Bearer " + jwt.createToken(operator)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/compliance-cases/{id}/timeline", complianceCase.getId())
                        .header("Authorization", "Bearer " + jwt.createToken(otherSiteSupervisor)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/compliance-cases/{id}/timeline", complianceCase.getId())
                        .header("Authorization", "Bearer " + jwt.createToken(otherCompanySupervisor)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/compliance-cases/{id}/timeline", complianceCase.getId())
                        .param("cursor", first.nextCursor())
                        .header("Authorization", "Bearer " + jwt.createToken(sameSiteSupervisor)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/compliance-cases/{id}/timeline", complianceCase.getId())
                        .param("cursor", "not-a-valid-cursor")
                        .header("Authorization", "Bearer " + jwt.createToken(supervisor)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/compliance-cases/{id}/timeline", complianceCase.getId())
                        .param("limit", "101")
                        .header("Authorization", "Bearer " + jwt.createToken(supervisor)))
                .andExpect(status().isBadRequest());
    }

    private User user(String name, Role role, Long siteId) {
        return users.saveAndFlush(new User(name, UUID.randomUUID() + "@example.test",
                passwords.encode("Password123!"), role, 1L, siteId));
    }

    @TestConfiguration
    static class ClockConfiguration {
        @Bean
        @Primary
        MutableClock mutableClock() { return new MutableClock(); }
    }

    static class MutableClock extends Clock {
        private Instant instant = BASE;

        void set(Instant value) { instant = value; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return instant; }
    }
}
