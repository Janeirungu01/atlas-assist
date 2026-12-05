package com.atlas.assist.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_investigations")
@Getter
@Setter
@NoArgsConstructor
public class PaymentInvestigation {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "payment_reference", nullable = false, length = 60)
    private String paymentReference;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, length = 40)
    private InvestigationOutcome outcome;

    @Column(name = "token", length = 60)
    private String token;

    @Column(name = "advice", nullable = false, length = 500)
    private String advice;

    @Column(name = "case_eligible", nullable = false)
    private boolean caseEligible;

    @Enumerated(EnumType.STRING)
    @Column(name = "eligible_case_type", length = 30)
    private CaseType eligibleCaseType;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void assignIdIfMissing() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }
}
