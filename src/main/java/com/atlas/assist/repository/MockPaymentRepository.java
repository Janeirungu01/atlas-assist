package com.atlas.assist.repository;

import com.atlas.assist.model.MockPayment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface MockPaymentRepository extends JpaRepository<MockPayment, UUID> {
    Optional<MockPayment> findByTenantIdAndAccountNumberAndReference(
            UUID tenantId,
            String accountNumber,
            String reference);
}
