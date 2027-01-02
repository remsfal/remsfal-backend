# AGENT.md — Central AI Project Specification

> This is the canonical source of truth for AI-assisted development on the REMSFAL Backend.
> Tool-specific files (`CLAUDE.md`, `.github/copilot-instructions.md`) reference or copy this file.
> **Edit here** when architecture or conventions change — do not edit the tool-specific wrappers directly.

## Project Overview

REMSFAL Backend is a multi-module Maven project implementing a microservices architecture using Quarkus for facility management. It works with the remsfal-frontend repository.

## Architecture

### Module Structure

- **remsfal-core**: Core business models (`de.remsfal.core.model`) and API interfaces (`de.remsfal.core.api`) shared across all services
- **remsfal-test**: Shared test utilities and base classes
- **remsfal-common**: Shared implementations for authentication, JWT handling, S3 file storage (`FileStorage`), image processing (`ImageProcessor`), and common utilities
- **remsfal-platform**: Primary microservice handling user auth, metadata storage, and core CRUD operations (port 8080, PostgreSQL database)
- **remsfal-ticketing**: Document storage and ticketing functionality (port 8081, Cassandra database)
- **remsfal-notification**: Email and notification services (port 8082, PostgreSQL database, Kafka-based)

### Service Communication

- Services communicate asynchronously via **Kafka** (topics: `user-notifications`, `project-events`, `ocr.documents.*`)
- **CDI events as extension points** (`de.remsfal.service.control.event`): every write operation of a controller fires an event of a `sealed interface` per aggregate (`ProjectEvent`, `ProjectMemberEvent`, `ProjectOrganizationEvent`, `RentalUnitEvent`, `RentalAgreementEvent`, `TenantEvent`, `ContractorEvent`, `OrganizationEvent`, `OrganizationEmployeeEvent`, `UserEvent`) with nested records such as `ProjectEvent.Created`. Each record carries a snapshot of the aggregate as core JSON (`XxxJson.valueOf(entity)`, taken within the transaction, for a deletion the last state) and the `actingUser` (`UserJson.valueOf(user)` with id, email and name only, null for a system action); no previous state. Events are fired synchronously within the transaction: `@Observes` observers (e.g. in downstream projects) can run further actions in the same transaction or reject the change by throwing (rollback). Observe a single record (`@Observes ProjectEvent.Created`) or the whole aggregate (`@Observes ProjectEvent` with an exhaustive pattern matching `switch`)
- **Acting user from the boundary**: the user is authenticated in the boundary; resources pass `principal` (`RemsfalPrincipal` implements `UserModel`) as first parameter `UserModel user` to every writing control method. Control classes never inject `RemsfalPrincipal` (ArchUnit rule in platform and ticketing), so they also work outside of a request (Kafka consumers, schedulers, dev seed) and the acting user is visible in the signature
- **Side effects outside the database only after the commit**: Kafka producers (`boundary.eventing`) and the `NotificationController` (emails) observe the events with `@Observes(during = TransactionPhase.AFTER_SUCCESS)`; controllers never call the domain event producers directly (ArchUnit rule). Read-only enrichment (e.g. `affectedTenants`, `affectedContractors`) happens in the producer after the commit without a transaction. Kafka event types are only added when a consumer needs them; `UserEvent.ContactDataChanged`/`OrganizationEvent.ContactDataChanged` mark the changes that are published as `USER_UPDATED`/`ORGANIZATION_UPDATED`. All Kafka events (project, user, organization, issue) share the header `EventHeaderJson` with the `actingUser` (`UserJson` with id, email and name from the access token, as carried by the CDI events); the point in time of an event is the Kafka record timestamp
- Each microservice has its own port, database, and configuration
- JWT tokens are shared across services using SmallRye JWT with cookie-based authentication (`remsfal_access_token`)
- Platform service must be running for other services to validate JWTs via JWKS endpoint at `GET /api/v1/authentication/jwks`

### Ownership & Deletion Rules

