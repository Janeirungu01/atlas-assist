package com.atlas.assist.service;

import com.atlas.assist.dtos.CreateSupportCaseRequest;
import com.atlas.assist.dtos.SupportCaseResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface SupportCaseService {
    SupportCaseResponse createCase(CreateSupportCaseRequest request, String idempotencyKey);

    SupportCaseResponse getCase(UUID id);

    Page<SupportCaseResponse> listCases(Pageable pageable);
}
