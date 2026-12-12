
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
| Spring Boot 3.4.1 | Backend framework |
| Spring Data JPA | Database operations |
| Hibernate | Object-relational mapping |
| MySQL 8.0.46 | Primary relational database |
| H2 Database | In-memory testing database |
| Spring Security | Authentication and authorization |
| JWT | Token-based authentication (planned) |
| BCrypt | Password hashing (planned) |
| Maven 3.9.11 | Build and dependency management |
| Lombok | Reduce boilerplate code |
| Jakarta Validation | Input validation |
| JUnit 5 | Automated testing |
| Mockito | Mock-based testing (planned) |
| Swagger / OpenAPI | API documentation (planned) |
| Postman | Manual API testing |
| Git and GitHub | Version control |

## Planned Features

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

Update the MySQL port if your local MySQL installation uses a different port, such as 3306.

### 5. Configure Environment Variables

For Windows PowerShell:

    $env:DB_URL = "jdbc:mysql://localhost:3307/expense_tracker_phase2"
    $env:DB_USERNAME = "root"

    $env:DB_PASSWORD = [System.Net.NetworkCredential]::new("", (Read-Host "Enter MySQL password" -AsSecureString)).Password

Enter your actual MySQL password when prompted.

Database credentials must not be hardcoded or committed to GitHub.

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

Ensure the database environment variables are configured before running the JAR file.

## Application Architecture

The project is designed to follow a layered backend architecture. Controller and service implementations are planned for later phases.

    Client / Postman / Swagger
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

## Planned Project Structure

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
    |   |   |   |-- repository/
    |   |   |   |-- security/
    |   |   |   |-- service/
    |   |   |   |-- ExpenseTrackerApplication.java
    |   |   |
    |   |   |-- resources/
    |   |       |-- application.properties
    |   |
    |   |-- test/
    |       |-- java/
    |       |-- resources/
    |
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
| `users` | `User` | Unique `email`, `Role` enum (default `USER`), BCrypt in Phase 3 |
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

Automated tests use H2. For local MySQL verification, create the clean schema described in Getting Started, then run the following in PowerShell:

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

## Testing

The project uses JUnit 5 and Spring Boot Test for automated testing.

The test profile uses an H2 in-memory database to isolate automated tests from the primary MySQL database.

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

Latest wrapper build (Windows): `.\mvnw.cmd clean verify` → **BUILD SUCCESS**, Tests run: 11, Failures: 0, Errors: 0, Skipped: 0.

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
| Phase 2 | Database design, entities and repositories | Implemented; core MySQL schema verified and final regression passed; merge pending |
| Phase 3 | JWT authentication and authorization | Pending |
| Phase 4 | Category management API | Pending |
| Phase 5 | Expense and transaction management API | Pending |
| Phase 6 | Reports and dashboard APIs | Pending |
| Phase 7 | Validation, exception handling and Swagger | Pending |
| Phase 8 | Comprehensive testing | Pending |
| Phase 9 | Deployment and documentation | Pending |

## Project Progress

- Development phases completed: 1 of 9 (Phase 2 implementation on feature branch)
- Planned test cases completed: 15 of 125 (Phase 1 TC01–TC05 and Phase 2 TC06–TC15; includes manual checks)
- Current phase: Phase 2 closure (merge to `main`) → Phase 3 JWT authentication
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

### Whitelabel Error Page (404)

During Phase 1, opening the root application URL may display a Whitelabel Error Page after successful authentication.

This is expected because REST controllers and homepage mappings have not yet been implemented.

### Default Spring Security Login

During early development, Spring Security provides a default login page.

- Username: user
- Password: Generated in the application startup logs

The generated password changes between application restarts.

This temporary authentication mechanism will be replaced with JWT-based authentication in Phase 3.

### Maven Wrapper

Use the project wrapper for consistent builds:

    .\mvnw.cmd clean verify
    .\mvnw.cmd spring-boot:run

## Security Practices

- Store database credentials in environment variables.
- Never commit passwords, tokens, or secret keys.
- Use BCrypt password hashing when authentication is implemented.
- Use JWT-based authentication for protected endpoints.
- Validate incoming request data.
- Restrict access to user-specific financial data.

## Future Enhancements

- Docker containerization
- CI/CD pipeline using GitHub Actions or Jenkins
- MySQL integration testing using Testcontainers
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

Phase 1 is complete. Phase 2 entities, repositories,
automated tests and core MySQL schema have been verified.
Final regression testing passed with 11 tests, zero
failures, zero errors and zero skipped tests.
Documentation commit and merge to main are pending.
