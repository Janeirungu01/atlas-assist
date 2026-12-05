package com.atlas.assist.repository;

import com.atlas.assist.model.PaymentInvestigation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PaymentInvestigationRepository extends JpaRepository<PaymentInvestigation, UUID> {
    Optional<PaymentInvestigation> findByIdAndTenantId(UUID id, UUID tenantId);
}
