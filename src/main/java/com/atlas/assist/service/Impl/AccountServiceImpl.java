package com.atlas.assist.service.Impl;

import com.atlas.assist.dtos.AccountResponse;
import com.atlas.assist.exception.ResourceNotFoundException;
import com.atlas.assist.model.Account;
import com.atlas.assist.repository.AccountRepository;
import com.atlas.assist.security.SecurityUtils;
import com.atlas.assist.service.AccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AccountServiceImpl implements AccountService {

    private final AccountRepository accountRepository;

    @Override
    @Transactional(readOnly = true)
    public AccountResponse getAccount(String accountNumber) {
        UUID tenantId = SecurityUtils.currentTenantId();
        String normalized = accountNumber == null ? "" : accountNumber.trim();
        Account account = accountRepository.findByTenantIdAndAccountNumber(tenantId, normalized)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + normalized));
        return AccountResponse.from(account);
    }
}