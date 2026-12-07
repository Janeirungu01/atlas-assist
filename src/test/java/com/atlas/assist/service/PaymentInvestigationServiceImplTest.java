package com.atlas.assist.service;

import com.atlas.assist.dtos.InvestigatePaymentRequest;
import com.atlas.assist.dtos.InvestigationResponse;
import com.atlas.assist.exception.ResourceNotFoundException;
import com.atlas.assist.model.Account;
import com.atlas.assist.model.CaseType;
import com.atlas.assist.model.InvestigationOutcome;
import com.atlas.assist.model.PaymentInvestigation;
import com.atlas.assist.provider.MockPaymentProviderClient;
import com.atlas.assist.provider.MockPaymentProviderClient.ProviderPaymentResult;
import com.atlas.assist.provider.MockPaymentProviderClient.ProviderStatus;
import com.atlas.assist.repository.AccountRepository;
import com.atlas.assist.repository.PaymentInvestigationRepository;
import com.atlas.assist.service.Impl.PaymentInvestigationServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentInvestigationServiceImplTest {

    private static final UUID TENANT_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID ACCOUNT_ID = UUID.fromString("a1000000-0000-0000-0000-000000000001");

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private PaymentInvestigationRepository investigationRepository;
    @Mock
    private MockPaymentProviderClient providerClient;

    @InjectMocks
    private PaymentInvestigationServiceImpl service;

    @BeforeEach
    void setUpAuth() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(TENANT_ID, null, List.of()));
    }

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void appliedWithToken_returnsTokenAndIsNotCaseEligible() {
        stubAccount("1001001");
        when(providerClient.lookup(TENANT_ID, "1001001", "PAY-1"))
                .thenReturn(new ProviderPaymentResult(ProviderStatus.APPLIED, "TKN-123", new BigDecimal("1500.00"), "KES"));

        InvestigationResponse res = service.investigate(new InvestigatePaymentRequest("1001001", "PAY-1"));

        assertThat(res.outcome()).isEqualTo(InvestigationOutcome.APPLIED_TOKEN_AVAILABLE);
        assertThat(res.token()).isEqualTo("TKN-123");
        assertThat(res.caseEligible()).isFalse();
        assertThat(res.eligibleCaseType()).isNull();
    }

    @Test
    void appliedWithoutToken_allowsReviewCase() {
        stubAccount("1001001");
        when(providerClient.lookup(TENANT_ID, "1001001", "PAY-2"))
                .thenReturn(new ProviderPaymentResult(ProviderStatus.APPLIED, null, new BigDecimal("2300.00"), "KES"));

        InvestigationResponse res = service.investigate(new InvestigatePaymentRequest("1001001", "PAY-2"));

        assertThat(res.outcome()).isEqualTo(InvestigationOutcome.APPLIED_TOKEN_MISSING);
        assertThat(res.token()).isNull();
        assertThat(res.caseEligible()).isTrue();
        assertThat(res.eligibleCaseType()).isEqualTo(CaseType.REVIEW);
    }

    @Test
    void pending_advisesWaitingAndIsNotCaseEligible() {
        stubAccount("1001001");
        when(providerClient.lookup(TENANT_ID, "1001001", "PAY-3"))
                .thenReturn(new ProviderPaymentResult(ProviderStatus.PENDING, null, new BigDecimal("800.00"), "KES"));

        InvestigationResponse res = service.investigate(new InvestigatePaymentRequest("1001001", "PAY-3"));

        assertThat(res.outcome()).isEqualTo(InvestigationOutcome.PENDING);
        assertThat(res.caseEligible()).isFalse();
        assertThat(res.eligibleCaseType()).isNull();
    }

    @Test
    void reversed_allowsReviewCaseWithNoToken() {
        stubAccount("1001001");
        when(providerClient.lookup(TENANT_ID, "1001001", "PAY-4"))
                .thenReturn(new ProviderPaymentResult(ProviderStatus.REVERSED, null, new BigDecimal("1200.00"), "KES"));

        InvestigationResponse res = service.investigate(new InvestigatePaymentRequest("1001001", "PAY-4"));

        assertThat(res.outcome()).isEqualTo(InvestigationOutcome.REVERSED);
        assertThat(res.token()).isNull();
        assertThat(res.caseEligible()).isTrue();
        assertThat(res.eligibleCaseType()).isEqualTo(CaseType.REVIEW);
    }

    @Test
    void notFound_allowsMissingPaymentCase() {
        stubAccount("1001001");
        when(providerClient.lookup(TENANT_ID, "1001001", "PAY-MISSING"))
                .thenReturn(new ProviderPaymentResult(ProviderStatus.NOT_FOUND, null, null, null));

        InvestigationResponse res = service.investigate(new InvestigatePaymentRequest("1001001", "PAY-MISSING"));

        assertThat(res.outcome()).isEqualTo(InvestigationOutcome.NOT_FOUND);
        assertThat(res.caseEligible()).isTrue();
        assertThat(res.eligibleCaseType()).isEqualTo(CaseType.MISSING_PAYMENT);
    }

    @Test
    void providerUnavailable_advisesRetryingAndNeverReportsMissing() {
        stubAccount("1001001");
        when(providerClient.lookup(TENANT_ID, "1001001", "PAY-UNAVAILABLE"))
                .thenReturn(new ProviderPaymentResult(ProviderStatus.UNAVAILABLE, null, null, null));

        InvestigationResponse res = service.investigate(new InvestigatePaymentRequest("1001001", "PAY-UNAVAILABLE"));

        assertThat(res.outcome()).isEqualTo(InvestigationOutcome.PROVIDER_UNAVAILABLE);
        assertThat(res.caseEligible()).isFalse();
        assertThat(res.eligibleCaseType()).isNull();
        assertThat(res.advice()).containsIgnoringCase("retrying");
    }

    @Test
    void unknownOrOtherTenantAccount_throwsNotFound() {
        when(accountRepository.findByTenantIdAndAccountNumber(TENANT_ID, "2001001"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.investigate(new InvestigatePaymentRequest("2001001", "PAY-1")))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(providerClient, investigationRepository);
    }

    private void stubAccount(String accountNumber) {
        Account account = new Account();
        account.setId(ACCOUNT_ID);
        account.setTenantId(TENANT_ID);
        account.setAccountNumber(accountNumber);
        when(accountRepository.findByTenantIdAndAccountNumber(TENANT_ID, accountNumber))
                .thenReturn(Optional.of(account));
        when(investigationRepository.save(any(PaymentInvestigation.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }
}