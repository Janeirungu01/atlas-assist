package com.atlas.assist.service.Impl;

import com.atlas.assist.dtos.InvestigatePaymentRequest;
import com.atlas.assist.dtos.InvestigationResponse;
import com.atlas.assist.exception.ResourceNotFoundException;
import com.atlas.assist.model.Account;
import com.atlas.assist.model.InvestigationOutcome;
import com.atlas.assist.model.PaymentInvestigation;
import com.atlas.assist.provider.MockPaymentProviderClient;
import com.atlas.assist.provider.MockPaymentProviderClient.ProviderPaymentResult;
import com.atlas.assist.repository.AccountRepository;
import com.atlas.assist.repository.PaymentInvestigationRepository;
import com.atlas.assist.security.SecurityUtils;
import com.atlas.assist.service.PaymentInvestigationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentInvestigationServiceImpl implements PaymentInvestigationService {

    private final AccountRepository accountRepository;
    private final PaymentInvestigationRepository investigationRepository;
    private final MockPaymentProviderClient providerClient;

    @Override
    @Transactional
    public InvestigationResponse investigate(InvestigatePaymentRequest request) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String accountNumber = request.accountNumber().trim();
        String paymentReference = request.paymentReference().trim();

        Account account = accountRepository.findByTenantIdAndAccountNumber(tenantId, accountNumber)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + accountNumber));

        ProviderPaymentResult result = providerClient.lookup(tenantId, account.getAccountNumber(), paymentReference);
        OutcomeDecision decision = mapOutcome(result);

        PaymentInvestigation investigation = new PaymentInvestigation();
        investigation.setId(UUID.randomUUID());
        investigation.setTenantId(tenantId);
        investigation.setAccountId(account.getId());
        investigation.setPaymentReference(paymentReference);
        investigation.setOutcome(decision.outcome());
        investigation.setToken(decision.token());
        investigation.setAdvice(decision.outcome().getGuidance());
        investigation.setCaseEligible(decision.outcome().isCaseEligible());
        investigation.setEligibleCaseType(decision.outcome().getEligibleCaseType().orElse(null));

        PaymentInvestigation saved = investigationRepository.save(investigation);
        log.info("Completed payment investigationId={}, accountId={}, outcome={}, caseEligible={}",
                saved.getId(), account.getId(), saved.getOutcome(), saved.isCaseEligible());

        return InvestigationResponse.from(saved, account.getAccountNumber());
    }

    private OutcomeDecision mapOutcome(ProviderPaymentResult result) {
        return switch (result.status()) {
            case APPLIED -> {
                if (result.token() != null && !result.token().isBlank()) {
                    yield new OutcomeDecision(InvestigationOutcome.APPLIED_TOKEN_AVAILABLE, result.token());
                }
                yield new OutcomeDecision(InvestigationOutcome.APPLIED_TOKEN_MISSING, null);
            }
            case PENDING -> new OutcomeDecision(InvestigationOutcome.PENDING, null);
            case REVERSED -> new OutcomeDecision(InvestigationOutcome.REVERSED, null);
            case NOT_FOUND -> new OutcomeDecision(InvestigationOutcome.NOT_FOUND, null);
            case UNAVAILABLE -> new OutcomeDecision(InvestigationOutcome.PROVIDER_UNAVAILABLE, null);
        };
    }

    private record OutcomeDecision(InvestigationOutcome outcome, String token) {
    }
}
