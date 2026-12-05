package com.atlas.assist.repository;

import com.atlas.assist.model.Account;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface AccountRepository extends JpaRepository<Account, UUID> {
    Optional<Account> findByTenantIdAndAccountNumber(UUID tenantId, String accountNumber);
}
