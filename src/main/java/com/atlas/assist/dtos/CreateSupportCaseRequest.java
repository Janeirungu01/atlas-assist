package com.atlas.assist.dtos;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateSupportCaseRequest(
        @NotNull(message = "investigationId is required")
        UUID investigationId,

        @Size(max = 1000, message = "notes must not exceed 1000 characters")
        String notes) {
}