# Expense Tracker API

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
| JJWT 0.12.6 | Token-based authentication |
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
    spring.jpa.show-sql=true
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

The project follows a layered backend architecture. Authentication controllers and services are implemented; financial APIs are planned for later phases.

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

## Testing

The project uses JUnit 6 and Spring Boot Test for automated testing.

The H2 test profile isolates standard database tests from the primary MySQL database. Opt-in MySQL integration tests use `expense_tracker_auth_it`; manual authentication verification uses `expense_tracker_auth_manual`.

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
| Phase 3 | JWT authentication and authorization | Implemented; regression passed; zero reported dependency findings; release pending |
| Phase 4 | Category management API | Pending |
| Phase 5 | Expense and transaction management API | Pending |
| Phase 6 | Reports and dashboard APIs | Pending |
| Phase 7 | Validation, exception handling and Swagger | Pending |
| Phase 8 | Comprehensive testing | Pending |
| Phase 9 | Deployment and documentation | Pending |

## Project Progress

- Development phases completed and released: 2 of 9
- Previously confirmed roadmap test cases: 15 of 125 (Phase 1 TC01–TC05 and Phase 2 TC06–TC15; includes manual checks; Phase 3 mapping pending)
- Automated test suite: 95/95 passed across two executions (including 6 MySQL integration tests)
- Dependency scan: 0 reported vulnerabilities, 0 suppressions (December 16, 2026)
- Current phase: Phase 3 finalization — Git and security review
- Overall status: In development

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
- Enforce user-specific financial data access in the upcoming category and transaction services.
- Keep dependencies updated and repeat vulnerability scans before releases.
- Use HTTPS, least-privilege database accounts and managed secrets for deployment; local root credentials and Hibernate update mode are development settings.

## Dependency Security and Framework Migration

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

### Security assessment limitations

- Zero reported findings is a point-in-time scanner result, not a guarantee that the application is vulnerability-free.
- Sonatype OSS Index analysis was disabled in earlier scans because credentials were unavailable; its status in the final scan is unconfirmed.
- Dependency scanning does not replace source-code review, authorization testing, deployment hardening or future vulnerability monitoring.
- The final report and POM were backed up locally outside the repository. The Phase 3 release remains pending.

References: [OWASP Dependency-Check](https://dependency-check.github.io/DependencyCheck/), [CVE-2022-31691 advisory](https://spring.io/security/cve-2022-31691/).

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

## Project Status

Actively under development.

Phase 1 and Phase 2 are completed and released as `v0.1.0` and `v0.2.0`. Phase 3 authentication is implemented, with manual Postman and MySQL checks completed. All 95 automated tests passed across the standard and separate MySQL executions, and all seven manual Postman scenarios passed. The Spring Boot 4.2.0 migration and final automated regression are complete. The latest OWASP report contains zero vulnerability findings and zero suppressions. Final security gate console confirmation, Git review, merge, main-branch verification and the `v0.3.0` release are pending.
