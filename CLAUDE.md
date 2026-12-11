# CBD Order Tracker - Backend

Spring Boot 3.3.3 REST API (Java 17) for a custom order management system. Tracks orders through a manufacturing pipeline (design -> print -> sew -> ship), handles payments, user auth, and banners.

## Build & Run

```bash
./mvnw spring-boot:run          # run locally
./mvnw clean package             # build JAR
./mvnw clean package -DskipTests # build without tests
./mvnw test                      # run tests (MySqlStartupTest needs Docker; skipped without it)
```

Docker:
```bash
docker build -t cbd-order-tracker .
docker run -p 8080:8080 cbd-order-tracker
```

## Database

- MySQL 8 via Spring Data JPA
- Schema changes are Flyway migrations in `src/main/resources/db/migration` (`V<n>__description.sql`).
  Never edit an applied migration; add a new one. Don't patch the schema from startup classes.
- `V1__baseline_schema.sql` only runs on an empty DB; existing DBs are baselined at version 1
  (`spring.flyway.baseline-on-migrate=true`). Migrations after V1 must also work on those DBs.
- Hibernate ddl-auto is still `update` as a safety net (to be moved to `validate`)
- Optional dev user seed in `src/main/resources/data.sql` (`spring.sql.init.mode=always` for one run)
- One-off manual scripts (not run automatically) live in `src/main/resources/db/manual`
- Config in `src/main/resources/application.properties`

## Authentication

- JWT-based (jjwt 0.11.5), stateless sessions
- BCrypt password encoding
- Public endpoints: `/api/auth/**`, `/api/orderExtend/**`, `/api/orders/track/**`, `/api/banners/active/**`, `/api/public/**`, `/api/attendance/scan/{tenantSlug}/{token}` (GET only — the two-segment shape distinguishes it from the authenticated `POST /api/attendance/scan/{token}`)
- All other endpoints require `Authorization: Bearer <token>` header

## Roles & Privileges

Three roles: `admin`, `manufacturer`, `manager`. Admin has all privileges. Privileges control order status transitions and actions (e.g., `order-create`, `move-to-printing`, `payment-add`).

## Order Status Flow

```
PENDING -> DESIGN -> PRINT_READY -> PRINTING -> SEWING -> SHIP_READY -> SHIPPED -> DONE
```

Orders also have an execution status: `ACTIVE`, `PAUSED`, or `CANCELLED`. Soft-deleted via `deleted` flag.

## API Endpoints

| Prefix               | Controller                  | Auth     |
|-----------------------|-----------------------------|----------|
| `/api/auth`           | AuthenticationController    | Public   |
| `/api/orders`         | OrderController             | Required |
| `/api/orderExtend`    | OrderExtensionController    | Public   |
| `/api/profile`        | ProfileController           | Required |
| `/api/banners`        | BannersController           | Mixed    |
| `/api/notifications`  | NotificationController      | Required |

## Project Structure

```
src/main/java/cbd/order_tracker/
  config/          # Security, JWT filter, app config
  controller/      # REST controllers
  exceptions/      # Global exception handler, custom exceptions
  model/           # JPA entities, enums
    dto/           # Request/response DTOs
      request/     # Inbound DTOs
      response/    # Outbound DTOs
  repository/      # Spring Data JPA repositories
  service/         # Service interfaces
    impl/          # Service implementations
  util/            # Mappers (Order, User, Payment, Banner)
```

## Key Libraries

- **Lombok** - `@Data`, `@RequiredArgsConstructor` for boilerplate reduction
- **ModelMapper** - DTO-entity mapping
- **jjwt** - JWT token generation and validation

## Frontend

Separate repo, deployed on Vercel. CORS configured for `localhost:5173` and Vercel origins.

## Code Conventions

- Constructor injection (Lombok `@RequiredArgsConstructor` or explicit constructors)
- Service layer uses interface + impl pattern (e.g., `OrderService` / `OrderServiceImpl`)
- Mappers live in `util/` package
- Entities use Lombok `@Data`; some older entities (Role, User) have manual getters/setters
- Request bodies and responses are DTOs in `model/dto/request` and `model/dto/response`; never entities or `Map`s
- Controllers only delegate to service interfaces: no repositories, try/catch, security plumbing or tenant-context writes
- Exceptions live in `exceptions/` and are mapped to HTTP statuses only by `GlobalExceptionHandler`
- Service methods that write are `@Transactional` (Spring's annotation); every `@RequestBody` has `@Valid`
- No comments: names, types and tests carry the meaning. Only `comment-sicko`'s keep list survives (license headers, quirks forced by something outside our code, style-only lint suppressions, public API docs, issue/RFC links); `/no-comments` deletes the rest
- These rules are enforced by `src/test/java/cbd/order_tracker/architecture/ArchitectureTest.java` (ArchUnit)
- `contract/ApiContractTest` pins the request/response JSON of the main endpoints; if it fails, the API shape changed (update the frontend types too)
- `MySqlStartupTest` runs all Flyway migrations on MySQL 8 (Testcontainers) with `ddl-auto=validate`: a new migration must match the entities

## Feature pipeline (agents in `.claude/agents/`)
When asked to "run the pipeline" (or to build a feature/fix "through the pipeline"), run these agents in order, one `docs/specs/<slug>/` per task:

1. **specifier** — proposes a spec (including the API contract and migrations) and waits for explicit approval; only then writes `spec.md` + `<slug>.feature`. Never skip this gate.
2. **coder** — implements the approved spec and writes JUnit tests from the Gherkin scenarios.
3. **hardener** — mutation-tests coder's code against coder's tests; writes `hardening-report.md`. If mutations survive, send the gaps back to coder before moving on.
4. **cleaner** — tidies the spec's files, behavior-preserving only.
5. **no-comments** — read `.claude/skills/no-comments/SKILL.md` and run its steps yourself (it is a user-only slash command, so the Skill tool can't invoke it), unattended, scoped to the spec's files: it spawns the `comment-sicko` agent, deletes every comment not on that agent's keep list, fixes the code it flags `MUST KILL`, and turns "do not remove"-style constraints into a type, check or test. That encoding is pre-approved in the pipeline, so don't stop to ask; report what it couldn't encode. Writes `no-comments-report.md`. If it adds or reshapes logic rather than only deleting comments, re-run hardener on those changes before qa. If the stage fails (a second rejected report), carry on to qa and list the failure among the open hand-offs in the final verdict.
6. **qa** — compile, full test suite and package; writes `qa-report.md`. A failure goes back to coder.
7. **reviewer** — reviews the diff against the spec, tenancy/privilege rules and these conventions; writes `review.md`. Must-fix findings go back to coder (then re-run no-comments, qa and reviewer).
8. **Spec cleanup (always, when the pipeline is over)** — once the reviewer's final verdict has been relayed to the user (no must-fix loop left), delete the whole `docs/specs/<slug>/` folder: `spec.md`, the `.feature` file and every report (`hardening-report.md`, `cleanup-report.md`, `no-comments-report.md`, `qa-report.md`, `review.md`). Remove `docs/specs/` too if it is then empty. Spec artifacts are working files for the pipeline only and must never be committed or left in the codebase: a pipeline leaves code and tests behind, never comments or specifications; nothing outside `docs/specs/` (code, tests, comments) may reference them. Run `git status` to confirm none remain before committing or opening the PR.

Stop and tell the user at each hand-off that needs them: spec approval, new dependencies, unverified migrations (no Docker), and the final review verdict. If the feature also needs frontend changes, run CBD-fe's own pipeline (its `.claude/agents/`) with the same slug after this one, using coder's **Frontend impact** list.
