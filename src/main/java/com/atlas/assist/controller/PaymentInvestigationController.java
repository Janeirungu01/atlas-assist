package com.atlas.assist.controller;

import com.atlas.assist.dtos.InvestigatePaymentRequest;
import com.atlas.assist.dtos.InvestigationResponse;
import com.atlas.assist.service.PaymentInvestigationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payment-investigations")
@RequiredArgsConstructor
@Tag(name = "Payment Investigations", description = "Investigate mock payments and determine support case eligibility")
public class PaymentInvestigationController {

    private final PaymentInvestigationService paymentInvestigationService;

    @PostMapping
    @Operation(summary = "Investigate an account's payment reference")
    public ResponseEntity<InvestigationResponse> investigate(
            @Valid @RequestBody InvestigatePaymentRequest request) {
        InvestigationResponse response = paymentInvestigationService.investigate(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}