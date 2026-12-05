package com.atlas.assist.dtos;

import com.atlas.assist.model.CaseStatus;
import com.atlas.assist.model.CaseType;
import com.atlas.assist.model.NotificationStatus;
import com.atlas.assist.model.SupportCase;

import java.time.Instant;
import java.util.UUID;

public record SupportCaseResponse(
        UUID id,
        UUID investigationId,
        CaseType caseType,
        CaseStatus status,
        String notes,
        NotificationStatus notificationStatus,
        Instant createdAt) {

    public static SupportCaseResponse from(SupportCase supportCase) {
        return new SupportCaseResponse(
                supportCase.getId(),
                supportCase.getInvestigationId(),
                supportCase.getCaseType(),
                supportCase.getStatus(),
                supportCase.getNotes(),
                supportCase.getNotificationStatus(),
                supportCase.getCreatedAt()
        );
    }
}