- **Every project always has an active proprietor** (role `PROPRIETOR`): an active user (at least one linked identity) or an active organization (at least one active employee with role `OWNER` or `MANAGER`). Inactive users may hold the role `PROPRIETOR`, but they do not count (`ProjectEntity.countProprietors`, `OrganizationEntity.hasActiveAdmin`). Violations answer `409` (`ProprietorRequiredException`)
- **Projects first**: a user account or an organization can only be deleted once no project depends on it as its only active proprietor; a managing organization can not be deleted at all until it is replaced or its projects are deleted
- **Deleting an account** also deletes the organizations in which the user is the last active `OWNER`/`MANAGER`; it fails if such an organization is the managing organization of a project
- **Every organization keeps an active `OWNER`/`MANAGER`**: the last one can neither be demoted nor removed (`409`, `OrganizationAdminRequiredException`), the organization has to be deleted instead
- **Managing organization** must be a `PROPRIETOR` of the project and active
- **Deleting a rental agreement** (or removing a tenant) deletes tenants that are part of no other agreement; linked user accounts are never deleted

### Authentication & Security

- **JWT Authentication**: Platform service signs tokens (`de.remsfal.auth.jwt.signing.enabled=true`), all services — including the platform itself — validate using the JWKS endpoint. The signing key is never in the repo or image: provided at runtime via `DE_REMSFAL_AUTH_JWT_PRIVATE_KEY_LOCATION=file:…`, auto-generated in dev mode (`.dev-keys/`), fixed test pair in `remsfal-platform/src/test/resources/test-keys/`
- **Cookie-based sessions**: Access/refresh token pattern using `SessionManager`
- **Principal injection**: Use `RemsfalPrincipal` (implements `UserModel`) for authenticated user context
- **Identity providers**: A user can own several external identities (`user_identities`: provider + subject, see [AccountLinking.md](AccountLinking.md)). Each provider has its own entry point (e.g. `GET /api/v1/authentication/login/google`); the frontend picks the provider. OAuth `state` is bound to the browser via the `remsfal_oauth_state` cookie (`OAuthStateManager`)
- **Google OAuth**: Integrated via `GoogleAuthenticator` (`OidcAuthenticator`) for social login; callback `GET /api/v1/authentication/session/google`; client secret comes from `GOOGLE_CLIENT_SECRET` — never commit secrets to `application.properties`
- **Sign in with Apple**: `AppleAuthenticator` (web: `GET /login/apple` → Apple posts to `POST /session/apple`; iOS app: `POST /token` with `app_id=apple`; server-to-server notifications: `POST /notifications/apple`). `AppleIdTokenVerifier` checks ID tokens against Apple's JWKS (signature, `iss`, `aud`, `exp`, `nonce` = SHA-256 of the state nonce), `AppleClientSecretGenerator` signs the ES256 client secret. Configured via `de.remsfal.auth.apple.*` (`APPLE_TEAM_ID`, `APPLE_KEY_ID`, `APPLE_PRIVATE_KEY_LOCATION`, `APPLE_SERVICES_ID`, `APPLE_BUNDLE_ID`); without configuration the endpoints answer `503`. The Apple state cookie uses `SameSite=None` because of the cross-site form post
- **Passwordless email login**: `EmailLoginController` (`POST /login/email` sends an 8-digit one-time code by email via the `LOGIN_CODE` notification event, `POST /session/email` exchanges email + code for the session cookies, `204`). Codes are stored as salted hashes (`email_login_codes`), expire after 15 minutes, are single use and allow 5 attempts; requests and attempts are rate limited per email and per client IP (`429`) based on the logged attempts (`email_login_attempts`). A `@Scheduled` job (`quarkus-scheduler`) deletes expired codes and attempts older than the retention period. Configured via `de.remsfal.auth.email-login.*`
- **Dev login**: In dev mode `/login` redirects to `DevLoginResource` (`/api/v1/authentication/dev-login`) instead of Google; `DevDataSeedController` seeds linked sample data (`verwalter@`, `mieter@`, `handwerker@remsfal.dev`). Both are build-time switches (`@IfBuildProperty`), dev profile only
- Use `@Authenticated` annotation on JAX-RS resources requiring login

