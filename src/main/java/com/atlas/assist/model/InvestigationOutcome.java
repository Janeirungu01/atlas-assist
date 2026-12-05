package com.atlas.assist.model;

import java.util.Optional;

public enum InvestigationOutcome {
    APPLIED_TOKEN_AVAILABLE(false, null, "Payment applied. Return the existing token to the customer; no support case is needed."),
    APPLIED_TOKEN_MISSING(true, CaseType.REVIEW, "Payment applied, but token is missing. Create a review support case."),
    PENDING(false, null, "Payment is still pending. Advise the customer to wait; do not create a support case."),
    REVERSED(true, CaseType.REVIEW, "Payment was reversed. No token is available; create a review support case."),
    NOT_FOUND(true, CaseType.MISSING_PAYMENT, "Payment was not found. Create a missing-payment support case."),
    PROVIDER_UNAVAILABLE(false, null, "Payment provider is temporarily unavailable. Advise retrying later; do not report the payment as missing.");

    private final boolean caseEligible;
    private final CaseType eligibleCaseType;
    private final String guidance;

    InvestigationOutcome(boolean caseEligible, CaseType eligibleCaseType, String guidance) {
        this.caseEligible = caseEligible;
        this.eligibleCaseType = eligibleCaseType;
        this.guidance = guidance;
    }

    public boolean isCaseEligible() {
        return caseEligible;
    }

    public Optional<CaseType> getEligibleCaseType() {
        return Optional.ofNullable(eligibleCaseType);
    }

    public String getGuidance() {
        return guidance;
    }
}
