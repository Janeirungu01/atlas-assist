
# Atlas Assist - Payment Investigation & Support Microservice

A multi-tenant Java 21 / Spring Boot 3.2.3 microservice for investigating customer payments against a deterministic mock provider and creating idempotent support cases, backed by PostgreSQL 17 and Flyway.

## Tech Stack

- **Java:** 21
- **Spring Boot:** 3.2.3
- **Spring Framework:** Spring Web, Spring Data JPA, Spring Security
- **Validation:** Jakarta Validation
- **Database:** PostgreSQL 17
- **Database Migrations:** Flyway
- **API Documentation:** Springdoc OpenAPI / Swagger UI 2.3.0
- **Containerization:** Docker Compose
- **Testing:** JUnit 5, Mockito, MockMvc

## Prerequisites

Ensure you have the following installed:

- Java 21+
- Maven 3.8+
- Docker Desktop
- Git

## Running Locally

### 1. Start PostgreSQL 17

From the project root directory, run:

```bash
docker compose up -d
```

PostgreSQL starts on `localhost:5433` with database `atlas_assist`.

Database credentials are configured in `.env` and `docker-compose.yml`.

### 2. Run the Application

```bash
mvn spring-boot:run
```

The application will start at:

`http://localhost:8080`

Flyway automatically runs database migrations and seeds sample tenants, accounts, and mock payments on startup.

### 3. Run Tests

Ensure PostgreSQL is running:

```bash
docker compose up -d
```

Then execute:

```bash
mvn test
```

## Environment Variables

Settings in `src/main/resources/application.yml` load `.env` automatically and support the following overrides:

