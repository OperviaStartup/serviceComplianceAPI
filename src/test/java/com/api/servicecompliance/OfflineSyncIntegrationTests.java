package com.api.servicecompliance;

import com.api.servicecompliance.authentication.domain.model.User;
import com.api.servicecompliance.authentication.domain.repository.UserRepository;
import com.api.servicecompliance.authentication.infrastructure.security.JwtService;
import com.api.servicecompliance.executions.application.*;
import com.api.servicecompliance.executions.domain.model.EvidenceType;
import com.api.servicecompliance.executions.domain.model.OfflineSyncOperation;
import com.api.servicecompliance.executions.domain.model.SyncOperationType;
import com.api.servicecompliance.executions.domain.model.SyncOutcome;
import com.api.servicecompliance.executions.domain.repository.*;
import com.api.servicecompliance.obligations.domain.model.*;
import com.api.servicecompliance.obligations.domain.repository.ObligationRepository;
import com.api.servicecompliance.shared.domain.Role;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties={"spring.jpa.open-in-view=false","app.field-operations.expiry-enabled=false"})
@AutoConfigureMockMvc
@Import(OfflineSyncIntegrationTests.Fixtures.class)
class OfflineSyncIntegrationTests {
    private static final Instant START=Instant.parse("2030-01-01T15:00:00Z");
    private static final AtomicLong SOURCE_REQUIREMENT_IDS=new AtomicLong(900);
    @Autowired MockMvc mvc; @Autowired UserRepository users; @Autowired PasswordEncoder passwords;
    @Autowired JwtService jwt; @Autowired ObligationRepository obligations;
    @Autowired ExecutionRepository executions; @Autowired EvidenceRepository evidence;
    @Autowired ExecutionStepProgressRepository progress; @Autowired OperationalExceptionRepository exceptions;
    @Autowired OperationalExceptionEvidenceRepository exceptionEvidence;
    @Autowired OfflineSyncOperationRepository syncOperations; @Autowired MutableClock clock;
    private final ObjectMapper json=new ObjectMapper();
    private User owner,supervisor; private String ownerToken,supervisorToken;
    private final List<User> fixtures=new ArrayList<>();

    @BeforeEach void setUp() {
        clock.set(START.plusSeconds(60));
        owner=user(Role.OPERATOR); supervisor=user(Role.SUPERVISOR);
        ownerToken="Bearer "+jwt.createToken(owner); supervisorToken="Bearer "+jwt.createToken(supervisor);
    }

    @AfterEach void clean() {
        syncOperations.deleteAll();
        for(User user:fixtures) for(Obligation obligation:obligations.findByAssignedOperatorId(user.getId())) {
            for(var execution:executions.findByObligationId(obligation.getId())) {
                var ids=exceptions.findByExecutionIdOrderByReportedAtAscIdAsc(execution.getId()).stream()
                        .map(com.api.servicecompliance.executions.domain.model.OperationalException::getId).toList();
                exceptionEvidence.deleteAll(exceptionEvidence.findByExceptionIdIn(ids));
                exceptions.deleteAll(exceptions.findByExecutionIdOrderByReportedAtAscIdAsc(execution.getId()));
                progress.deleteAll(progress.findByExecutionId(execution.getId()));
                evidence.deleteAll(evidence.findByExecutionId(execution.getId()));
                executions.delete(execution);
            }
            obligations.delete(obligation);
        }
        users.deleteAll(fixtures); fixtures.clear();
    }

