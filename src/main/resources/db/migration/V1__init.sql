CREATE TABLE tenants (
                         id   UUID PRIMARY KEY,
                         code VARCHAR(50)  NOT NULL UNIQUE,
                         name VARCHAR(200) NOT NULL
);

CREATE TABLE accounts (
                          id             UUID PRIMARY KEY,
                          tenant_id      UUID         NOT NULL REFERENCES tenants (id),
                          account_number VARCHAR(20)  NOT NULL,
                          customer_name  VARCHAR(200) NOT NULL,
                          status         VARCHAR(20)  NOT NULL,
                          created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
                          CONSTRAINT uq_accounts_tenant_number UNIQUE (tenant_id, account_number)
);

CREATE TABLE mock_payments (
                               id             UUID PRIMARY KEY,
                               tenant_id      UUID          NOT NULL REFERENCES tenants (id),
                               account_number VARCHAR(20)   NOT NULL,
                               reference      VARCHAR(60)   NOT NULL,
                               status         VARCHAR(20)   NOT NULL CHECK (status IN ('APPLIED', 'PENDING', 'REVERSED')),
                               amount         NUMERIC(12,2) NOT NULL,
                               currency       CHAR(3)       NOT NULL DEFAULT 'KES',
                               token          VARCHAR(60),
                               CONSTRAINT uq_mock_payment UNIQUE (tenant_id, account_number, reference),
                               CONSTRAINT ck_token_only_if_applied CHECK (status = 'APPLIED' OR token IS NULL)
);

CREATE TABLE payment_investigations (
                                        id                 UUID PRIMARY KEY,
                                        tenant_id          UUID         NOT NULL REFERENCES tenants (id),
                                        account_id         UUID         NOT NULL REFERENCES accounts (id),
                                        payment_reference  VARCHAR(60)  NOT NULL,
                                        outcome            VARCHAR(40)  NOT NULL CHECK (outcome IN (
                                                                                                    'APPLIED_TOKEN_AVAILABLE', 'APPLIED_TOKEN_MISSING', 'PENDING',
                                                                                                    'REVERSED', 'NOT_FOUND', 'PROVIDER_UNAVAILABLE')),
                                        token              VARCHAR(60),
                                        advice             VARCHAR(500) NOT NULL,
                                        case_eligible      BOOLEAN      NOT NULL,
                                        eligible_case_type VARCHAR(30),
                                        created_at         TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_investigations_tenant ON payment_investigations (tenant_id, created_at DESC);

CREATE TABLE support_cases (
                               id                  UUID PRIMARY KEY,
                               tenant_id           UUID         NOT NULL REFERENCES tenants (id),
                               investigation_id    UUID         NOT NULL UNIQUE REFERENCES payment_investigations (id),
                               case_type           VARCHAR(30)  NOT NULL CHECK (case_type IN ('REVIEW', 'MISSING_PAYMENT')),
                               status              VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
                               notes               VARCHAR(1000),
                               idempotency_key     VARCHAR(100) NOT NULL,
                               request_hash        CHAR(64)     NOT NULL,
                               notification_status VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
                               created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
                               CONSTRAINT uq_case_idempotency UNIQUE (tenant_id, idempotency_key)
);
CREATE INDEX idx_cases_tenant_created ON support_cases (tenant_id, created_at DESC);