package com.atlas.assist.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record InvestigatePaymentRequest(
        @NotBlank(message = "accountNumber is required")
        @Size(max = 20, message = "accountNumber must not exceed 20 characters")
        String accountNumber,

        @NotBlank(message = "paymentReference is required")
        @Size(max = 60, message = "paymentReference must not exceed 60 characters")
        String paymentReference) {
}