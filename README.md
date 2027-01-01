# Expense Tracker

## Run the full application

See [PROJECT_STATUS.md](PROJECT_STATUS.md) for current evidence and outstanding review. The phase notes below describe earlier checkpoints.

Use Java 17, Maven Wrapper, MySQL 8, Node 24 and npm 11. Run commands from the repository root in PowerShell.

### Local database and API

Use an existing verified schema or create a separate empty local schema with utf8mb4 and a dedicated account. For an empty development database only, select its JDBC URL explicitly and allow the existing Hibernate update setting for the first bootstrap. Restart with validation after checking the generated schema. Never point a test profile at application data. Existing installations with a required legacy transactions.date column need a reviewed migration before new inserts.

For the verified local database, start a fresh terminal. Supply the DB account at the masked prompt. The example generates a temporary signing key, so sessions expire on restart. This example sets APP_JWT_SECRET directly for the process. Use a single trusted secret source.

```powershell
$env:SPRING_DATASOURCE_URL = 'jdbc:mysql://localhost:3307/expense_tracker'
$credential = Get-Credential -Message 'Local MySQL account'
$env:SPRING_DATASOURCE_USERNAME = $credential.UserName
$env:SERVER_PORT = '8081'
$env:SPRING_JPA_HIBERNATE_DDLAUTO = 'validate'
$key = New-Object byte[] 32
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($key)
try {
    $env:APP_JWT_SECRET = [Convert]::ToBase64String($key)
    $env:SPRING_DATASOURCE_PASSWORD = $credential.GetNetworkCredential().Password
    .\mvnw.cmd spring-boot:run
} finally {
    Remove-Item Env:SPRING_DATASOURCE_PASSWORD,Env:APP_JWT_SECRET -ErrorAction SilentlyContinue
    [Array]::Clear($key, 0, $key.Length)
    Remove-Variable credential
}
```

Use Ctrl+C to shut down. A GET to /api/categories without credentials should return 401. The application also supports DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET (Base64 encoding at least 32 random bytes) and JWT_EXPIRATION_MS (default 3600000). Spring property overrides take precedence over the short names. Leave SQL_SHOW off.

### Frontend and checks

In another terminal run `cd frontend`, `npm.cmd ci`, then `npm.cmd run dev`. Open http://localhost:5173. Vite proxies /api to port 8081. Run `npm.cmd run lint`, `npm.cmd run build` and `npm.cmd audit --omit=dev` in frontend.

Run `.\mvnw.cmd test` at the root in a fresh shell without datasource overrides, external Spring configuration, MySQL flags or application credentials. The test profile uses H2 create-drop. Check the effective URL before execution. For a local build use `.\mvnw.cmd package` under the same isolation.

For MySQL suites use separate shells, exactly one flag set to true, DB_URL set to jdbc:mysql://localhost:3307/ followed by the exact schema, and DB_USERNAME and DB_PASSWORD scoped to the test process. Use an empty, dedicated schema and restrict privileges to that schema. Inspect cleanup, triggers and schema ownership first. Check for leftover rows afterwards.

| Flag | Schema | Maven selector |
|---|---|---|
| MYSQL_IT | expense_tracker_auth_it | MySqlAuthIntegrationTest |
| MYSQL_CATEGORY_IT | expense_tracker_category_it | CategoryMySql*IntegrationTest |
| MYSQL_TRANSACTION_IT | expense_tracker_transaction_it | TransactionMySql*IntegrationTest |
| MYSQL_DASHBOARD_IT | expense_tracker_dashboard_it | DashboardMySql*IntegrationTest |

Run `.\mvnw.cmd test "-Dtest=SELECTOR"` after substituting the selector. Do not run the full suite with MySQL credentials or flags active.

### Continuous integration

[Application CI](.github/workflows/ci.yml) runs two independent checks on every pull request targeting main, every main push and every v-prefixed tag push. Feature pushes alone do not run the workflow. Open or update a PR to run it before merge. There are no path filters or job-level change filters. Avoid CI skip directives in commit messages for required checks.

- **Backend CI** uses Temurin 17, the Maven Wrapper and H2. MySQL opt-ins stay off. The build runs Maven clean verify and uploads test XML with names, timings, counts and outcome markers for seven days. Reproduce failures locally for raw diagnostics. The workflow omits system properties and captured output from artifacts.
- **Frontend CI** uses Node 24 and runs npm ci, npm run lint and npm run build in frontend. A failed command fails the job. The npm download cache follows frontend/package-lock.json. Maven caching follows pom.xml.
- The workflow grants read access to repository contents, disables persisted checkout credentials and uses no application secrets. Keep the official actions pinned to reviewed full commit hashes. Check the matching release tag, action.yml runtime and inputs before updating each pin.

### Proposed main ruleset

Pending a successful hosted PR and separate settings approval. Verify the actual check names and GitHub Actions as the source before activating this branch ruleset. See [GitHub ruleset options](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/managing-rulesets/available-rules-for-rulesets).

| Setting | Proposed value |
|---|---|
| Name, target and enforcement | Main safeguards, refs/heads/main only, Active |
| Bypass list | Empty, including repository administrators |
| Require a pull request | On. Zero required approvals. No required code owner or last-push approval |
| Resolve review conversations | Required |
| Require status checks | Backend CI and Frontend CI, both from GitHub Actions |
| Require branch up to date | On. Update a stale PR and rerun checks before merging |
| Restrict deletions and block force pushes | Both on |
| Restrict updates | Off. The PR rule blocks direct pushes while allowing compliant merges |
| Linear history and merge queue | Both off. Keep merge commits available |

A sole maintainer can merge a passing PR after resolving conversations. A failing or missing required check blocks the merge. Keep check names stable. If a rename becomes necessary, coordinate the ruleset change while the previous checks still run.

### Legacy transaction date migration

Applied locally on 2026-12-31. Skip this procedure if the legacy column is absent or already nullable. These instructions cover the verified four-table InnoDB schema only. Require separate approval for each live change.

1. Quiesce all writers and stop Spring Boot. Confirm port 8081 is free and MySQL is listening on 3307. In a new PowerShell session use the commands below. Each -p prompts interactively. Check the server version, strict SQL mode, row counts, CHECKSUM TABLE and SHOW CREATE TABLE for all four tables. Inspect information_schema for indexes, foreign keys, generated columns, checks, triggers, views, routines and events referencing the legacy column. Stop on dependencies, extra objects, a missing owner or any unexpected difference. The old column must be DATE NOT NULL without a default and transaction_date must be DATE NOT NULL.

2. Create a fresh private backup outside Git. Never reuse a filename. Stop on any command error.

```powershell
$ErrorActionPreference = 'Stop'
$stamp = Get-Date -Format yyyyMMdd_HHmmss
$dir = Join-Path $env:USERPROFILE 'ExpenseTrackerBackups'
$file = Join-Path $dir "expense_tracker_pre_date_$stamp.sql"
if ((Test-Path $file) -or (Test-Path "$file.sha256")) { throw 'Backup exists' }
$conn = @('--no-defaults','-h','127.0.0.1','-P','3307','-u','root','-p')
mysqldump @conn --single-transaction --skip-lock-tables --set-gtid-purged=OFF --no-tablespaces --skip-add-drop-table "--result-file=$file" expense_tracker
if ($LASTEXITCODE -or !(Get-Item $file).Length) { throw 'Dump failed' }
$hash = (Get-FileHash $file -Algorithm SHA256).Hash
$leaf = Split-Path $file -Leaf
Set-Content "$file.sha256" "$hash  $leaf" -Encoding ascii -NoNewline
$recovery = "expense_tracker_daterecover_$stamp"
$trial = "expense_tracker_datetest_$stamp"
function Restore-ExpenseCopy($database) {
    if ($database -notin $recovery,$trial) { throw 'Invalid target' }
    if ((Get-Content "$file.sha256") -cne "$((Get-FileHash $file).Hash)  $leaf") { throw 'Digest mismatch' }
    mysql @conn -e "CREATE DATABASE $database CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci"
    if ($LASTEXITCODE) { throw 'Database creation failed' }
    mysql @conn -D $database -e "source $($file.Replace('\','/'))"
    if ($LASTEXITCODE) { throw 'Restore failed' }
}
```

