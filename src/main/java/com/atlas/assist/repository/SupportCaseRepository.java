package com.atlas.assist.repository;

import com.atlas.assist.model.SupportCase;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SupportCaseRepository extends JpaRepository<SupportCase, UUID> {
    Optional<SupportCase> findByIdAndTenantId(UUID id, UUID tenantId);

    Page<SupportCase> findAllByTenantId(UUID tenantId, Pageable pageable);

    Optional<SupportCase> findByTenantIdAndIdempotencyKey(UUID tenantId, String idempotencyKey);

    Optional<SupportCase> findByTenantIdAndInvestigationId(UUID tenantId, UUID investigationId);
}
