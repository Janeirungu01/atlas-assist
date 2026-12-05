package com.atlas.assist.dtos;

import com.atlas.assist.model.Account;
import com.atlas.assist.model.AccountStatus;

import java.time.Instant;
import java.util.UUID;

public record AccountResponse(
        UUID id,
        String accountNumber,
        String customerName,
        AccountStatus status,
        Instant createdAt) {

    public static AccountResponse from(Account account) {
        return new AccountResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getCustomerName(),
                account.getStatus(),
                account.getCreatedAt()
        );
    }
}