3. Check the dump locally for USE, database-level DDL and schema-qualified statements that could redirect the restore. Do not print or upload its contents. Run `Restore-ExpenseCopy $recovery`, verify it, then run `Restore-ExpenseCopy $trial` and verify again. Keep recovery untouched. For each comparison require identical counts and SHOW CREATE TABLE including indexes and constraints. Compare every field by id with null-safe equality. The following query returns only a mismatch count. Substitute the recovery schema for RECOVERY and connect to the database being checked. Repeat the same pattern for users, categories and expenses with their full column lists from information_schema.columns. Match counts in both copies to catch extra rows.

```sql
SELECT COUNT(*) AS mismatches
FROM RECOVERY.transactions a LEFT JOIN transactions b ON a.id=b.id
WHERE b.id IS NULL OR NOT (
  a.amount <=> b.amount AND a.`date` <=> b.`date`
  AND BINARY a.note <=> BINARY b.note AND BINARY a.title <=> BINARY b.title
  AND a.type <=> b.type AND a.category_id <=> b.category_id
  AND a.user_id <=> b.user_id AND BINARY a.description <=> BINARY b.description
  AND a.transaction_date <=> b.transaction_date
  AND a.created_at <=> b.created_at AND a.updated_at <=> b.updated_at
);
```

4. Connect only to the trial schema and verify SELECT DATABASE() against $trial. Rehearse with a matching expense category and owner. Stop if the SELECT does not return one row with a NULL legacy date and the supplied modern date.

```sql
ALTER TABLE transactions MODIFY COLUMN `date` DATE NULL DEFAULT NULL;
START TRANSACTION;
INSERT INTO transactions
  (amount,type,category_id,user_id,description,transaction_date,created_at,updated_at)
SELECT 1.23,'EXPENSE',id,user_id,'isolated rehearsal','2026-12-31',NOW(6),NOW(6)
FROM categories WHERE type='EXPENSE' ORDER BY id LIMIT 1;
SELECT id,`date`,transaction_date FROM transactions WHERE id=LAST_INSERT_ID();
ROLLBACK;
```

5. Rollback removes only the trial insert. MySQL commits the ALTER implicitly. Verify all rows again and allow only the nullable legacy column and the trial auto-increment advance. Recheck recovery against the original. Present results and obtain confirmation before executing the following exact statement on a still-unmodified original.

```sql
ALTER TABLE expense_tracker.transactions
MODIFY COLUMN `date` DATE NULL DEFAULT NULL;
```

6. Repeat schema and row comparisons immediately and again after startup with Hibernate validation. Physical checksums can change. Require zero logical differences, unchanged keys and a mandatory transaction_date. On failure, stop writes, retain evidence and plan an approved restore from the verified copy. Never automatically overwrite live data.

### Deployment checklist

1. Package the Java service and serve frontend/dist over HTTPS. Proxy /api paths unchanged to the private service, including the Authorization header. Return index.html for client routes only. Serve hashed assets directly and retain previous chunks during rollout. Keep VITE_API_BASE_URL at /api for same-origin use. Any separate origin needs an explicit reviewed CORS policy.
2. Inject a stable signing secret and a least-privileged database account from the deployment secret store. Keep tokens, authorization headers, request bodies and SQL parameters out of logs. Session storage is accessible to page scripts. Use a restrictive Content Security Policy and review script dependencies.
3. Override spring.jpa.hibernate.ddl-auto to validate. Baseline the reviewed schema in Flyway or Liquibase before adopting versioned changes. Verify backups in a separate restore, rehearse migrations on a clone and compare logical rows and constraints. MySQL DDL implicitly commits. Plan recovery independently of transaction rollback.
4. Smoke-test login, isolated ownership, dashboard totals, direct client-route reloads and API error responses in staging. Recheck advisory freshness and accessibility before release.

## Historical backend guide

A RESTful backend application designed to help users manage their income, expenses, transaction categories, and financial reports securely.

The project is being developed using Java, Spring Boot, MySQL, and RESTful architecture, following industry-standard backend development practices.

## Project Objectives

- Develop a scalable RESTful backend application.
- Implement secure user registration and authentication.
- Manage income and expense transactions.
- Organize transactions using categories.
- Generate financial summaries and reports.
- Implement JWT-based authentication and authorization.
- Provide interactive API documentation using Swagger.
- Ensure application reliability through automated and manual testing.

## Technology Stack

| Technology | Purpose |
|---|---|
| Java 17 | Programming language |
| Spring Boot 4.2.0 | Backend framework |
| Spring Framework 7.1.0 | Core application framework |
| Spring Data JPA 4.2.0 | Database operations |
| Hibernate ORM 7.4.15.Final | Object-relational mapping |
| MySQL 8.0.46 | Primary relational database |
| MySQL Connector/J 26.10.0 | JDBC driver |
| H2 Database 2.5.252 | In-memory testing database |
| Spring Security 7.2.0 | Authentication and authorization |
| JJWT 0.12.7 | Token-based authentication |
| BCrypt | Password hashing |
| Maven 3.9.11 | Build and dependency management |
| Lombok | Reduce boilerplate code |
| Jakarta Validation | Input validation |
| JUnit 6.1.3 | Automated testing |
| Mockito 5.24.0 | Mock-based testing |
| Swagger / OpenAPI | API documentation (planned) |
| Postman | Manual API testing |
| Embedded Tomcat 11.0.27 | Servlet container |
| Jackson 3.1.8 | HTTP JSON serialization |
| OWASP Dependency-Check 13.1.0 | Dependency vulnerability scanning |
| Git and GitHub | Version control |

## Features

Implemented: registration, login, JWT-protected profile, BCrypt password hashing, authentication request validation and error responses. Financial APIs and Swagger remain planned.

Phase 4 adds authenticated category create, list, retrieve, update, and delete. Phase 5 adds authenticated transaction management.

- User registration and login
- JWT authentication
- Role-based authorization
- Category management
- Income and expense management
- Transaction filtering and searching
- Monthly financial summaries
- Category-wise expense reports
- Input validation
- Global exception handling
- Swagger API documentation
- Unit and integration testing

## System Requirements

Before running the application, ensure the following are installed:

- Java Development Kit (JDK) 17 or later
- Maven Wrapper (included; standalone Maven is optional)
- MySQL Server
- MySQL Workbench (optional)
- Git
- Postman (for API testing)
- IntelliJ IDEA, Eclipse, or Visual Studio Code

## Getting Started

### 1. Clone the Repository

Clone this repository using its GitHub repository URL.

    git clone https://github.com/sudeepdandavati/expense-tracker-api.git

Navigate to the project directory.

### 2. Verify Java and Maven

    java -version
    .\mvnw.cmd --version

### 3. Configure MySQL Database

Start the MySQL server and execute the following SQL command using MySQL Workbench or the MySQL command-line client.

    CREATE DATABASE IF NOT EXISTS expense_tracker_phase2 CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

### 4. Database Configuration

The application configuration is located at:

    src/main/resources/application.properties

Current local development configuration:

| Property | Value |
|---|---|
| Database name | expense_tracker_phase2 (local development; fallback: expense_tracker) |
| Database host | localhost |
| MySQL port | 3307 |
| Application port | 8081 |
| Database username | root (default) |
| Database password | Environment variable |
| Hibernate DDL mode | update |
| Connection pool | HikariCP |

