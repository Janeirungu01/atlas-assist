# Atlas Assist — Payment Investigation & Support Microservice

A multi-tenant **Java 21 / Spring Boot 3.2.3** microservice for investigating customer payments against a deterministic mock provider and creating idempotent support cases, backed by **PostgreSQL 17** and **Flyway**.

## Tech Stack

- **Java 21**, **Spring Boot 3.2.3** (Spring Web, Spring Data JPA, Spring Security, Jakarta Validation)
- **PostgreSQL 17** & **Flyway** (`V1__init.sql`, `V2__seed_sample_data.sql`)
- **Springdoc OpenAPI / Swagger UI** (`2.3.0`)
- **Docker Compose**, **JUnit 5**, **Mockito**, **MockMvc**

---

## Prerequisites & Running Locally

### 1. Start PostgreSQL 17
From the `atlas-assist` directory:

```bash
docker compose up -d
```

PostgreSQL starts on `localhost:5433` with database `atlas_assist` (credentials configured in `.env` and `docker-compose.yml`).

### 2. Run the Application

```bash
mvn spring-boot:run
```

The service listens on `http://localhost:8080`. Flyway automatically runs migrations and seeds sample tenants, accounts, and mock payments on startup.

### 3. Run Tests

Ensure PostgreSQL is running (`docker compose up -d`), then run:

```bash
mvn test
```

### Environment Variables

Settings in `src/main/resources/application.yml` load `.env` automatically and support the following overrides:

| Variable | Default / `.env` Value | Description |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5433/atlas_assist` | PostgreSQL JDBC URL |
| `DB_USERNAME` | `atlas` | Database username |
| `DB_PASSWORD` | `atlas` | Database password |
| `SERVER_PORT` | `8080` | HTTP server port |
| `SPRINGDOC_ENABLED` | `true` | Enable/disable OpenAPI & Swagger UI |
| `ATLAS_TOKEN_TENANT_A` | `atlas-alpha-demo-token` | Bearer token for Tenant A |
| `ATLAS_TOKEN_TENANT_B` | `atlas-beta-demo-token` | Bearer token for Tenant B |

---

## Swagger UI

- **Swagger UI:** `http://localhost:8080/swagger-ui.html`
- **OpenAPI JSON:** `http://localhost:8080/v3/api-docs`

In Swagger UI, click **Authorize** and paste one of the demo tokens below (do not include `Bearer `; Swagger adds it automatically).

---

## Demo Bearer Tokens & Seeded Data

### Predefined Tenant Tokens

| Tenant | Tenant ID | Bearer Token | Seeded Accounts |
|---|---|---|---|
| **Tenant A** | `11111111-1111-1111-1111-111111111111` | `atlas-alpha-demo-token` | `1001001` (Jane Mwangi), `1001002` (Brian Kamau) |
| **Tenant B** | `22222222-2222-2222-2222-222222222222` | `atlas-beta-demo-token` | `2001001` (Peter Otieno) |

### Seeded Mock Payment References

| Payment Reference | Tenant | Account | Outcome | Token | Case Eligible | Case Type |
|---|---|---|---|---|---|---|
| `PAY-APPLIED-OK` | Tenant A / B | `1001001` / `2001001` | `APPLIED_TOKEN_AVAILABLE` | Returned | No | — |
| `PAY-APPLIED-NOTOKEN` | Tenant A | `1001001` | `APPLIED_TOKEN_MISSING` | `null` | Yes | `REVIEW` |
| `PAY-PENDING-01` | Tenant A | `1001001` | `PENDING` | `null` | No | — |
| `PAY-REVERSED-01` | Tenant A / B | `1001001` / `2001001` | `REVERSED` | `null` | Yes | `REVIEW` |
| *(any unseeded ref, e.g. `PAY-MISSING-99`)* | Any | Valid account | `NOT_FOUND` | `null` | Yes | `MISSING_PAYMENT` |
| `PAY-UNAVAILABLE` *(or `PAY-ERR-*`)* | Any | Valid account | `PROVIDER_UNAVAILABLE` | `null` | No | — |

---

## Sample API Requests

*(On Windows PowerShell, use `curl.exe` instead of `curl`.)*

