package com.atlas.assist.service;

import com.atlas.assist.dtos.AccountResponse;

public interface AccountService {
    AccountResponse getAccount(String accountNumber);
}