    @Test void reordersDependenciesAndReplaysTheCompleteOfflineJourney() throws Exception {
        Obligation obligation=obligation(EvidenceType.QR_CODE);
        long stepId=obligation.getSteps().get(0).getId();
        long requirementId=obligation.getEvidenceRequirements().get(0).getId();
        UUID start=UUID.randomUUID(),attach=UUID.randomUUID(),exception=UUID.randomUUID();
        UUID step=UUID.randomUUID(),submit=UUID.randomUUID();
        ObjectNode manifest=batch();
        manifest.withArray("items")
                .add(reference(item(submit,"SUBMIT_EXECUTION").put("executionRef",start.toString())
                        .put("expectedVersion",3),"dependsOn",step))
                .add(reference(reference(item(exception,"REPORT_EXCEPTION")
                        .put("executionRef",start.toString()).put("reason","AREA_CLOSED")
                        .put("description","Door locked").put("expectedVersion",1),
                        "evidenceRefs",attach),"dependsOn",attach))
                .add(reference(item(step,"UPDATE_STEP").put("executionRef",start.toString())
                        .put("stepId",stepId).put("completed",true).put("expectedVersion",2),
                        "dependsOn",exception))
                .add(reference(item(attach,"ATTACH_EVIDENCE").put("executionRef",start.toString())
                        .put("evidenceRequirementId",requirementId).put("textValue","OPER-001")
                        .put("capturedAt",clock.instant().toString()).put("expectedVersion",0),
                        "dependsOn",start))
                .add(item(start,"START_EXECUTION").put("obligationId",obligation.getId()));

        JsonNode first=sync(manifest,ownerToken);
        assertThat(first.path("items")).hasSize(5);
        assertThat(first.path("items")).allMatch(result -> result.path("outcome").asText().equals("SYNCED"));
        assertThat(first.path("items").get(0).path("clientOperationId").asText()).isEqualTo(submit.toString());
        assertThat(executions.findByObligationId(obligation.getId()).get(0).getState().name()).isEqualTo("SUBMITTED");
        assertThat(evidence.findAll()).hasSize(1);
        assertThat(exceptions.findAll()).hasSize(1);

        JsonNode replay=sync(manifest,ownerToken);
        assertThat(replay).isEqualTo(first);
        assertThat(executions.findByObligationId(obligation.getId())).hasSize(1);
        assertThat(evidence.findAll()).hasSize(1);
        assertThat(exceptions.findAll()).hasSize(1);

        ((ObjectNode)manifest.withArray("items").get(0)).put("notes","changed");
        JsonNode mismatch=sync(manifest,ownerToken);
        assertThat(mismatch.path("items").get(0).path("outcome").asText()).isEqualTo("REQUIRES_ATTENTION");
        assertThat(mismatch.path("items").get(0).path("code").asText()).isEqualTo("IDEMPOTENCY_KEY_MISMATCH");
    }

    @Test void preservesSuccessfulItemsWhenAnotherItemNeedsAttention() throws Exception {
        Obligation obligation=obligation(null); UUID start=UUID.randomUUID(),invalid=UUID.randomUUID();
        ObjectNode manifest=batch(); UUID missing=UUID.randomUUID();
        manifest.withArray("items")
                .add(item(invalid,"UPDATE_STEP").put("executionRef",missing.toString()).put("stepId",1)
                        .put("completed",true).put("expectedVersion",0))
                .add(item(start,"START_EXECUTION").put("obligationId",obligation.getId()));
        JsonNode response=sync(manifest,ownerToken);
        assertThat(response.path("items").get(0).path("code").asText()).isEqualTo("DEPENDENCY_NOT_FOUND");
        assertThat(response.path("items").get(1).path("outcome").asText()).isEqualTo("SYNCED");
        assertThat(executions.findByObligationId(obligation.getId())).hasSize(1);
    }

    @Test void returnsCurrentVersionForAnOptimisticConflict() throws Exception {
        Obligation obligation=obligation(null); UUID start=UUID.randomUUID(),step=UUID.randomUUID();
        ObjectNode manifest=batch();
        manifest.withArray("items")
                .add(reference(item(step,"UPDATE_STEP").put("executionRef",start.toString())
                        .put("stepId",obligation.getSteps().get(0).getId()).put("completed",true)
                        .put("expectedVersion",9),"dependsOn",start))
                .add(item(start,"START_EXECUTION").put("obligationId",obligation.getId()));
        JsonNode response=sync(manifest,ownerToken);
        assertThat(response.path("items").get(0).path("code").asText()).isEqualTo("VERSION_CONFLICT");
        assertThat(response.path("items").get(0).path("currentVersion").asLong()).isZero();
    }

    @Test void supportsBinaryEvidenceAndRejectsNonOperatorsAtTheBoundary() throws Exception {
        Obligation obligation=obligation(EvidenceType.PHOTO); UUID start=UUID.randomUUID(),attach=UUID.randomUUID();
        ObjectNode manifest=batch();
        manifest.withArray("items")
                .add(reference(item(attach,"ATTACH_EVIDENCE").put("executionRef",start.toString())
                        .put("evidenceRequirementId",obligation.getEvidenceRequirements().get(0).getId())
                        .put("fileKey","photo-a.png").put("capturedAt",clock.instant().toString())
                        .put("expectedVersion",0),"dependsOn",start))
                .add(item(start,"START_EXECUTION").put("obligationId",obligation.getId()));
        MockMultipartFile file=new MockMultipartFile("files","photo-a.png","image/png",png());
        JsonNode response=sync(manifest,ownerToken,file);
        assertThat(response.path("items").get(0).path("resourceType").asText()).isEqualTo("EVIDENCE");
        mvc.perform(request(manifest,supervisorToken,file)).andExpect(status().isForbidden());
    }