### 1. Find Customer Account
```bash
curl.exe -s -H "Authorization: Bearer atlas-alpha-demo-token" \
  http://localhost:8080/api/accounts/1001001
```
Trying Tenant B's account (`2001001`) with Tenant A's token returns `404 Not Found`.

### 2. Investigate a Payment
```bash
curl.exe -s -X POST http://localhost:8080/api/payment-investigations \
  -H "Authorization: Bearer atlas-alpha-demo-token" \
  -H "Content-Type: application/json" \
  -d '{"accountNumber":"1001001","paymentReference":"PAY-APPLIED-NOTOKEN"}'
```

### 3. Create Support Case (Idempotent)
```bash
curl.exe -s -X POST http://localhost:8080/api/support-cases \
  -H "Authorization: Bearer atlas-alpha-demo-token" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: req-001" \
  -d '{"investigationId":"<INVESTIGATION_UUID>","notes":"Customer paid but no token received"}'
```
- Retrying with the same `Idempotency-Key` and identical payload returns the same support case.
- Reusing the same `Idempotency-Key` with a different payload returns `409 Conflict`.
- Attempting to create a case from an ineligible outcome (`APPLIED_TOKEN_AVAILABLE`, `PENDING`, `PROVIDER_UNAVAILABLE`) returns `422 Unprocessable Entity`.

### 4. Retrieve Support Case by ID
```bash
curl.exe -s -H "Authorization: Bearer atlas-alpha-demo-token" \
  http://localhost:8080/api/support-cases/<CASE_UUID>
```

### 5. List Support Cases (Paginated)
```bash
curl.exe -s -H "Authorization: Bearer atlas-alpha-demo-token" \
  "http://localhost:8080/api/support-cases?page=0&size=20&sort=createdAt,desc"
```

---

## Project Layout

```text
com.atlas.assist
├── AtlasAssistApplication.java
├── config/         OpenApiConfig
├── controller/     AccountController, PaymentInvestigationController, SupportCaseController
├── dtos/           Validated Java record request/response DTOs
├── exception/      GlobalExceptionHandler (ProblemDetail) and domain exceptions
├── model/          JPA entities and domain enums
├── provider/       MockPaymentProviderClient
├── repository/     Tenant-scoped Spring Data JPA repositories
├── security/       SecurityConfig, TokenAuthFilter, TenantTokensProperties, SecurityUtils
└── service/        Service interfaces and Impl/ implementations
```

---

## Architecture & Tradeoffs

- **Tenant Isolation**: Every bearer token resolves to a tenant `UUID` stored as the Spring Security principal (`SecurityUtils.currentTenantId()`), and every repository query filters explicitly by `tenantId`. Cross-tenant resource lookups return `404` rather than `403` to avoid leaking resource existence.
- **Static Bearer Tokens vs. JWT/OAuth2**: Predefined tokens bound from configuration keep local testing deterministic without an external IdP, using constant-time comparison (`MessageDigest.isEqual`) in `TokenAuthFilter`. Swapping to JWT/OAuth2 resource server later only requires replacing the filter.
- **Idempotency & Concurrency**: Support case creation enforces `(tenant_id, idempotency_key)` uniqueness and unique `investigation_id` at the PostgreSQL level, paired with a canonical SHA-256 `request_hash` (`CHAR(64)`). `SupportCaseServiceImpl` uses `TransactionTemplate` so concurrent `DataIntegrityViolationException` races can be resolved in a clean post-rollback read.
- **Notification Failure Handling**: Notifications run *after* the support case transaction commits. If notification delivery throws an exception, the case remains persisted and `notificationStatus` is recorded as `FAILED` instead of rolling back the support case. In production, this would be evolved into a transactional outbox + async worker with retries.
- **Safe Logging**: `TokenAuthFilter` attaches only `tenantId` to SLF4J MDC and never logs authorization headers, tokens, or credentials.

---

## AI Tool Usage

AI assistance was used during development for scaffolding boilerplate DTOs, reviewing Flyway/JPA schema alignment, structuring idempotency/concurrency handling in `SupportCaseServiceImpl`, and drafting test scenarios and documentation. All code, database constraints, and API behavior were reviewed and verified locally.
