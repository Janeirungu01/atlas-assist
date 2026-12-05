package com.atlas.assist.service.Impl;

import com.atlas.assist.dtos.CreateSupportCaseRequest;
import com.atlas.assist.dtos.SupportCaseResponse;
import com.atlas.assist.exception.ConflictException;
import com.atlas.assist.exception.IneligibleCaseException;
import com.atlas.assist.exception.ResourceNotFoundException;
import com.atlas.assist.model.CaseStatus;
import com.atlas.assist.model.CaseType;
import com.atlas.assist.model.NotificationStatus;
import com.atlas.assist.model.PaymentInvestigation;
import com.atlas.assist.model.SupportCase;
import com.atlas.assist.repository.PaymentInvestigationRepository;
import com.atlas.assist.repository.SupportCaseRepository;
import com.atlas.assist.security.SecurityUtils;
import com.atlas.assist.service.NotificationService;
import com.atlas.assist.service.SupportCaseService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class SupportCaseServiceImpl implements SupportCaseService {

    private final SupportCaseRepository supportCaseRepository;
    private final PaymentInvestigationRepository investigationRepository;
    private final NotificationService notificationService;
    private final TransactionTemplate transactionTemplate;

    @Override
    public SupportCaseResponse createCase(CreateSupportCaseRequest request, String idempotencyKey) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String normalizedKey = idempotencyKey == null ? "" : idempotencyKey.trim();
        if (normalizedKey.isEmpty()) {
            throw new IllegalArgumentException("Idempotency-Key header is required");
        }

        String normalizedNotes = normalizeNotes(request.notes());
        String requestHash = hashPayload(request.investigationId(), normalizedNotes);

        CreationResult result;
        try {
            result = transactionTemplate.execute(status ->
                    findOrCreateCase(tenantId, request.investigationId(), normalizedNotes, normalizedKey, requestHash));
        } catch (DataIntegrityViolationException ex) {
            return resolveConcurrentConflict(tenantId, request.investigationId(), normalizedKey, requestHash);
        }

        SupportCase supportCase = result.supportCase();
        if (!result.newlyCreated()) {
            return SupportCaseResponse.from(supportCase);
        }

        // Dispatch notification after the case transaction has committed so failure never rolls back the case.
        try {
            notificationService.notifyCaseCreated(supportCase);
            supportCase.setNotificationStatus(NotificationStatus.SENT);
        } catch (Exception ex) {
            log.warn("Notification dispatch failed for supportCaseId={}, tenantId={}: {}",
                    supportCase.getId(), tenantId, ex.getMessage());
            supportCase.setNotificationStatus(NotificationStatus.FAILED);
        }

        SupportCase updated = supportCaseRepository.save(supportCase);
        return SupportCaseResponse.from(updated);
    }

    @Override
    @Transactional(readOnly = true)
    public SupportCaseResponse getCase(UUID id) {
        UUID tenantId = SecurityUtils.currentTenantId();
        SupportCase supportCase = supportCaseRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Support case not found: " + id));
        return SupportCaseResponse.from(supportCase);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<SupportCaseResponse> listCases(Pageable pageable) {
        UUID tenantId = SecurityUtils.currentTenantId();
        return supportCaseRepository.findAllByTenantId(tenantId, pageable)
                .map(SupportCaseResponse::from);
    }

    private CreationResult findOrCreateCase(
            UUID tenantId,
            UUID investigationId,
            String normalizedNotes,
            String idempotencyKey,
            String requestHash) {

        Optional<SupportCase> existingByKey =
                supportCaseRepository.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey);
        if (existingByKey.isPresent()) {
            SupportCase existing = existingByKey.get();
            if (!existing.getRequestHash().equals(requestHash)) {
                throw new ConflictException("Idempotency-Key was already used with a different request payload");
            }
            return new CreationResult(existing, false);
        }

        PaymentInvestigation investigation = investigationRepository.findByIdAndTenantId(investigationId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Investigation not found: " + investigationId));

        if (!investigation.isCaseEligible() || investigation.getEligibleCaseType() == null) {
            throw new IneligibleCaseException(
                    "Investigation outcome " + investigation.getOutcome() + " is not eligible for a support case");
        }

        if (supportCaseRepository.findByTenantIdAndInvestigationId(tenantId, investigationId).isPresent()) {
            throw new ConflictException("A support case already exists for investigation: " + investigationId);
        }

        CaseType caseType = investigation.getEligibleCaseType();
        SupportCase newCase = new SupportCase();
        newCase.setId(UUID.randomUUID());
        newCase.setTenantId(tenantId);
        newCase.setInvestigationId(investigationId);
        newCase.setCaseType(caseType);
        newCase.setStatus(CaseStatus.OPEN);
        newCase.setNotes(normalizedNotes.isEmpty() ? null : normalizedNotes);
        newCase.setIdempotencyKey(idempotencyKey);
        newCase.setRequestHash(requestHash);
        newCase.setNotificationStatus(NotificationStatus.PENDING);

        SupportCase saved = supportCaseRepository.saveAndFlush(newCase);
        log.info("Created supportCaseId={}, investigationId={}, caseType={}",
                saved.getId(), investigationId, caseType);
        return new CreationResult(saved, true);
    }

    private SupportCaseResponse resolveConcurrentConflict(
            UUID tenantId,
            UUID investigationId,
            String idempotencyKey,
            String requestHash) {

        Optional<SupportCase> existingByKey =
                supportCaseRepository.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey);
        if (existingByKey.isPresent()) {
            SupportCase existing = existingByKey.get();
            if (existing.getRequestHash().equals(requestHash)) {
                return SupportCaseResponse.from(existing);
            }
            throw new ConflictException("Idempotency-Key was already used with a different request payload");
        }

        if (supportCaseRepository.findByTenantIdAndInvestigationId(tenantId, investigationId).isPresent()) {
            throw new ConflictException("A support case already exists for investigation: " + investigationId);
        }

        throw new ConflictException("Concurrent request conflict while creating support case");
    }

    private String normalizeNotes(String notes) {
        return notes == null ? "" : notes.trim();
    }

    private String hashPayload(UUID investigationId, String normalizedNotes) {
        String canonical = investigationId + "|" + normalizedNotes;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    private record CreationResult(SupportCase supportCase, boolean newlyCreated) {
    }
}