The application uses the following configuration:

    spring.application.name=expense-tracker-api

    server.port=8081

    spring.datasource.url=${DB_URL:jdbc:mysql://localhost:3307/expense_tracker}
    spring.datasource.username=${DB_USERNAME:root}
    spring.datasource.password=${DB_PASSWORD:}

    spring.datasource.hikari.connection-timeout=5000
    spring.datasource.hikari.initialization-fail-timeout=5000

    spring.jpa.hibernate.ddl-auto=update
    spring.jpa.show-sql=${SQL_SHOW:false}
    spring.jpa.open-in-view=false

    app.jwt.secret=${JWT_SECRET}
    app.jwt.expiration-ms=${JWT_EXPIRATION_MS:3600000}

Update the MySQL port if your local MySQL installation uses a different port, such as 3306.

### 5. Configure Environment Variables

For Windows PowerShell:

    $env:DB_URL = "jdbc:mysql://localhost:3307/expense_tracker_phase2"
    $env:DB_USERNAME = "root"

    $env:DB_PASSWORD = [System.Net.NetworkCredential]::new("", (Read-Host "Enter MySQL password" -AsSecureString)).Password

Enter your actual MySQL password when prompted.

Database credentials must not be hardcoded or committed to GitHub.

For Phase 3 manual testing, create a separate schema and select it explicitly:

```sql
CREATE DATABASE IF NOT EXISTS expense_tracker_auth_manual
CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

```powershell
$env:DB_URL = "jdbc:mysql://localhost:3307/expense_tracker_auth_manual"
$key = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($key)
$env:JWT_SECRET = [Convert]::ToBase64String($key)
$rng.Dispose()
$env:JWT_EXPIRATION_MS = "3600000"
```

Keep the JWT secret private. Use the same key across restarts if existing tokens must remain valid; generating a new key invalidates tokens signed with the previous key. Configure these variables in the terminal used to launch the application.

The JWT configuration above is required for application startup with either development schema.

### 6. Build the Application

    .\mvnw.cmd clean verify

Expected result:

    BUILD SUCCESS

### 7. Run the Application

    .\mvnw.cmd spring-boot:run

The application will be available at:

    http://localhost:8081

### 8. Run the Packaged Application

After successfully building the project, the executable JAR file will be generated inside the target directory.

    java -jar target/expense-tracker-api-0.0.1-SNAPSHOT.jar

Ensure the database and JWT environment variables are configured before running the JAR file.

## Application Architecture

The project follows a layered backend architecture. Authentication and category controllers and services are implemented; transaction and report APIs are planned for later phases.

    Client / Postman / Swagger
                |
                v
        Spring Security / JWT Filter
                |
                v
        Controller Layer
                |
                v
          Service Layer
                |
                v
        Repository Layer
                |
                v
          JPA / Hibernate
                |
                v
          MySQL Database

This architecture separates HTTP request handling, business logic, and database operations.

## Project Structure Overview

    expense-tracker-api/
    |
    |-- src/
    |   |-- main/
    |   |   |-- java/com/expensetracker/
    |   |   |   |-- config/
    |   |   |   |-- controller/
    |   |   |   |-- dto/
    |   |   |   |-- entity/
    |   |   |   |-- exception/
    |   |   |   |-- mapper/
    |   |   |   |-- repository/
    |   |   |   |-- security/
    |   |   |   |-- service/
    |   |   |   |-- util/
    |   |   |   |-- validation/
    |   |   |   |-- ExpenseTrackerApplication.java
    |   |   |
    |   |   |-- resources/
    |   |       |-- application.properties
    |   |
    |   |-- test/
    |       |-- java/
    |       |-- resources/
    |
    |-- postman/
    |-- scripts/
    |-- pom.xml
    |-- mvnw
    |-- mvnw.cmd
    |-- .gitignore
    |-- README.md

The package structure will evolve as development progresses.

## Database Design

The implemented database design contains three primary entities:

| Entity | Description |
|---|---|
| User | Stores user account information |
| Category | Stores income and expense categories |
| Transaction | Stores financial transactions |

Implemented relationships:

- One user can have multiple categories.
- One user can have multiple transactions.
- One category can contain multiple transactions.

### Phase 2 entities (implemented)

| Table | Entity | Notes |
|---|---|---|
| `users` | `User` | Unique `email`, `Role` enum (default `USER`), BCrypt password hashing |
| `categories` | `Category` | Unique `(user_id, name, type)` |
| `transactions` | `Transaction` | `BigDecimal` amount (`precision=15`, `scale=2`), `@Positive` |

Enums: `Role` (`USER`, `ADMIN`), `TransactionType` (`INCOME`, `EXPENSE`).

Repositories: `UserRepository`, `CategoryRepository`, `TransactionRepository` under `com.expensetracker.repository`.

### Phase 2 — Database design and JPA entities

#### Implemented features

- User, Category, and Transaction JPA entities
- `Role` and `TransactionType` enums
- One-to-many and many-to-one entity relationships
- Spring Data JPA repository interfaces
- Unique email constraint on `users`
- User-specific category uniqueness: `UNIQUE (user_id, name, type)`
- Foreign key constraints and database indexes
- `BigDecimal`-based financial amounts (`DECIMAL(15,2)` mapping)
- Hibernate `@CreationTimestamp` / `@UpdateTimestamp`
- User-scoped repository queries
- H2-based repository integration tests (`@DataJpaTest`)

**Deferred to later phases (by design):** service-layer checks that a transaction’s category belongs to the same user and that transaction type matches category type (Phases 4–5). Optional future hardening: MySQL `CHECK (amount > 0)` in addition to `@Positive`.

#### MySQL verification (manual)

Phase 2 automated repository tests use H2. For local MySQL verification, create the clean schema described in Getting Started, configure `JWT_SECRET` as described in Getting Started, then run the following in PowerShell:

```powershell
$env:DB_URL = "jdbc:mysql://localhost:3307/expense_tracker_phase2"
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new("", (Read-Host "Enter MySQL password" -AsSecureString)).Password
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--spring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true"
```

In MySQL Workbench, connect to localhost:3307 and inspect `expense_tracker_phase2`. Use semicolons rather than the MySQL CLI-specific `\\G` terminator.

| Check | Status (Dec 2026) |
|---|---|
| MySQL connectivity and Spring Boot startup | Verified |
| Tables: users, categories, transactions | 3/3 verified |
| Column counts: users 7, categories 7, transactions 9 | 23/23 verified by count |
| Foreign keys: categories.user_id, transactions.user_id, transactions.category_id | 3/3 verified |
| Unique email and category (user_id, name, type) | 2/2 verified |
| Transaction amount DECIMAL(15,2), NOT NULL | Verified |
| Index entries | 17 rows; detailed index verification reported complete |
| Configurable DB_URL | Verified in local PowerShell session |

The original `expense_tracker` schema has legacy tables and mismatched mappings. Preserve it; use the clean schema for development. Set DB_URL again in each new PowerShell session. The SQL verification script should target the clean schema.

## Phase 3 — Authentication API

| Method | Endpoint | Authentication | Success |
|---|---|---|---|
| POST | `/api/auth/register` | Public | 201 Created |
| POST | `/api/auth/login` | Public | 200 OK |
| GET | `/api/auth/me` | Bearer JWT | 200 OK |

Registration accepts `name`, `email`, and `password`. Login accepts `email` and `password` and returns `accessToken`, `tokenType` (`Bearer`) and `expiresIn` (seconds; default 3600). The profile response contains account details, role and timestamps, without a password or hash. New accounts receive the `USER` role.

Example registration body (disposable test account):

```json
{"name":"Test User","email":"test@example.com","password":"ExampleTest123!"}
```

For login, send the same email and password as JSON. For the profile request, set `Authorization: Bearer <accessToken>`. Do not include the literal angle brackets or a second Bearer prefix.

### Postman verification

| Scenario | Expected HTTP status | Reported result |
|---|---|---|
| Successful registration | 201 | PASS |
| Duplicate registration | 409 | PASS |
| Invalid registration | 400 | PASS |
| Successful login | 200 | PASS |
| Incorrect password | 401 | PASS |
| Profile with valid JWT | 200 | PASS |
| Profile without JWT | 401 | PASS |

Use collection variables `baseUrl` and `accessToken`. Store the login response token for subsequent requests; clear it before sharing or exporting the collection. Use a fresh test email for each registration run, retaining the same resolved email for login and duplicate registration.

### MySQL manual verification

Schema: `expense_tracker_auth_manual`.

| Check | Observed result |
|---|---|
| Active Workbench schema | expense_tracker_auth_manual |
| Registered users | 1 at original Phase 3 verification (historical snapshot) |
| Stored role | USER |
| Password storage | BCrypt-format value, length 60 |
| Duplicate email query | 0 rows |
| Stored email normalization | PASS |

The BCrypt format check is not a cryptographic verification of password matching. Successful login provides additional functional evidence. Manual checks do not replace automated security and regression tests.

## Phase 4 — Category Management API

Phase 4 adds owner-scoped category management for authenticated users. Each category belongs to one user and has a name, a transaction type (`INCOME` or `EXPENSE`), an optional description, and timestamps. The API never accepts a user id in the request body. Ownership comes from the JWT principal.

### Endpoints

| Method | Endpoint | Authentication | Success |
|---|---|---|---|
| POST | `/api/categories` | Bearer JWT | 201 Created |
| GET | `/api/categories` | Bearer JWT | 200 OK |
| GET | `/api/categories/{id}` | Bearer JWT | 200 OK |
| PUT | `/api/categories/{id}` | Bearer JWT | 200 OK |
| DELETE | `/api/categories/{id}` | Bearer JWT | 204 No Content |

`POST` and `PUT` require `Content-Type: application/json`. `GET /api/categories` accepts an optional `type` query parameter. Category ids must be canonical positive decimals: no sign, no leading zero, and no value above `Long.MAX_VALUE`. Values such as `0`, `01`, `+1`, and `1.5` are rejected with HTTP 400.

Create example (disposable local test data):

```json
{"name":"Food","type":"EXPENSE","description":"Daily food and restaurant expenses"}
```

Successful create or update response:

```json
{
  "id": 1,
  "name": "Food",
  "type": "EXPENSE",
  "description": "Daily food and restaurant expenses",
  "createdAt": "2026-12-16T10:00:00",
  "updatedAt": "2026-12-16T10:00:00"
}
```

A missing or blank description is stored as `null` and omitted from the JSON response. The response does not include `userId`, owner email, password, or other account fields. Successful create returns `Location: /api/categories/{id}`.

`PUT` is a full replacement. The request must include `name` and `type`. Omitting `description`, sending `null`, or sending a blank description clears the stored description.

List responses are a JSON array of the same category objects. An empty list is `[]`.

### JWT authentication

All five category endpoints require a valid Bearer token from `POST /api/auth/login`. Send:

```
Authorization: Bearer <accessToken>
```

Do not include the literal angle brackets or a second Bearer prefix. Missing, malformed, expired, or otherwise invalid tokens return HTTP 401 with message `Authentication is required` and `WWW-Authenticate: Bearer`. Registration and login remain public.

### Ownership

Reads and writes are limited to the authenticated owner. Another user's category id is treated as not found and returns HTTP 404 with message `Category not found`. The API does not reveal whether that id exists for a different user. `ADMIN` and `USER` accounts follow the same owner-scoped rules.

### Name and description normalization

Before validation and persistence, surrounding Unicode whitespace and space characters are removed from `name` and `description`. That includes ordinary spaces, tabs, line breaks, and characters such as non-breaking space (`U+00A0`) and ideographic space (`U+3000`). Internal spaces are preserved. Format characters such as `U+200B` and `U+FEFF` are kept. The API does not lowercase names, collapse internal spaces, or apply Unicode NFC/NFKC normalization.

- Name: required after normalization; maximum 100 Java UTF-16 code units.
- Description: optional; blank or whitespace-only values become `null`; maximum 255 Java UTF-16 code units after normalization.

### Strict JSON validation

Category `name` and `description` accept only JSON strings or JSON `null`. Numbers, booleans, arrays, and objects are rejected as malformed JSON. Numeric-looking strings such as `"123"` and boolean-looking strings such as `"true"` remain valid strings.

Category `type` accepts only the JSON strings `INCOME` and `EXPENSE`. Lowercase names, numeric tokens, booleans, arrays, and objects are rejected. JSON `null` or a missing `type` fails Bean Validation.

Malformed JSON returns HTTP 400 with message `Malformed JSON request body` and an empty `fieldErrors` array. Bean Validation failures return HTTP 400 with message `Validation failed` and field-level errors.

### Duplicate prevention and collation

A user cannot have two categories with the same name and type. The service check is case-insensitive. The same name is allowed for the other type, and different users may use the same name and type.

The MySQL schema uses `utf8mb4_unicode_ci`. Under that collation, `Food` equals `food`, `Cafe` equals `Café`, and trailing spaces can compare equal because of PAD SPACE. The unique constraint is `uk_categories_user_name_type` on `(user_id, name, type)`. Application normalization does not itself treat `Cafe` and `Café` as the same string; MySQL collation can still treat them as duplicates. H2 tests do not reproduce MySQL Unicode collation.

A duplicate create or update returns HTTP 409 with message `Category with this name and type already exists`.

### Filtering and sorting

`GET /api/categories` returns the caller's categories ordered by name, then id. `GET /api/categories?type=INCOME` or `type=EXPENSE` filters by exact type. Any other `type` value, including an empty value or repeated `type` parameters, returns HTTP 400 with message `Invalid request parameter`.

On H2, name order follows code-point order. On MySQL, order follows `utf8mb4_unicode_ci`. Do not assume the two databases sort every Unicode name identically.

### Referenced categories

A category referenced by any transaction cannot be deleted. The API returns HTTP 409 with message `Category cannot be deleted because it is used by transactions`.

A referenced category cannot change type. The API returns HTTP 409 with message `Category type cannot be changed because it is used by transactions`. The type-change check runs before the duplicate name/type check. Unused categories can still be renamed or deleted.

The database foreign key remains a backstop if a delete bypasses the service. Transaction writes preserve that foreign key and do not rely on cascade delete.

### Concurrency, isolation, and locking

Create, update, and delete use `READ_COMMITTED` when the service method starts the transaction. The lock order is the owning user row, then the owned category row. Concurrent duplicate creates for the same owner, name, and type persist one category; the other request receives HTTP 409.

These locks do not make direct SQL writes safe. Transaction writes that change a category reference, or that depend on category type, use the same owner-then-category lock order. When more than one category is locked, lock category ids in ascending order.

### Error responses

Error bodies contain `timestamp`, `status`, `error`, `message`, `path`, and `fieldErrors`.

| Status | Typical category cause |
|---|---|
| 400 | Validation failure, malformed JSON, invalid id, or invalid `type` filter |
| 401 | Missing or invalid JWT |
| 404 | Unknown id or another user's category |
| 409 | Duplicate name and type, or referenced category delete/type change |
| 415 | Request body is not JSON |

Unexpected failures return HTTP 500 with message `An unexpected error occurred` and do not include stack traces or SQL text.

### Manual database and Postman collection

Use a dedicated manual schema. Do not point the collection at `expense_tracker_category_it`, `expense_tracker_auth_it`, or a shared development schema that already contains the Phase 4 test users.

```sql
CREATE DATABASE IF NOT EXISTS expense_tracker_category_manual
CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

```powershell
$env:DB_URL = "jdbc:mysql://localhost:3307/expense_tracker_category_manual"
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new("", (Read-Host "Enter MySQL password" -AsSecureString)).Password
```

Configure `JWT_SECRET` as described in Getting Started, then start the application on port 8081.

Import `postman/Expense Tracker API - Phase 4 Categories.postman_collection.json`. The collection uses schema v2.1.0, seven folders, and 30 requests.

Safe collection defaults:

| Variable | Default |
|---|---|
| `baseUrl` | `http://localhost:8081` |
| `userAEmail` | `phase4-user-a@example.com` |
| `userBEmail` | `phase4-user-b@example.com` |
| `testPassword` | dummy local test password |
| `tokenA`, `tokenB` | empty |
| `expenseCategoryId`, `incomeCategoryId`, `userBCategoryId`, `sameNameCategoryId` | empty |

A complete sequential run requires a fresh `expense_tracker_category_manual` schema, or isolated fresh fixtures that do not already contain those two emails or the categories created by PM05–PM10. Existing users cause registration to fail with HTTP 409. Existing categories can change later list, duplicate, and delete results. This documentation does not instruct anyone to drop or destroy an existing database. Create a new schema, or use unused fixture emails, when a previous run must be preserved.

Run the requests in order from PM01 through PM30. Login scripts store `tokenA` and `tokenB` only after a successful login response. Create scripts store category ids only after HTTP 201 and a positive id.

| ID | Request | Expected |
|---|---|---|
| PM01 | Register User A | 201 |
| PM02 | Register User B | 201 |
| PM03 | Login User A and store `tokenA` | 200 |
| PM04 | Login User B and store `tokenB` | 200 |
| PM05 | Create User A expense category `Food` | 201 |
| PM06 | Create User A income category `Salary` | 201 |
| PM07 | Create duplicate `Food` / `EXPENSE` | 409 |
| PM08 | Create case-insensitive duplicate `fOoD` / `EXPENSE` | 409 |
| PM09 | Create `Food` / `INCOME` | 201 |
| PM10 | User B creates `Food` / `EXPENSE` | 201 |
| PM11 | List User A categories | 200 |
| PM12 | List User B categories | 200 |
| PM13 | Filter User A income categories | 200 |
| PM14 | Filter User A expense categories | 200 |
| PM15 | Invalid `type=INVALID` filter | 400 |
| PM16 | Retrieve User A expense category | 200 |
| PM17 | Retrieve nonexistent category | 404 |
| PM18 | Update User A expense category | 200 |
| PM19 | Update with a blank name | 400 |
| PM20 | Update to a duplicate name and type | 409 |
| PM21 | Update nonexistent category | 404 |
| PM22 | Delete User A `Food` / `INCOME` category | 204 |
| PM23 | Delete nonexistent category | 404 |
| PM24 | Retrieve the deleted category | 404 |
| PM25 | List categories with no JWT | 401 |
| PM26 | List categories with the invalid token `invalid.jwt.token` | 401 |
| PM27 | User A retrieves User B's category | 404 |
| PM28 | User A updates User B's category | 404 |
| PM29 | User A deletes User B's category | 404 |
| PM30 | User B confirms the category is unchanged | 200 |

PM25 uses no authentication. PM26 uses Bearer authentication with the literal invalid token `invalid.jwt.token` and does not include a second Bearer prefix in the token value. PM27, PM28, and PM29 use User A's token against User B's category. PM30 uses User B's token.

All 30 manual Postman requests passed during the completed manual testing session. The five category API endpoints were exercised through that collection. The exported collection was then sanitized. Seven folders and 30 requests were preserved. Authentication token and category ID variables are empty. The sanitized collection was not re-executed. Static collection validation is not an executed collection-runner result. A complete sequential collection run requires fresh isolated fixtures.

Before exporting or committing the collection, clear `tokenA` and `tokenB`. Do not save real JWTs, signing secrets, private keys, or database passwords in collection variables, request headers, scripts, or example responses. The dummy `testPassword` value is a local test credential only.

### Read-only MySQL verification

After a completed manual run, execute `scripts/verify-mysql-category-readonly.sql`. The script selects `expense_tracker_category_manual` and uses only `USE` and `SELECT`.

It reports:

1. The active database.
2. User A and User B, without password or password-hash columns.
3. Categories owned by those users, including owner email and timestamps.
4. Whether category id 3 from the completed manual run is absent after deletion.
5. Whether category id 4 from the completed manual run remains User B's `Food` / `EXPENSE` category.
6. Duplicate groups by `user_id`, `name`, and `type`.

Ids 3 and 4 belong to that completed manual run. Later runs can assign different ids. Adjust those literals before reuse. The script does not insert, update, delete, or alter data.

### MySQL integration and concurrency tests

Standard `.\mvnw.cmd clean verify` uses H2 and skips live MySQL tests. Category MySQL tests require `MYSQL_CATEGORY_IT=true` and the isolated schema `expense_tracker_category_it`. They refuse `MYSQL_IT=true` at the same time, URL parameters, and any other database name, including the manual schema.

```sql
CREATE DATABASE IF NOT EXISTS expense_tracker_category_it
CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

```powershell
Remove-Item Env:MYSQL_IT -ErrorAction SilentlyContinue
$env:MYSQL_CATEGORY_IT = "true"
$env:DB_URL = "jdbc:mysql://localhost:3307/expense_tracker_category_it"
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new("", (Read-Host "Enter MySQL password" -AsSecureString)).Password
.\mvnw.cmd "-Dtest=CategoryMySqlIntegrationTest,CategoryMySqlConcurrencyIntegrationTest" test
```

The category safety initializer runs before datasource startup. It accepts only `jdbc:mysql://localhost:3307/expense_tracker_category_it` and non-destructive Hibernate DDL modes. Authentication MySQL tests continue to use `MYSQL_IT=true` and `expense_tracker_auth_it`.

Clear the category integration variables afterwards:

```powershell
Remove-Item Env:MYSQL_CATEGORY_IT, Env:DB_URL, Env:DB_USERNAME, Env:DB_PASSWORD -ErrorAction SilentlyContinue
```

### Phase 4 automated test evidence

Final feature-branch regression results from December 19, 2026. These figures come from three separate executions. They are not 530 tests passing in one Maven execution.

Standard Maven `clean verify`:

| Result | Value |
|---|---|
| Tests discovered | 530 |
| Passed | 502 |
| Intentionally skipped | 28 |
| Failures | 0 |
| Errors | 0 |
| Maven exit code | 0 |
| Build | BUILD SUCCESS |
| Duration | 45.392 seconds |

The 28 skipped tests are 6 authentication MySQL tests, 11 category MySQL integration tests, and 11 category MySQL concurrency tests.

Category MySQL regression:

| Suite | Passed | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|
| `CategoryMySqlIntegrationTest` | 11 | 0 | 0 | 0 |
| `CategoryMySqlConcurrencyIntegrationTest` | 11 | 0 | 0 | 0 |
| **Total** | **22** | **0** | **0** | **0** |

Maven exit code: 0. Duration: 13.971 seconds.

Authentication MySQL regression:

| Suite | Passed | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|
| `MySqlAuthIntegrationTest` | 6 | 0 | 0 | 0 |

Maven exit code: 0. Duration: 11.053 seconds.

Combined results across the three separate executions: 530 automated tests passed, zero failures, zero errors. All 28 intentionally skipped MySQL tests passed in their dedicated executions.

The expanded Phase 4 automated count is distinct from the original 125-case project roadmap. No mapping between those counts is claimed here.

### MySQL fixture cleanup

After the final regression, both isolated integration databases were verified:

| Database | Users | Categories | Transactions |
|---|---:|---:|---:|
| `expense_tracker_category_it` | 0 | 0 | 0 |
| `expense_tracker_auth_it` | 0 | 0 | 0 |

The six database-related environment variables were cleared. The manual Postman database `expense_tracker_category_manual` was preserved.

### Executable JAR packaging

The executable artifact `target/expense-tracker-api-0.0.1-SNAPSHOT.jar` was generated successfully on December 19, 2026, at 23:45:33 IST. Size: 61,498,117 bytes. The Phase 4 final executable JAR smoke test has not been performed.

## Testing

The project uses JUnit 6 and Spring Boot Test for automated testing.

The H2 test profile isolates standard database tests from the primary MySQL database. Opt-in authentication MySQL tests use `expense_tracker_auth_it`; manual authentication verification uses `expense_tracker_auth_manual`. Opt-in category MySQL tests use `expense_tracker_category_it`; manual category verification uses `expense_tracker_category_manual`.

Run automated tests:

    .\mvnw.cmd test

Run complete build verification:

    .\mvnw.cmd clean verify

### Phase 1 Test Results

| Test ID | Test Description | Test Type | Status |
|---|---|---|---|
| TC01 | Maven build verification | Automated | PASS |
| TC02 | Spring Boot application startup | Manual | PASS |
| TC03 | MySQL database connectivity | Manual | PASS |
| TC04 | Invalid database credentials | Manual | PASS |
| TC05 | Spring Boot context loading | Automated | PASS |

### Phase 2 automated test results (TC06–TC15)

| Test ID | Description | Status |
|---|---|---|
| TC06 | Save valid user | PASS |
| TC07 | Reject duplicate email | PASS |
| TC08 | Find user by email | PASS |
| TC09 | Save valid category | PASS |
| TC10 | Reject duplicate category | PASS |
| TC11 | Retrieve user-specific categories | PASS |
| TC12 | Save income transaction | PASS |
| TC13 | Save expense transaction | PASS |
| TC14 | Reject invalid transaction amount | PASS |
| TC15 | Verify relationships and user-specific transactions | PASS |

| Test group | Tests | Passed |
|---|---|---|
| Application context (TC05) | 1 | 1 |
| User repository | 3 | 3 |
| Category repository | 3 | 3 |
| Transaction repository | 4 | 4 |
| **Total** | **11** | **11** |

Phase 2 release baseline (Windows): `.\mvnw.cmd clean verify` → **BUILD SUCCESS**, Tests run: 11, Failures: 0, Errors: 0, Skipped: 0.

### Phase 3 automated test results

Final verification date: December 16, 2026 (Spring Boot 4.2.0, after DevTools removal).

| Test suite | Reported tests | Passed | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|---:|
| Standard Maven regression | 95 | 89 | 0 | 0 | 6 |
| Separate MySQL integration execution | 6 | 6 | 0 | 0 | 0 |
| **Combined unique test cases** | **95** | **95** | **0** | **0** | **0 remaining** |

- Standard Maven build: **BUILD SUCCESS** (21.723 seconds).
- MySQL integration execution: **BUILD SUCCESS** (10.654 seconds).
- All 11 previous automated regression tests and 84 additional Phase 3 tests passed across the two executions.
- All seven manual Postman scenarios passed on Spring Boot 4.2.0 before DevTools removal.
- Real database integration verified against MySQL 8.0.46.

The 95 automated cases are distinct from the original 125-case project roadmap; Phase 3 roadmap mapping is pending.

#### Run MySQL integration tests (opt-in)

The standard `.\mvnw.cmd clean verify` command skips six MySQL integration tests unless `MYSQL_IT=true` is set. Run the following separately using only the isolated integration schema. Do not use the manual or legacy database.

Create the schema in MySQL Workbench:

```sql
CREATE DATABASE IF NOT EXISTS expense_tracker_auth_it
CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

In PowerShell, from the repository root:

```powershell
Remove-Item Env:SPRING_DATASOURCE_URL -ErrorAction SilentlyContinue
$env:MYSQL_IT = "true"
$env:DB_URL = "jdbc:mysql://localhost:3307/expense_tracker_auth_it"
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new("", (Read-Host "Enter MySQL password" -AsSecureString)).Password
.\mvnw.cmd "-Dtest=MySqlAuthIntegrationTest" test
```

Expected: 6 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS.

The `mysql-it` profile uses a test-only signing key. The safety initializer checks the approved JDBC URL and rejects destructive Hibernate DDL modes. The tests cover database identity, normalized email and BCrypt password matching, duplicate registration, constraint detection, login and JWT generation, and concurrent registration. Test-created records are cleaned up after each test.

After testing, clear the integration environment variables:

```powershell
Remove-Item Env:MYSQL_IT, Env:DB_URL, Env:DB_USERNAME, Env:DB_PASSWORD -ErrorAction SilentlyContinue
```

### Database Failure Handling

The application has been tested using invalid MySQL credentials.

The verified behaviour is:

- Invalid credentials are rejected.
- Database connection initialization fails.
- Hibernate initialization fails.
- Tomcat shuts down.
- Application startup is unsuccessful.

The application starts successfully when valid database credentials are restored.

## Development Roadmap

| Phase | Description | Status |
|---|---|---|
| Phase 1 | Environment and project setup | Completed |
| Phase 2 | Database design, entities and repositories | Completed (v0.2.0) |
| Phase 3 | JWT authentication and authorization | Completed and released (`v0.3.0`) |
| Phase 4 | Category management API | Implemented; final feature-branch regression and OWASP verification completed; Git review, merge, JAR smoke test, and `v0.4.0` pending |
| Phase 5 | Expense and transaction management API | Implemented; standard and dedicated MySQL regression passed; final Git review and release pending |
| Phase 6 | Reports and dashboard APIs | Pending |
| Phase 7 | Validation, exception handling and Swagger | Pending |
| Phase 8 | Comprehensive testing | Pending |
| Phase 9 | Deployment and documentation | Pending |

## Historical project progress

- Development phases completed and released: 3 of 9 (`v0.1.0`, `v0.2.0`, `v0.3.0`)
- Previously confirmed roadmap test cases: 15 of 125 (Phase 1 TC01–TC05 and Phase 2 TC06–TC15; includes manual checks; Phase 3 mapping pending)
- Phase 3 automated regression: 95 tests passed across standard and dedicated MySQL executions
- Phase 4 automated regression: 530 tests passed across three separate executions (502 in standard `clean verify`, plus 28 dedicated MySQL tests)
- The Phase 4 automated count is not combined with the original 125-case roadmap
- Phase 3 dependency scan: 0 reported vulnerabilities, 0 suppressions (December 16, 2026)
- Phase 4 dependency scan: 0 detected vulnerabilities, 0 suppressions in the verified December 20, 2026 report
- Current phase: Phase 4 category management — release preparation
- Overall status: In development
- Phase 4 remaining release tasks: final Git and source security review, commit, feature-branch push, pull request creation and merge, main-branch regression, executable JAR smoke test, and annotated `v0.4.0` tag creation and push

## Troubleshooting

### MySQL Connection Failure

Ensure that:

- MySQL Server is running.
- The configured MySQL port is correct.
- The database selected by `DB_URL` exists; use `expense_tracker_phase2` for local development.
- Valid database credentials are configured.

### Port Already in Use

The application currently runs on port 8081.

If the port is occupied, change the server.port property in application.properties or stop the conflicting application.

### Authentication Errors

- `401 Unauthorized`: log in again, check token expiry and use a single Bearer authorization header.
- `409 Conflict`: use a new email when registering a new account.
- `400 Bad Request`: check request fields and validation requirements.
- If startup fails due to JWT configuration, check that `JWT_SECRET` is a valid Base64-encoded key of at least 32 bytes and the expiration is positive.

The root URL is not a frontend homepage. Use the documented REST endpoints.

### Maven Wrapper

Use the project wrapper for consistent builds:

    .\mvnw.cmd clean verify
    .\mvnw.cmd spring-boot:run

## Security Practices

- Store database credentials in environment variables.
- Never commit passwords, tokens, or secret keys.
- Use BCrypt password hashing for registered users.
- Use JWT-based authentication for protected endpoints.
- Validate incoming request data.
- Enforce user-specific category and transaction ownership.
- Keep dependencies updated and repeat vulnerability scans before releases.
- Use HTTPS, least-privilege database accounts and managed secrets for deployment; local root credentials and Hibernate update mode are development settings.

## Dependency Security and Framework Migration

JJWT 0.12.7 remains affected by [CVE-2026-142242](https://github.com/advisories/GHSA-j78m-9g88-c867). The API accepts uncompressed HS256 signed tokens and disables decompression with `.zip().clear().and()` in `JwtService`. This application-level mitigation leaves the dependency advisory open.

### Historical dependency scan

During Phase 3, OWASP Dependency-Check identified dependency vulnerability findings in the original Spring Boot 3.4.1 configuration. The project was upgraded in two stages to Spring Boot 4.2.0 while retaining Java 17 and JJWT 0.12.6.

| Scan stage | Dependencies scanned | Unique | Flagged dependencies | Findings | Suppressed |
|---|---:|---:|---:|---:|---:|
| Spring Boot 3.4.1 (baseline) | 78 | 49 | 10 | 138 | 0 |
| Spring Boot 3.5.16 (intermediate) | 78 | 50 | 7 | 50 | 0 |
| Spring Boot 4.2.0 (with DevTools) | 94 | 52 | 1 | 1 | 0 |
| **Spring Boot 4.2.0 (final)** | **92** | **50** | **0** | **0** | **0** |

The final report was generated on December 16, 2026 at 17:27:50 IST using OWASP Dependency-Check 13.1.0. Reported findings decreased by 100% (138 to 0), without vulnerability suppression. This measures scanner findings, not overall application risk or the number of exploitable vulnerabilities.

### Migration changes

- Updated the Spring Boot parent and adopted the modular Web MVC and JPA test starters.
- Migrated HTTP JSON handling and relevant tests to Jackson 3 (`tools.jackson.databind`); JJWT retains its Jackson 2 runtime integration.
- Updated Spring Boot test annotation imports and the `DaoAuthenticationProvider` constructor usage.
- Removed Spring Boot DevTools, an unnecessary development dependency. The remaining finding, CVE-2022-31691, concerned Spring Tools IDE extensions rather than the Maven DevTools artifact, based on the affected products listed in the advisory. No suppression rule was added.
- Rebuilt the executable JAR and passed all 95 automated tests across standard and MySQL executions after DevTools removal. Seven manual Postman scenarios also passed on Boot 4.2.0 before removal.

### Reproduce the dependency security scan

Request an NVD API key from [NVD](https://nvd.nist.gov/developers/request-an-api-key). In Windows PowerShell, from the repository root, configure it without printing or committing the key. The cache directory below is an example local path; choose a writable directory with sufficient disk space.

```powershell
$env:NVD_API_KEY = [System.Net.NetworkCredential]::new("", (Read-Host "Enter NVD API key" -AsSecureString)).Password
New-Item -ItemType Directory -Force "D:\owasp-data" | Out-Null
.\mvnw.cmd -B "-Dstyle.color=never" `
    org.owasp:dependency-check-maven:13.1.0:check `
    "-DnvdApiKeyEnvironmentVariable=NVD_API_KEY" `
    "-DdataDirectory=D:\owasp-data" `
    "-DfailBuildOnCVSS=7" `
    "-Dformat=HTML"
$LASTEXITCODE
```

The recommended release gate fails on detected CVSS scores of 7.0 or higher. Earlier comparison scans used a threshold of 11 for reporting only. The final HTML report and a subsequent exit code of 0 were observed; the original final scan command and console output have not yet been independently confirmed. The gate is invoked explicitly by the command above; it is not claimed to be integrated into the normal Maven lifecycle or CI.

Open `target/dependency-check-report.html` and review the findings and analyzer warnings. Back up the report outside `target` before running Maven clean. Clear the key from the current shell when finished:

```powershell
Remove-Item Env:NVD_API_KEY -ErrorAction SilentlyContinue
```

### Phase 4 dependency security verification

Phase 4 introduced no Maven dependency configuration changes. The Phase 3 security baseline above is preserved. The verified Phase 4 report maintained zero detected vulnerabilities.

Original verified Phase 4 scan:

| Item | Value |
|---|---|
| Date | December 20, 2026 |
| Completion time | 16:24:05 IST |
| OWASP Dependency-Check | 13.1.0 |
| Dependencies scanned | 92 |
| Unique dependencies | 50 |
| Vulnerable dependencies | 0 |
| Detected vulnerabilities | 0 |
| Suppressed vulnerabilities | 0 |
| Maven exit code | 0 |
| Build | BUILD SUCCESS |
| Duration | 42.538 seconds |
| HTML report size | 621,401 bytes |

The verified report was backed up outside the Git repository at `D:\owasp-reports\phase4-final-zero-vulnerabilities.html`. SHA-256: `06A3173337D02F9544FCACEF26EE9BDD923037772174244C0B03A64B0FFEDFDE`. The original and backup SHA-256 hashes matched.

A confirmation scan completed on December 20, 2026, at 16:28:28 IST. Duration: 12.238 seconds. BUILD SUCCESS. CVSS failure threshold: 7.0. NVD cache directory: `D:\owasp-data`. HTML report format. The NVD CVE Analyzer, Known Exploited Vulnerability Analyzer, and RetireJS Analyzer completed. The NVD update was skipped because it had completed within the preceding 240 minutes. Other vulnerability data updates were skipped within their configured freshness intervals. Sonatype OSS Index Analyzer was disabled because authentication credentials were missing. Scanner runtime deprecation and lenient math warnings were non-blocking.

The confirmation scan's report counts have not been independently inspected. The zero-vulnerability metrics above are attributed only to the original verified report. Not every vulnerability analyzer was available. Zero detected dependency vulnerabilities does not guarantee complete application security. Dependency-Check is executed manually and is not currently integrated into CI.

Reproduce the scan with the PowerShell command above. Enter the NVD API key securely and clear it afterwards. Do not commit API keys, database passwords, JWT signing secrets, or live tokens.

### Security assessment limitations

- Zero reported findings is a point-in-time scanner result, not a guarantee that the application is vulnerability-free.
- Sonatype OSS Index analysis was disabled in earlier Phase 3 scans because credentials were unavailable; its status in the Phase 3 final scan is unconfirmed.
- Dependency scanning does not replace source-code review, authorization testing, deployment hardening or future vulnerability monitoring.
- The final Phase 3 report and POM were backed up locally outside the repository.
- Phase 3 was completed and merged into `main` through pull request #2. Merge commit: `54aacf19e324d890cd5bf52651e19823626bcbca`. Annotated Git tag `v0.3.0` was created and pushed on December 16, 2026. A separate GitHub Release object is not claimed.
- Phase 4 maintained zero detected vulnerabilities in the verified December 20, 2026 report. Sonatype OSS Index remained unavailable in the confirmation scan because credentials were missing.

References: [OWASP Dependency-Check](https://dependency-check.github.io/DependencyCheck/), [CVE-2022-31691 advisory](https://spring.io/security/cve-2022-31691/).

## Phase 5 — Transaction Management API

Phase 5 adds owner-scoped income and expense transactions for authenticated users. The authenticated email comes from the JWT principal. The request body does not accept a user id. A transaction can be created only for a category owned by that user, and the transaction type must match the category type.

### Endpoints

| Method | Endpoint | Authentication | Success |
|---|---|---|---|
| POST | `/api/transactions` | Bearer JWT | 201 Created |
| GET | `/api/transactions` | Bearer JWT | 200 OK |
| GET | `/api/transactions/{id}` | Bearer JWT | 200 OK |
| PUT | `/api/transactions/{id}` | Bearer JWT | 200 OK |
| DELETE | `/api/transactions/{id}` | Bearer JWT | 204 No Content |

`POST` and `PUT` require `Content-Type: application/json`. All five endpoints require a valid Bearer token from `POST /api/auth/login`:

```
Authorization: Bearer <accessToken>
```

Do not include the literal angle brackets or a second Bearer prefix. Missing, malformed, expired, or otherwise invalid tokens return HTTP 401 with message `Authentication is required` and `WWW-Authenticate: Bearer`. Registration and login remain public. `ADMIN` and `USER` accounts follow the same owner-scoped transaction rules.

### Create, retrieve, update, and delete

Create example:

```json
{"amount":"12.50","type":"EXPENSE","description":"Lunch","transactionDate":"2026-12-16","categoryId":1}
```

Successful create returns HTTP 201, `Location: /api/transactions/{id}`, and the transaction response. Retrieve and update return HTTP 200 with the same response shape. Delete returns HTTP 204 with an empty body.

```json
{
  "id": 1,
  "amount": 12.50,
  "type": "EXPENSE",
  "description": "Lunch",
  "transactionDate": "2026-12-16",
  "categoryId": 1,
  "categoryName": "Food",
  "createdAt": "2026-12-16T10:00:00",
  "updatedAt": "2026-12-16T10:00:00"
}
```

`PUT` replaces `amount`, `type`, `description`, `transactionDate`, and `categoryId`. A missing or blank description is stored as `null`. Description text uses the same surrounding-whitespace trimming as category descriptions. The response does not include the owner email, user id, password, or password hash.

Path ids must be canonical positive decimals: no sign, no leading zero, and no value above `Long.MAX_VALUE`. Values such as `0`, `01`, `+1`, and `1.5` return HTTP 400 with message `Invalid request parameter`.

A transaction or category that is missing or owned by another user returns HTTP 404. The transaction message is `Transaction not found`. The category message is `Category not found`. The API does not reveal whether another user's id exists. A type that does not match the destination category returns HTTP 400 with message `Transaction type must match category type`.

### List filters, pagination, and sorting

`GET /api/transactions` returns one page:

```json
{
  "content": [],
  "page": 0,
  "size": 20,
  "totalElements": 0,
  "totalPages": 0,
  "first": true,
  "last": true
}
```

Optional query parameters are `page`, `size`, `type`, `categoryId`, `startDate`, `endDate`, `sortBy`, and `sortDirection`. Unknown query parameters are ignored. Repeated, blank, or whitespace-padded values are rejected. Omitted values use page `0`, size `20`, sort field `transactionDate`, and direction `DESC`.

Filters combine with AND and never replace the owner checks:

- `type` accepts only `INCOME` or `EXPENSE`.
- `categoryId` must be a canonical positive id. A category owned by another user returns an empty page.
- `startDate` and `endDate` use `yyyy-MM-dd`. Both bounds are inclusive. Filter dates may be in the future. `startDate` must not be after `endDate`.

`page` is zero-based and nonnegative. `size` is from 1 through 100. `page * size` must fit in a Java `int`.

Allowed `sortBy` values are `transactionDate`, `amount`, `createdAt`, and `id`. `updatedAt` is returned but is not sortable. `sortDirection` is `ASC` or `DESC`. When the primary field is not `id`, the secondary sort is always `id DESC`. Sorting directly by `id` uses only the requested direction. The default order is `transactionDate DESC, id DESC`.

Example:

```
GET /api/transactions?type=EXPENSE&categoryId=1&startDate=2026-01-01&endDate=2026-12-31&page=0&size=20&sortBy=amount&sortDirection=ASC
```

### Validation and error responses

Request `amount` is required, at least `0.01`, at most `9999999999999.99`, and has at most 13 integer digits and 2 decimal places. JSON arrays and objects are rejected for amount. `type` accepts only the strings `INCOME` and `EXPENSE`. `transactionDate` is required, must not be before `1000-01-01`, and must not be after the current UTC date. `categoryId` is required and positive. `description` is optional and at most 500 characters after normalization.

Error bodies use `timestamp`, `status`, `error`, `message`, `path`, and `fieldErrors`.

| Condition | HTTP status | Message |
|---|---|---|
| Missing or invalid JWT | 401 | `Authentication is required` |
| Malformed JSON | 400 | `Malformed JSON request body` |
| Bean Validation failure | 400 | `Validation failed` |
| Invalid transaction request | 400 | `Transaction request is invalid` |
| Invalid list filter | 400 | `Transaction filter is invalid` |
| Invalid path id | 400 | `Invalid request parameter` |
| Type does not match category | 400 | `Transaction type must match category type` |
| Missing or foreign transaction | 404 | `Transaction not found` |
| Missing or foreign category | 404 | `Category not found` |
| Unsupported media type | 415 | `Unsupported media type` |

Invalid request and filter responses include field errors such as `transactionDate: Transaction date must not be in the future` and `sortBy: Transaction sort field is not allowed`.

The manual collection for these requests is `postman/Expense Tracker API - Phase 5 Transactions.postman_collection.json`. It uses collection variables and does not store a live token.

## Future Enhancements

- Docker containerization
- CI/CD pipeline using GitHub Actions or Jenkins
- Containerized MySQL integration testing using Testcontainers
- Database migrations using Flyway
- Cloud deployment
- Application monitoring
- CSV and PDF report exports
- Budget management
- Recurring transaction support

## Author

Developed by Sudeep Dandavati.

This project is developed as a backend development portfolio project to demonstrate practical skills in Java, Spring Boot, REST APIs, database management, application security, and software testing.

## Historical project status through Phase 5

Actively under development.

Phase 1 and Phase 2 are completed and released as `v0.1.0` and `v0.2.0`. Phase 3 authentication is completed and merged into `main`. Pull request #2 was merged at `54aacf19e324d890cd5bf52651e19823626bcbca`. Annotated Git tag `v0.3.0` was created and pushed on December 16, 2026. Phase 3 final automated regression: 95 tests passed across standard and dedicated MySQL executions. All seven manual Postman scenarios passed. The Spring Boot 4.2.0 migration is complete. The Phase 3 OWASP report contains zero vulnerability findings and zero suppressions. A separate GitHub Release object is not claimed.

Phase 4 category management is implemented. The five category API endpoints are in place. All 30 manual Postman requests passed during the completed manual testing session. The exported collection was sanitized; seven folders and 30 requests were preserved, and authentication token and category ID variables are empty. The sanitized collection was not re-executed. Final feature-branch regression on December 19, 2026 passed 530 automated tests across three separate executions: standard `clean verify` discovered 530 tests, passed 502, and skipped 28; the dedicated category MySQL execution passed 22; the dedicated authentication MySQL execution passed 6. Failures and errors were zero. Both isolated integration databases were empty afterwards, and the manual Postman database was preserved. The executable JAR was packaged successfully; the Phase 4 JAR smoke test has not been performed. The verified December 20, 2026 OWASP report recorded 0 detected vulnerabilities and 0 suppressions. The confirmation scan completed, but its report counts were not independently inspected, and Sonatype OSS Index was disabled because credentials were missing.

Phase 4 is not fully released. Remaining tasks: final Git and source security review, Phase 4 commit, feature-branch push, pull request creation and merge, main-branch regression, final executable JAR smoke test, and annotated `v0.4.0` tag creation and push.

Phase 5 transaction management is implemented on `feature/phase-5-transaction-management` and is not committed or released. The transaction API is documented above. Closure still requires review of the uncommitted working tree, production configuration, and a current integration-database check.