    @Test void synchronizesTraditionalPhotoAndReplaysAcceptedWorkAfterDeadline() throws Exception {
        Obligation obligation=photoObligation();
        long photoId=obligation.getPhotoRequirements().get(0).getId();
        UUID start=UUID.randomUUID(),step=UUID.randomUUID(),attach=UUID.randomUUID(),submit=UUID.randomUUID();
        ObjectNode manifest=batch();
        manifest.withArray("items")
                .add(reference(item(submit,"SUBMIT_EXECUTION").put("executionRef",start.toString())
                        .put("expectedVersion",2),"dependsOn",attach))
                .add(reference(item(attach,"ATTACH_EVIDENCE").put("executionRef",start.toString())
                        .put("photoRequirementId",photoId).put("fileKey","traditional.png")
                        .put("capturedAt",clock.instant().toString()).put("expectedVersion",1),"dependsOn",step))
                .add(reference(item(step,"UPDATE_STEP").put("executionRef",start.toString())
                        .put("stepId",obligation.getSteps().get(0).getId()).put("completed",true)
                        .put("expectedVersion",0),"dependsOn",start))
                .add(item(start,"START_EXECUTION").put("obligationId",obligation.getId()));
        MockMultipartFile file=new MockMultipartFile("files","traditional.png","image/png",png());
        JsonNode response=sync(manifest,ownerToken,file);
        assertThat(response.path("items")).allMatch(value -> value.path("outcome").asText().equals("SYNCED"));
        assertThat(response.path("items").get(1).path("resourceType").asText()).isEqualTo("EVIDENCE");
        var execution=executions.findByObligationId(obligation.getId()).get(0);
        assertThat(execution.getState().name()).isEqualTo("SUBMITTED");
        var photo=evidence.findByExecutionIdAndPhotoRequirementId(execution.getId(),photoId).orElseThrow();
        assertThat(response.path("items").get(1).path("resourceId").asLong()).isEqualTo(photo.getId());

        clock.set(START.plusSeconds(7200));
        assertThat(sync(manifest,ownerToken,file)).isEqualTo(response);
        assertThat(evidence.findByExecutionId(execution.getId())).hasSize(1);
        ((ObjectNode)manifest.withArray("items").get(1)).put("photoRequirementId",photoId+1);
        JsonNode changed=sync(manifest,ownerToken,file);
        assertThat(changed.path("items").get(1).path("code").asText()).isEqualTo("IDEMPOTENCY_KEY_MISMATCH");
        assertThat(evidence.findByExecutionId(execution.getId())).hasSize(1);
    }

    @Test void rejectsNewTraditionalPhotoAfterDeadlineEvenWhenCapturedEarlier() throws Exception {
        Obligation obligation=photoObligation();
        long executionId=start(obligation);
        clock.set(START.plusSeconds(3601));
        ObjectNode manifest=batch();
        manifest.withArray("items").add(item(UUID.randomUUID(),"ATTACH_EVIDENCE")
                .put("executionId",executionId).put("photoRequirementId",obligation.getPhotoRequirements().get(0).getId())
                .put("fileKey","late.png").put("capturedAt",START.plusSeconds(60).toString()).put("expectedVersion",0));
        JsonNode response=sync(manifest,ownerToken,new MockMultipartFile("files","late.png","image/png",png()));
        assertThat(response.path("items").get(0).path("outcome").asText()).isEqualTo("REQUIRES_ATTENTION");
        assertThat(response.path("items").get(0).path("code").asText()).isEqualTo("OBLIGATION_OVERDUE");
        assertThat(evidence.findByExecutionId(executionId)).isEmpty();
        assertThat(executions.findById(executionId).orElseThrow().getVersion()).isZero();
        assertThat(executions.findById(executionId).orElseThrow().getState().name()).isEqualTo("IN_PROGRESS");
    }

