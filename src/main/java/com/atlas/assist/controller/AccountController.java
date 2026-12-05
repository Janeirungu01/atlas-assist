package com.atlas.assist.controller;

import com.atlas.assist.dtos.AccountResponse;
import com.atlas.assist.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/accounts")
@RequiredArgsConstructor
@Tag(name = "Accounts", description = "Tenant-scoped customer account lookup")
public class AccountController {

    private final AccountService accountService;

    @GetMapping("/{accountNumber}")
    @Operation(summary = "Find a customer account by account number")
    public AccountResponse getAccount(@PathVariable @NotBlank String accountNumber) {
        return accountService.getAccount(accountNumber);
    }
}