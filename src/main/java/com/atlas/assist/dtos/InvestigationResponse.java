package com.atlas.assist.dtos;

import com.atlas.assist.model.CaseType;
import com.atlas.assist.model.InvestigationOutcome;
import com.atlas.assist.model.PaymentInvestigation;

import java.time.Instant;
import java.util.UUID;

public record InvestigationResponse(
        UUID id,
        UUID accountId,
        String accountNumber,
        String paymentReference,
        InvestigationOutcome outcome,
        String token,
        String advice,
        boolean caseEligible,
        CaseType eligibleCaseType,
        Instant createdAt) {

    public static InvestigationResponse from(PaymentInvestigation investigation, String accountNumber) {
        return new InvestigationResponse(
                investigation.getId(),
                investigation.getAccountId(),
                accountNumber,
                investigation.getPaymentReference(),
                investigation.getOutcome(),
                investigation.getToken(),
                investigation.getAdvice(),
                investigation.isCaseEligible(),
                investigation.getEligibleCaseType(),
                investigation.getCreatedAt()
        );
    }
}