| Variable | Default / .env Value | Description |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5433/atlas_assist` | PostgreSQL JDBC URL |
| `DB_USERNAME` | `atlas` | Database username |
| `DB_PASSWORD` | `atlas` | Database password |
| `SERVER_PORT` | `8080` | HTTP server port |
| `SPRINGDOC_ENABLED` | `true` | Enable/disable OpenAPI and Swagger UI |
| `ATLAS_TOKEN_TENANT_A` | `atlas-alpha-demo-token` | Tenant A bearer token |
| `ATLAS_TOKEN_TENANT_B` | `atlas-beta-demo-token` | Tenant B bearer token |

**Note:** Never commit real credentials or production tokens. Use `.env.example` to document required variables.

## Swagger UI

Once the application is running:

- **Swagger UI:** http://localhost:8080/swagger-ui.html
- **OpenAPI JSON:** http://localhost:8080/v3/api-docs

In Swagger UI:

1. Click **Authorize**.
2. Paste one of the demo tokens below.
3. Do not include the `Bearer` prefix; Swagger adds it automatically.

## Demo Bearer Tokens & Seeded Data

### Predefined Tenant Tokens

| Tenant | Tenant ID | Bearer Token | Seeded Accounts |
|---|---|---|---|
| Tenant A | `11111111-1111-1111-1111-111111111111` | `atlas-alpha-demo-token` | `1001001` (Edna Kibet), `1001002` (Brian Kamau) |
| Tenant B | `22222222-2222-2222-2222-222222222222` | `atlas-beta-demo-token` | `2001001` (Peter Otieno) |

### Seeded Mock Payment References

| Payment Reference | Tenant | Outcome | Token | Case Eligible | Case Type |
|---|---|---|---|---|---|
| `PAY-APPLIED-OK` | Tenant A / B | `APPLIED_TOKEN_AVAILABLE` | Returned | No | — |
| `PAY-APPLIED-NOTOKEN` | Tenant A | `APPLIED_TOKEN_MISSING` | null | Yes | `REVIEW` |
| `PAY-PENDING-01` | Tenant A | `PENDING` | null | No | — |
| `PAY-REVERSED-01` | Tenant A / B | `REVERSED` | null | Yes | `REVIEW` |
| Any unseeded reference (e.g. `PAY-MISSING-99`) | Any | `NOT_FOUND` | null | Yes | `MISSING_PAYMENT` |
| `PAY-UNAVAILABLE` or `PAY-ERR-*` | Any | `PROVIDER_UNAVAILABLE` | null | No | — |

## Sample API Requests (Swagger UI)

1. Open **http://localhost:8080/swagger-ui.html**.
2. Click **Authorize**, paste `atlas-alpha-demo-token` (Tenant A), click **Authorize**, and close the modal.

### 1. Find Customer Account
- **Endpoint:** `GET /api/accounts/{accountNumber}`
- **Parameter:** `accountNumber` = `1001001`
- **Expected:** `200 OK` returning `Edna Kibet` (`ACTIVE`).
- Trying Tenant B's account (`2001001`) with Tenant A's token returns `404 Not Found`.

### 2. Investigate a Payment
- **Endpoint:** `POST /api/payment-investigations`
- **Request Body:**

```json
{
  "accountNumber": "1001001",
  "paymentReference": "PAY-APPLIED-NOTOKEN"
}
```

- **Expected:** `201 Created` with `outcome: "APPLIED_TOKEN_MISSING"`, `caseEligible: true`, `eligibleCaseType: "REVIEW"`.
- **Copy the returned `id` UUID** — you will paste it into Step 3.

### 3. Create Support Case (Idempotent)
- **Endpoint:** `POST /api/support-cases`
- **Header (`Idempotency-Key`):** `req-001`
- **Request Body** *(replace `<INVESTIGATION_UUID>` with the real `id` from Step 2 — do not use Swagger's default `3fa85f64-...` placeholder)*:

```json
{
  "investigationId": "<INVESTIGATION_UUID>",
  "notes": "Customer paid but no token received"
}
```

- **Expected:** `201 Created`. Copy the returned case `id` for Step 4.

**Idempotency & eligibility behavior:**

- Retrying with the same `Idempotency-Key` and identical payload returns the same support case.
- Reusing the same `Idempotency-Key` with a different payload returns `409 Conflict`.
- Attempting to create a case from an ineligible outcome (`APPLIED_TOKEN_AVAILABLE`, `PENDING`, `PROVIDER_UNAVAILABLE`) returns `422 Unprocessable Entity`.

### 4. Retrieve Support Case by ID
- **Endpoint:** `GET /api/support-cases/{id}`
- **Parameter (`id`):** Paste the `<CASE_UUID>` returned in Step 3.
- **Expected:** `200 OK` with the support case details.

### 5. List Support Cases (Paginated)
- **Endpoint:** `GET /api/support-cases`
- **Query Parameters:** `page` = `0`, `size` = `20`, `sort` = `createdAt,desc` *(replace or clear Swagger's default `"string"` entry in `sort`)*.
- **Expected:** `200 OK` with your created support cases in `content`.

## Project Structure

```text
com.atlas.assist
├── AtlasAssistApplication.java
├── config/
│   └── OpenApiConfig
├── controller/
│   ├── AccountController
│   ├── PaymentInvestigationController
│   └── SupportCaseController
├── dtos/              # Validated Java record request/response DTOs
├── exception/         # GlobalExceptionHandler and domain exceptions
├── model/             # JPA entities and domain enums
├── provider/          # MockPaymentProviderClient
├── repository/        # Tenant-scoped Spring Data JPA repositories
├── security/          # SecurityConfig, TokenAuthFilter, etc.
└── service/           # Service interfaces and implementations
```

## Architecture & Design Decisions

### 1. Tenant Isolation

Every bearer token resolves to a tenant UUID stored as the Spring Security principal through `SecurityUtils.currentTenantId()`.

Every repository query explicitly filters by `tenantId`.

Cross-tenant resource lookups return `404 Not Found` instead of `403 Forbidden` to avoid leaking resource existence.

### 2. Static Bearer Tokens vs. JWT/OAuth2

Predefined tokens bound from configuration provide deterministic local testing without requiring an external Identity Provider.

Token comparison uses `MessageDigest.isEqual` for constant-time comparison in `TokenAuthFilter`.

The authentication mechanism can later be replaced with JWT/OAuth2 Resource Server support.

### 3. Idempotency & Concurrency

Support case creation enforces:

- `(tenant_id, idempotency_key)` uniqueness.
- Unique `investigation_id`.
- Canonical SHA-256 request hash stored as `CHAR(64)`.

Database-level constraints protect against duplicate requests.

`SupportCaseServiceImpl` uses `TransactionTemplate` to handle concurrent `DataIntegrityViolationException` races through a clean post-rollback read.

### 4. Notification Failure Handling

Notifications execute after the support case transaction commits.

If notification delivery fails:

- The support case remains persisted.
- `notificationStatus` is recorded as `FAILED`.
- The support case transaction is not rolled back.

For production, this can be evolved into a transactional outbox pattern with asynchronous workers and retries.

### 5. Safe Logging

`TokenAuthFilter` attaches only `tenantId` to SLF4J MDC.

Authorization headers, bearer tokens, and credentials are never logged.

## Database Migrations

Flyway manages database schema creation and sample data initialization.

Migration files:

```text
src/main/resources/db/migration/
├── V1__init.sql
└── V2__seed_sample_data.sql
```

- `V1__init.sql` creates the database schema.
- `V2__seed_sample_data.sql` inserts sample tenants, accounts, and mock payments.

Migrations execute automatically when the application starts.

## Step 2: AI Voice Payment Investigation (Asterisk + Zoiper + Gemini Live)

Allows a caller to dial a local Asterisk extension (`700`) from Zoiper and investigate mock payments via an AI voice assistant (`voice-bridge/`) backed by Google's **Gemini Live API** and the existing `atlas-assist` endpoints.

### Architecture

1. **Zoiper 5** registers to local Asterisk (`127.0.0.1:5060`, extension `1001`).
2. Dialing `700` routes the call through `AudioSocket` (`asterisk/extensions.conf`) to `voice-bridge` on port `9092`.
3. `voice-bridge` streams bidirectional PCM audio between Asterisk (`8 kHz`) and Gemini Live (`16 kHz` in / `24 kHz` out), and executes two backend tools bound to a server-configured tenant token (`ATLAS_VOICE_TENANT_TOKEN`):
   - `investigate_payment` → `POST /api/payment-investigations`
   - `create_support_case` → `POST /api/support-cases` (only after explicit caller confirmation, with deterministic `Idempotency-Key`)

### Local Setup (Windows / macOS)

1. **Get a Gemini API key** from Google AI Studio and set the voice variables in `.env` (see `.env.example`):

   ```env
   GEMINI_API_KEY=your-google-ai-studio-api-key
   ATLAS_VOICE_TENANT_TOKEN=atlas-alpha-demo-token
   ```

2. **Start PostgreSQL and Asterisk** via Docker Compose:

   ```bash
   docker compose --profile voice up -d
   ```

   Verify AudioSocket is loaded in Asterisk:

   ```bash
   docker exec -it atlas-assist-asterisk asterisk -rx "module show like audiosocket"
   ```

3. **Start the Spring Boot API** (from `atlas-assist/`):

   ```bash
   mvn spring-boot:run
   ```

4. **Start the Voice Bridge** (Node.js 22.15+ / 24+ required, no `npm install` needed):

   ```bash
   node --use-system-ca voice-bridge/server.js
   ```

5. **Configure Zoiper 5 (Free):**
   - **Username:** `1001@127.0.0.1`
   - **Password:** `atlas-zoiper-secret`
   - **Transport:** `SIP UDP` (host `127.0.0.1`, port `5060`)
   - Dial **`600`** first to verify two-way audio with Asterisk's `Echo()` test.
   - Dial **`700`** to talk to the Atlas Assist AI voice assistant.

### Ai Usage
An AI coding assistant was used during the bonus voice stage for;
setup and scaffolding as well as troubleshooting.

