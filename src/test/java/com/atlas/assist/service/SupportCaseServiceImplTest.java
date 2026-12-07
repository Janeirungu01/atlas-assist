package com.atlas.assist.service;

import com.atlas.assist.dtos.CreateSupportCaseRequest;
import com.atlas.assist.dtos.SupportCaseResponse;
import com.atlas.assist.exception.ConflictException;
import com.atlas.assist.exception.IneligibleCaseException;
import com.atlas.assist.model.CaseType;
import com.atlas.assist.model.InvestigationOutcome;
import com.atlas.assist.model.NotificationStatus;
import com.atlas.assist.model.PaymentInvestigation;
import com.atlas.assist.model.SupportCase;
import com.atlas.assist.repository.PaymentInvestigationRepository;
import com.atlas.assist.repository.SupportCaseRepository;
import com.atlas.assist.service.Impl.SupportCaseServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SupportCaseServiceImplTest {

    private static final UUID TENANT_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Mock
    private SupportCaseRepository supportCaseRepository;
    @Mock
    private PaymentInvestigationRepository investigationRepository;
    @Mock
    private NotificationService notificationService;
    @Mock
    private TransactionTemplate transactionTemplate;

    @InjectMocks
    private SupportCaseServiceImpl service;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(TENANT_ID, null, List.of()));
        lenient().when(transactionTemplate.execute(any()))
                .thenAnswer(inv -> inv.<TransactionCallback<?>>getArgument(0).doInTransaction(null));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void ineligibleInvestigation_throwsIneligibleCaseException() {
        UUID invId = UUID.randomUUID();
        PaymentInvestigation investigation = buildInvestigation(invId, InvestigationOutcome.PENDING, false, null);

        when(supportCaseRepository.findByTenantIdAndIdempotencyKey(TENANT_ID, "k1")).thenReturn(Optional.empty());
        when(investigationRepository.findByIdAndTenantId(invId, TENANT_ID)).thenReturn(Optional.of(investigation));

        assertThatThrownBy(() -> service.createCase(new CreateSupportCaseRequest(invId, "note"), "k1"))
                .isInstanceOf(IneligibleCaseException.class);
    }

    @Test
    void idempotentReplayWithSamePayload_returnsExistingCaseWithoutReNotifying() throws Exception {
        UUID invId = UUID.randomUUID();
        UUID caseId = UUID.randomUUID();
        SupportCase existing = new SupportCase();
        existing.setId(caseId);
        existing.setTenantId(TENANT_ID);
        existing.setInvestigationId(invId);
        existing.setCaseType(CaseType.REVIEW);
        existing.setNotes("same note");
        existing.setNotificationStatus(NotificationStatus.SENT);
        existing.setRequestHash(sha256(invId + "|same note"));

        when(supportCaseRepository.findByTenantIdAndIdempotencyKey(TENANT_ID, "k1"))
                .thenReturn(Optional.of(existing));

        SupportCaseResponse response = service.createCase(new CreateSupportCaseRequest(invId, "same note"), "k1");

        assertThat(response.id()).isEqualTo(caseId);
        verify(notificationService, never()).notifyCaseCreated(any());
    }

    @Test
    void reusedIdempotencyKeyWithDifferentPayload_throwsConflict() throws Exception {
        UUID invId = UUID.randomUUID();
        SupportCase existing = new SupportCase();
        existing.setRequestHash(sha256(invId + "|original note"));

        when(supportCaseRepository.findByTenantIdAndIdempotencyKey(TENANT_ID, "k1"))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.createCase(new CreateSupportCaseRequest(invId, "changed note"), "k1"))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void notificationFailure_stillPersistsCaseWithFailedStatus() {
        UUID invId = UUID.randomUUID();
        PaymentInvestigation investigation = buildInvestigation(invId, InvestigationOutcome.NOT_FOUND, true, CaseType.MISSING_PAYMENT);

        when(supportCaseRepository.findByTenantIdAndIdempotencyKey(TENANT_ID, "k-fail")).thenReturn(Optional.empty());
        when(investigationRepository.findByIdAndTenantId(invId, TENANT_ID)).thenReturn(Optional.of(investigation));
        when(supportCaseRepository.findByTenantIdAndInvestigationId(TENANT_ID, invId)).thenReturn(Optional.empty());
        when(supportCaseRepository.saveAndFlush(any(SupportCase.class))).thenAnswer(inv -> inv.getArgument(0));
        when(supportCaseRepository.save(any(SupportCase.class))).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new RuntimeException("Notification service down")).when(notificationService).notifyCaseCreated(any());

        SupportCaseResponse response = service.createCase(new CreateSupportCaseRequest(invId, "missing"), "k-fail");

        assertThat(response.caseType()).isEqualTo(CaseType.MISSING_PAYMENT);
        assertThat(response.notificationStatus()).isEqualTo(NotificationStatus.FAILED);
    }

    private PaymentInvestigation buildInvestigation(
            UUID id, InvestigationOutcome outcome, boolean eligible, CaseType caseType) {
        PaymentInvestigation inv = new PaymentInvestigation();
        inv.setId(id);
        inv.setTenantId(TENANT_ID);
        inv.setOutcome(outcome);
        inv.setCaseEligible(eligible);
        inv.setEligibleCaseType(caseType);
        return inv;
    }

    private String sha256(String input) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }
}