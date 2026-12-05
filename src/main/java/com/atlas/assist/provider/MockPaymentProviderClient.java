package com.atlas.assist.provider;

import com.atlas.assist.model.MockPayment;
import com.atlas.assist.repository.MockPaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Deterministic mock payment provider backed by the mock_payments table.
 * References equal to "PAY-UNAVAILABLE" or prefixed with "PAY-ERR-" simulate provider outages.
 */
@Component
@RequiredArgsConstructor
public class MockPaymentProviderClient {

    private final MockPaymentRepository mockPaymentRepository;

    public enum ProviderStatus {
        APPLIED,
        PENDING,
        REVERSED,
        NOT_FOUND,
        UNAVAILABLE
    }

    public record ProviderPaymentResult(
            ProviderStatus status,
            String token,
            BigDecimal amount,
            String currency) {
    }

    @Transactional(readOnly = true)
    public ProviderPaymentResult lookup(UUID tenantId, String accountNumber, String paymentReference) {
        if (paymentReference != null) {
            String normalized = paymentReference.trim().toUpperCase();
            if ("PAY-UNAVAILABLE".equals(normalized) || normalized.startsWith("PAY-ERR-")) {
                return new ProviderPaymentResult(ProviderStatus.UNAVAILABLE, null, null, null);
            }
        }

        return mockPaymentRepository
                .findByTenantIdAndAccountNumberAndReference(tenantId, accountNumber, paymentReference)
                .map(this::toResult)
                .orElseGet(() -> new ProviderPaymentResult(ProviderStatus.NOT_FOUND, null, null, null));
    }

    private ProviderPaymentResult toResult(MockPayment payment) {
        ProviderStatus status = switch (payment.getStatus()) {
            case APPLIED -> ProviderStatus.APPLIED;
            case PENDING -> ProviderStatus.PENDING;
            case REVERSED -> ProviderStatus.REVERSED;
        };
        return new ProviderPaymentResult(status, payment.getToken(), payment.getAmount(), payment.getCurrency());
    }
}
