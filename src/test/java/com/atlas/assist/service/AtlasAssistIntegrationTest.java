package com.atlas.assist.service;

import com.atlas.assist.dtos.InvestigatePaymentRequest;
import com.atlas.assist.repository.PaymentInvestigationRepository;
import com.atlas.assist.repository.SupportCaseRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AtlasAssistIntegrationTest {

    private static final String TOKEN_A = "Bearer atlas-alpha-demo-token";
    private static final String TOKEN_B = "Bearer atlas-beta-demo-token";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private SupportCaseRepository supportCaseRepository;
    @Autowired
    private PaymentInvestigationRepository investigationRepository;
    @SpyBean
    private NotificationService notificationService;

    @BeforeEach
    void cleanDynamicTables() {
        reset(notificationService);
        supportCaseRepository.deleteAll();
        investigationRepository.deleteAll();
    }

    @Test
    void unauthenticatedOrInvalidToken_returns401() throws Exception {
        mockMvc.perform(get("/api/accounts/1001001"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/accounts/1001001")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tenantIsolation_blocksCrossTenantAccountsInvestigationsAndCases() throws Exception {
        // Tenant A cannot read Tenant B's account
        mockMvc.perform(get("/api/accounts/2001001")
                        .header(HttpHeaders.AUTHORIZATION, TOKEN_A))
                .andExpect(status().isNotFound());

        // Tenant A creates an eligible investigation and case
        UUID investigationId = createInvestigation(TOKEN_A, "1001001", "PAY-APPLIED-NOTOKEN");
        UUID caseId = createCase(TOKEN_A, investigationId, "iso-key-1", "Missing token");

        // Tenant B cannot create a case from Tenant A's investigation or read Tenant A's case
        mockMvc.perform(post("/api/support-cases")
                        .header(HttpHeaders.AUTHORIZATION, TOKEN_B)
                        .header("Idempotency-Key", "iso-key-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"investigationId\":\"" + investigationId + "\",\"notes\":\"steal\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/support-cases/{id}", caseId)
                        .header(HttpHeaders.AUTHORIZATION, TOKEN_B))
                .andExpect(status().isNotFound());

        // Tenant B's case list remains empty
        mockMvc.perform(get("/api/support-cases")
                        .header(HttpHeaders.AUTHORIZATION, TOKEN_B))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void duplicateAndConflictRequests_behaveIdempotently() throws Exception {
        UUID investigationId = createInvestigation(TOKEN_A, "1001001", "PAY-REVERSED-01");
        String body = "{\"investigationId\":\"" + investigationId + "\",\"notes\":\"Reversed payment\"}";

        MvcResult first = mockMvc.perform(post("/api/support-cases")
                        .header(HttpHeaders.AUTHORIZATION, TOKEN_A)
                        .header("Idempotency-Key", "dup-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        MvcResult retry = mockMvc.perform(post("/api/support-cases")
                        .header(HttpHeaders.AUTHORIZATION, TOKEN_A)
                        .header("Idempotency-Key", "dup-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        String firstId = objectMapper.readTree(first.getResponse().getContentAsString()).get("id").asText();
        String retryId = objectMapper.readTree(retry.getResponse().getContentAsString()).get("id").asText();
        assertThat(retryId).isEqualTo(firstId);

        // Changed payload with same Idempotency-Key -> 409 Conflict
        mockMvc.perform(post("/api/support-cases")
                        .header(HttpHeaders.AUTHORIZATION, TOKEN_A)
                        .header("Idempotency-Key", "dup-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"investigationId\":\"" + investigationId + "\",\"notes\":\"Changed note\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void concurrentDuplicateRequests_createSingleCaseAndReturnSameId() throws Exception {
        UUID investigationId = createInvestigation(TOKEN_A, "1001001", "PAY-MISSING-99");
        String body = "{\"investigationId\":\"" + investigationId + "\",\"notes\":\"Concurrent check\"}";

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        Callable<String> task = () -> {
            ready.countDown();
            start.await();
            MvcResult res = mockMvc.perform(post("/api/support-cases")
                            .header(HttpHeaders.AUTHORIZATION, TOKEN_A)
                            .header("Idempotency-Key", "concurrent-key-1")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated())
                    .andReturn();
            return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
        };

        Future<String> f1 = pool.submit(task);
        Future<String> f2 = pool.submit(task);
        ready.await();
        start.countDown();

        List<String> ids = new ArrayList<>();
        ids.add(f1.get());
        ids.add(f2.get());
        pool.shutdown();

        assertThat(ids.get(0)).isEqualTo(ids.get(1));
        assertThat(supportCaseRepository.count()).isEqualTo(1);
    }

    @Test
    void notificationFailure_doesNotFailCaseCreation() throws Exception {
        UUID investigationId = createInvestigation(TOKEN_A, "1001001", "PAY-APPLIED-NOTOKEN");
        doThrow(new RuntimeException("Notification transport failed"))
                .when(notificationService).notifyCaseCreated(any());

        mockMvc.perform(post("/api/support-cases")
                        .header(HttpHeaders.AUTHORIZATION, TOKEN_A)
                        .header("Idempotency-Key", "notify-fail-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"investigationId\":\"" + investigationId + "\",\"notes\":\"Notify error test\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.notificationStatus").value("FAILED"))
                .andExpect(jsonPath("$.status").value("OPEN"));

        assertThat(supportCaseRepository.count()).isEqualTo(1);
    }

    private UUID createInvestigation(String bearerToken, String accountNumber, String paymentRef) throws Exception {
        String payload = objectMapper.writeValueAsString(new InvestigatePaymentRequest(accountNumber, paymentRef));
        MvcResult result = mockMvc.perform(post("/api/payment-investigations")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(json.get("id").asText());
    }

    private UUID createCase(String bearerToken, UUID investigationId, String key, String notes) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/support-cases")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"investigationId\":\"" + investigationId + "\",\"notes\":\"" + notes + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(json.get("id").asText());
    }
}