## Essential Commands

### Initial Setup

```bash
# Start infrastructure (PostgreSQL, Kafka, Cassandra, LocalStack (S3), Grafana, Mailpit)
docker compose up -d
```

In dev mode all emails go to Mailpit (UI: http://localhost:8025, SMTP: localhost:2525); no Google or SMTP credentials are needed.

**Note**: Requires newer Docker Compose version with `include:` directive support.

### Build and Development

```bash
# Build all modules
./mvnw clean install

# Package the application
./mvnw package

# Start platform service in dev mode (port 8080)
./mvnw compile quarkus:dev -pl remsfal-services/remsfal-platform

# Start ticketing service in dev mode (port 8081)
./mvnw compile quarkus:dev -pl remsfal-services/remsfal-ticketing

# Start notification service in dev mode (port 8082)
./mvnw compile quarkus:dev -pl remsfal-services/remsfal-notification
```

Dev UI available at `http://localhost:{port}/q/dev/` when running in dev mode.

### Testing

```bash
# Run all tests
./mvnw test

# Run tests for specific module
./mvnw test -pl remsfal-services/remsfal-platform

# Run specific test class
./mvnw test -Dtest=UserControllerTest -pl remsfal-services/remsfal-platform
```

### Code Quality

```bash
# Run Checkstyle
./mvnw checkstyle:checkstyle
```

Checkstyle configuration: `src/main/style/checkstyle.xml`

## Code Conventions

### Package Structure

This project follows the **Entity-Control-Boundary (ECB)** pattern:

- **Core interfaces**: `de.remsfal.core.api.*Endpoint` - JAX-RS endpoint interfaces with OpenAPI annotations
- **JSON DTOs**: `de.remsfal.core.json.*` - Immutable DTOs using `@ImmutableStyle` and Jackson
- **Kafka event DTOs**: `de.remsfal.core.json.eventing.*` - Immutable event DTOs for Kafka messaging
- **REST boundary**: `de.remsfal.{service}.boundary.*Resource` - Incoming HTTP endpoints
- **Kafka boundary**: `de.remsfal.{service}.boundary.eventing.*Consumer` / `*Producer` - Kafka consumers (incoming) and producers (outgoing)
- **Business logic**: `de.remsfal.{service}.control.*Controller` - Orchestration and business rules
- **Data access**: `de.remsfal.{service}.entity.dao.*Repository` - Data repositories
- **JPA/Cassandra Entities**: `de.remsfal.{service}.entity.dto.*Entity` - All entities end with `Entity` suffix

### ECB Layer Rules

| What | Layer | Package |
|---|---|---|
| REST endpoints | Boundary | `boundary.*Resource` |
| Kafka consumers (incoming) | Boundary | `boundary.eventing.*Consumer` |
| Kafka producers (outgoing) | Boundary | `boundary.eventing.*Producer` |
| Business logic & orchestration | Control | `control.*Controller` |
| JPA / Cassandra entities, value objects | Entity | `entity.dto.*Entity` |

> **Do not place Kafka producers/consumers in `control`** — they are boundary components.
> A `*Controller` that *triggers* Kafka events (e.g. `NotificationController`) stays in `control`;
> the thin producer wrapper that wraps the `Emitter` belongs in `boundary.eventing`.

### Layered Architecture Pattern

When implementing a new feature:

1. Define the API contract in `remsfal-core/src/main/java/de/remsfal/core/api/*Endpoint.java`
2. Create immutable JSON DTOs in `remsfal-core/src/main/java/de/remsfal/core/json/*Json.java` using `@ImmutableStyle`
3. Implement the REST endpoint in `remsfal-services/remsfal-{service}/src/main/java/de/remsfal/service/boundary/*Resource.java`
4. Add business logic in `de.remsfal.{service}.control.*Controller.java`
5. Create repository methods in `de.remsfal.{service}.entity.dao.*Repository.java`
6. Define JPA entities in `de.remsfal.{service}.entity.dto.*Entity.java`
7. For Kafka: place event DTOs in `remsfal-core/.../json/eventing/`, consumers and producers in `boundary/eventing/`

### Data Layer

- **Platform Service**: PostgreSQL with Liquibase migrations; master changelog at `remsfal-services/remsfal-platform/src/main/resources/META-INF/liquibase-changelog.xml`, individual changesets (one per file, numbered `NNN-description.xml`) in `META-INF/changesets/`
- **Notification Service**: PostgreSQL with Liquibase migrations; master changelog at `remsfal-services/remsfal-notification/src/main/resources/META-INF/liquibase-changelog.xml`, individual changesets (one per file, numbered `NNN-description.xml`) in `META-INF/changesets/`
- **Ticketing Service**: Cassandra for document/chat storage with Liquibase migrations; master changelog at `remsfal-services/remsfal-ticketing/src/main/resources/META-INF/liquibase-changelog.xml`, individual changesets (one per file, numbered `NNN-description.xml`) in `META-INF/changesets/`
- All JPA entities extend from base classes and must end with `Entity` suffix
- JSON DTOs use `@Immutable` with `@ImmutableStyle` annotation and Jackson for serialization

### Testing Patterns

- **Platform service tests**: Extend `AbstractServiceTest` for transaction management
- **Kafka producer tests**: Extend `AbstractKafkaTest`, inject the producer, call the send method, assert via `given().topic(...).assertThat().json(...)`
- **Kafka consumer tests**: Use `@QuarkusTest` + `AbstractKafkaTest`, register serde in overridden `clearAllTopics()`, produce via `companion.produce(...).fromRecords(...).awaitCompletion()`, verify side effects with `@InjectSpy` + `Awaitility`
- **Ticketing Kafka tests**: Use `@QuarkusTestResource(CassandraTestResource.class)` in addition to `KafkaCompanionResource`; re-initialize companion from bootstrap config in `@BeforeEach`
- **Ticketing tests**: Extend `AbstractTicketingTest`
- Use `@QuarkusTest` with appropriate test resources (`KafkaCompanionResource`, `CassandraTestResource`)
- Test data constants should be defined in `TestData` class
- Kafka test classes live in `boundary/eventing/` (same package as the classes under test)

## Configuration

### Profile-Specific Configuration

Use `application.properties` with profile-specific overrides:
- `%dev.*` - Development profile
- `%test.*` - Test profile
- Production values (no prefix)

### Key Configuration Areas

- **JWT**: `de.remsfal.auth.*`, `mp.jwt.*`
- **Database**: Connection pooling and timezone handling for PostgreSQL
- **Kafka**: Bootstrap servers on `localhost:39092` for dev
- **Notification Service**: SMTP configuration via `.env` file in `remsfal-services/remsfal-notification/.env` (not committed to Git)
- **File Storage**: `remsfal.storage.*`, `quarkus.s3.*` (see below)
- **Image Processing**: `remsfal.image.*` (see below)

### File Storage (S3)

All services use `de.remsfal.common.entity.storage.FileStorage` (`quarkus-amazon-s3`, S3-compatible, IONOS S3 in production).
Locally all services share the `localstack` container from `remsfal-services/docker-compose.yml` (port 9000); tests use the S3 Dev Services.

| Property | Default | Description |
|---|---|---|
| `remsfal.storage.bucket-name` | `remsfal` | Bucket of the service |
| `remsfal.storage.create-bucket` | `true` | Create the bucket idempotently on startup; set to `false` for services with read-only credentials |

- **Shared bucket `remsfal`**: used by `remsfal-platform` (read/write) and `remsfal-notification` (read only), so both access the same files (e.g. profile photos uploaded via platform and embedded in emails by notification).
- **Key prefixes per purpose**, e.g. `users/{userId}/avatar/{uploadId}-{size}.webp`. Prefixes allow fine-grained access policies per service.
- **Least privilege**: in production `remsfal-notification` gets separate credentials with read-only access (`s3:GetObject` on the shared bucket) and runs with `REMSFAL_STORAGE_CREATE_BUCKET=false`.
- **Ticketing** keeps its own bucket `remsfal-ticketing`. The property `remsfal.ticketing.storage.bucket-name` still works but is deprecated; use `remsfal.storage.bucket-name`.
- `FileStorage.uploadFile(...)` generates a unique key if the name already exists (`file(1).pdf`); `FileStorage.putFile(...)` writes to the given key and overwrites existing objects.

### Image Processing

`ImageProcessor` validates uploaded images and returns square variants of the requested sizes:

- Accepts JPEG, PNG and WebP only, detected by magic bytes (the client's content type is not trusted). SVG and all other types are rejected with `415`.
- Rejects files larger than `remsfal.image.max-file-size` (default 10 MiB) and images with more than `remsfal.image.max-pixels` (default 40 MP, checked before decoding) with `413`; undecodable images with `400`.
- Applies JPEG EXIF orientation before cropping a centered square and re-encodes from pixels without copying EXIF, GPS, XMP or other input metadata.
- `processSquare(...)` produces JPEG variants (`remsfal.image.jpeg-quality`, default 0.85) and only scales down. `processSquareWebp(...)` produces WebP variants at exact dimensions, including for smaller source images.
- Avatar uploads in `remsfal-platform` produce 64, 128 and 512 px variants under an internal upload ID. The controller switches the active storage reference after all three S3 writes succeed. The authenticated avatar GET returns the current variant for the owner by size.

## CI/CD and Quality Gates

- GitHub Actions checks code quality using SonarCloud
- Must pass Quality Gates before PR merge
- Test coverage > 80% tracked via JaCoCo
- Checkstyle violations fail the build
- Container images published to GitHub Container Registry

## Common Gotchas

- Services communicate via Kafka topics, not direct HTTP calls
- JWT tokens use cookie authentication, not Authorization headers
- Platform service must be running for other services to validate JWTs
- Docker Compose requires newer versions supporting `include:` directive
- Notification service requires SMTP configuration in `.env` file to send emails
- Every JAX-RS endpoint method must declare an explicit `@APIResponse` for its success status code
  (e.g. `200` for GET/PATCH/PUT, `201` for creating POSTs) — if the method has *any* `@APIResponse`
  annotations but none for the success code, SmallRye OpenAPI silently omits the success response
  from the generated spec entirely (no schema, no entry at all), regardless of the method's actual
  return type. A bare `@APIResponse(responseCode = "200", description = "...")` without `content` is
  enough — SmallRye infers the schema from the return type automatically. Only when the method
  returns the generic JAX-RS `Response` type (not a concrete DTO) does the schema need to be spelled
  out explicitly via `content = @Content(mediaType = ..., schema = @Schema(implementation = XxxJson.class))`.

## Observability

- OpenTelemetry integration with Grafana LGTM stack on port 3000
- Kafka UI available on port 8090
- Standard Quarkus health endpoints available
- OpenAPI specs generated in `target/openapi/` for each service; `ReachableSchemaFilter` (remsfal-common) removes the
  schemas that no operation of the service references, `OpenApiDocumentTest` in each service checks the document

## Adding AI Tool Support

This project uses a **single source of truth** pattern for AI instructions:

- `AGENT.md` (this file) — tool-agnostic, the only file to edit
- `CLAUDE.md` — thin wrapper; instructs Claude Code to read `AGENT.md`
- `.github/copilot-instructions.md` — thin wrapper; instructs GitHub Copilot to read `AGENT.md`

When adding support for a new AI tool (Cursor, Windsurf, Aider, etc.), create a thin wrapper that instructs the tool to read `AGENT.md`, then document it in this section.
