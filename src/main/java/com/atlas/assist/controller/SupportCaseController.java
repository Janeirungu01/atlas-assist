package com.atlas.assist.controller;

import com.atlas.assist.dtos.CreateSupportCaseRequest;
import com.atlas.assist.dtos.SupportCaseResponse;
import com.atlas.assist.service.SupportCaseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/support-cases")
@RequiredArgsConstructor
@Tag(name = "Support cases", description = "Create and retrieve tenant-scoped support cases")
public class SupportCaseController {

    private final SupportCaseService supportCaseService;

    @PostMapping
    @Operation(summary = "Create a support case from an eligible investigation")
    public ResponseEntity<SupportCaseResponse> createCase(
            @RequestHeader("Idempotency-Key")
            @NotBlank(message = "Idempotency Key is required")
            @Size(max = 100 , message = "Idempotency-Key must not exceed 100 characters")
            String idempotencyKey,
            @Valid @RequestBody CreateSupportCaseRequest request) {
        SupportCaseResponse response = supportCaseService.createCase(request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Retrieve a support case by ID")
        public SupportCaseResponse getCase(@PathVariable UUID id) {
        return  supportCaseService.getCase(id);
        }

    @GetMapping
    @Operation(summary = "List support cases with pagination")
    public Page<SupportCaseResponse> listCases(
            @ParameterObject
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
         return supportCaseService.listCases(pageable);
    }
}