    @Test void rejectsMissingOrAmbiguousTargetsAndInvalidTraditionalPhotoPayloads() throws Exception {
        Obligation obligation=photoObligation();
        long executionId=start(obligation),photoId=obligation.getPhotoRequirements().get(0).getId();
        List<ObjectNode> invalid=List.of(
                item(UUID.randomUUID(),"ATTACH_EVIDENCE"),
                item(UUID.randomUUID(),"ATTACH_EVIDENCE").put("photoRequirementId",photoId).put("evidenceRequirementId",photoId),
                item(UUID.randomUUID(),"ATTACH_EVIDENCE").put("photoRequirementId",photoId),
                item(UUID.randomUUID(),"ATTACH_EVIDENCE").put("photoRequirementId",photoId).put("textValue","OPER-001"),
                item(UUID.randomUUID(),"ATTACH_EVIDENCE").put("photoRequirementId",photoId).put("fileKey","invalid.png").put("latitude",-12.0));
        for (ObjectNode operation:invalid) {
            operation.put("executionId",executionId).put("expectedVersion",0).put("capturedAt",clock.instant().toString());
            ObjectNode manifest=batch(); manifest.withArray("items").add(operation);
            MockMultipartFile[] files=operation.has("fileKey")
                    ? new MockMultipartFile[]{new MockMultipartFile("files","invalid.png","image/png",png())}
                    : new MockMultipartFile[0];
            JsonNode response=sync(manifest,ownerToken,files);
            assertThat(response.path("items").get(0).path("code").asText()).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(evidence.findByExecutionId(executionId)).isEmpty();
        assertThat(executions.findById(executionId).orElseThrow().getVersion()).isZero();
    }

    @Test void traditionalPhotoCannotUseAnotherObligationsRequirementOrAnotherOperator() throws Exception {
        Obligation own=photoObligation(),other=photoObligation();
        long executionId=start(own);
        MockMultipartFile file=new MockMultipartFile("files","scoped.png","image/png",png());
        ObjectNode wrongRequirement=batch();
        wrongRequirement.withArray("items").add(item(UUID.randomUUID(),"ATTACH_EVIDENCE")
                .put("executionId",executionId).put("photoRequirementId",other.getPhotoRequirements().get(0).getId())
                .put("fileKey","scoped.png").put("capturedAt",clock.instant().toString()).put("expectedVersion",0));
        assertThat(sync(wrongRequirement,ownerToken,file).path("items").get(0).path("code").asText())
                .isEqualTo("RESOURCE_NOT_FOUND");
        User foreign=user(Role.OPERATOR);
        ObjectNode wrongOwner=batch();
        wrongOwner.withArray("items").add(item(UUID.randomUUID(),"ATTACH_EVIDENCE")
                .put("executionId",executionId).put("photoRequirementId",own.getPhotoRequirements().get(0).getId())
                .put("fileKey","scoped.png").put("capturedAt",clock.instant().toString()).put("expectedVersion",0));
        assertThat(sync(wrongOwner,"Bearer "+jwt.createToken(foreign),file).path("items").get(0).path("code").asText())
                .isEqualTo("FORBIDDEN");
        assertThat(evidence.findByExecutionId(executionId)).isEmpty();
    }

    @Test void traditionalPhotoReturnsVersionConflictWithoutDiscardingConfirmedSteps() throws Exception {
        Obligation obligation=photoObligation();
        long executionId=start(obligation);
        ObjectNode step=batch();
        step.withArray("items").add(item(UUID.randomUUID(),"UPDATE_STEP").put("executionId",executionId)
                .put("stepId",obligation.getSteps().get(0).getId()).put("completed",true).put("expectedVersion",0));
        assertThat(sync(step,ownerToken).path("items").get(0).path("outcome").asText()).isEqualTo("SYNCED");
        ObjectNode photo=batch();
        photo.withArray("items").add(item(UUID.randomUUID(),"ATTACH_EVIDENCE").put("executionId",executionId)
                .put("photoRequirementId",obligation.getPhotoRequirements().get(0).getId()).put("fileKey","stale.png")
                .put("capturedAt",clock.instant().toString()).put("expectedVersion",0));
        JsonNode response=sync(photo,ownerToken,new MockMultipartFile("files","stale.png","image/png",png()));
        assertThat(response.path("items").get(0).path("code").asText()).isEqualTo("VERSION_CONFLICT");
        assertThat(response.path("items").get(0).path("currentVersion").asLong()).isEqualTo(1);
        assertThat(evidence.findByExecutionId(executionId)).isEmpty();
        assertThat(progress.findByExecutionId(executionId)).allMatch(value -> value.isCompleted());
    }

    @Test void replaysOperationPersistedWithThePreviousContractHash() throws Exception {
        UUID operation=UUID.randomUUID();
        // Huella del contrato anterior para START_EXECUTION de obligationId=42, sin campos opcionales.
        String previousHash="2f855e48cf4668e87ca75c6c617e2692e990ba28eed8b3e5b1c72fad9303c31e";
        syncOperations.saveAndFlush(new OfflineSyncOperation(owner.getCompanyId(),owner.getId(),operation,
                SyncOperationType.START_EXECUTION,previousHash,SyncOutcome.SYNCED,"SYNCED","EXECUTION",731L,0L,
                clock.instant().minusSeconds(10),clock.instant().plus(Duration.ofDays(30))));
        ObjectNode manifest=batch(); manifest.withArray("items").add(item(operation,"START_EXECUTION").put("obligationId",42));
        JsonNode response=sync(manifest,ownerToken);
        assertThat(response.path("items").get(0).path("outcome").asText()).isEqualTo("SYNCED");
        assertThat(response.path("items").get(0).path("resourceId").asLong()).isEqualTo(731);
        assertThat(executions.findAll()).isEmpty();
        assertThat(syncOperations.findAll()).hasSize(1);
    }

    private Obligation photoObligation() {
        return obligations.saveAndFlush(new Obligation("Traditional photo work","Preserve offline work","Site",owner.getId(),
                START,START.plusSeconds(3600),1L,1L,List.of(new ObligationStep("Clean","Clean area",1)),
                List.of(new ObligationPhotoRequirement("Clean floor","Show the result",1))));
    }

    private long start(Obligation obligation) throws Exception {
        ObjectNode manifest=batch();
        manifest.withArray("items").add(item(UUID.randomUUID(),"START_EXECUTION").put("obligationId",obligation.getId()));
        JsonNode response=sync(manifest,ownerToken);
        assertThat(response.path("items").get(0).path("outcome").asText()).isEqualTo("SYNCED");
        return response.path("items").get(0).path("resourceId").asLong();
    }

    private User user(Role role) {
        User value=users.saveAndFlush(new User("Sync fixture",UUID.randomUUID()+"@example.test",
                passwords.encode("TestPassword123!"),role,1L,1L)); fixtures.add(value); return value;
    }
    private Obligation obligation(EvidenceType type) {
        List<ObligationEvidenceRequirement> requirements=type==null?List.of():List.of(
                new ObligationEvidenceRequirement(SOURCE_REQUIREMENT_IDS.incrementAndGet(),type,true,1,1,1,Map.of()));
        Obligation value=Obligation.configured("Offline work","Sync safely","Site",START,
                START.plusSeconds(3600),1L,1L,List.of(new ObligationStep("Clean","Clean area",1)),requirements);
        value.assignTo(owner.getId()); return obligations.saveAndFlush(value);
    }
    private ObjectNode batch() {
        ObjectNode value=json.createObjectNode().put("batchId",UUID.randomUUID().toString());
        value.putArray("items"); return value;
    }
    private ObjectNode item(UUID id,String type) { return json.createObjectNode().put("clientOperationId",id.toString()).put("type",type); }
    private ObjectNode reference(ObjectNode item,String field,UUID reference) {
        item.withArray(field).add(reference.toString()); return item;
    }
    private JsonNode sync(ObjectNode manifest,String token,MockMultipartFile... files) throws Exception {
        return json.readTree(mvc.perform(request(manifest,token,files)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }
    private org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder request(
            ObjectNode manifest,String token,MockMultipartFile... files) throws Exception {
        var request=multipart("/api/v1/sync/batches").file(new MockMultipartFile("manifest","manifest.json",
                MediaType.APPLICATION_JSON_VALUE,json.writeValueAsBytes(manifest))).header("Authorization",token);
        for(MockMultipartFile file:files) request.file(file); return request;
    }
    private static byte[] png() throws Exception {
        var image=new BufferedImage(1,1,BufferedImage.TYPE_INT_RGB); var out=new ByteArrayOutputStream();
        ImageIO.write(image,"png",out); return out.toByteArray();
    }

    @TestConfiguration static class Fixtures {
        @Bean @Primary MutableClock syncClock() { return new MutableClock(); }
        @Bean @Primary TestStorage syncStorage() { return new TestStorage(); }
    }
    static class MutableClock extends Clock {
        private final AtomicReference<Instant> value=new AtomicReference<>(START);
        void set(Instant instant) { value.set(instant); }
        public ZoneId getZone(){return ZoneOffset.UTC;} public Clock withZone(ZoneId zone){return this;}
        public Instant instant(){return value.get();}
    }
    static class TestStorage implements PhotoStorage {
        private final Map<String,byte[]> values=new ConcurrentHashMap<>();
        public void put(String key,byte[] data,String contentType){values.put(key,data.clone());}
        public byte[] get(String key){return values.get(key).clone();}
        public void delete(String key){values.remove(key);}
    }
}
