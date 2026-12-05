package com.atlas.assist.service;

import com.atlas.assist.dtos.InvestigatePaymentRequest;
import com.atlas.assist.dtos.InvestigationResponse;

public interface PaymentInvestigationService {
    InvestigationResponse investigate(InvestigatePaymentRequest request);
}
