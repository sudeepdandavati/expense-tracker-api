# Expense Tracker API

Personal expense management REST API built with **Java**, **Spring Boot 3.x**, **MySQL**, and **JWT** (upcoming phases).

## Phase 1 — Environment setup (current)

### Prerequisites

| Software | Purpose |
|----------|---------|
| JDK 17+ (21 recommended) | Compile and run |
| Maven 3.9+ | Build |
| MySQL 8 | Database |
| Git | Version control |
| Postman (optional) | Manual API testing |

This repo targets **Spring Boot 3.4.x** on **Java 17** by default so it builds with a typical JDK install. Set `<java.version>21</java.version>` in `pom.xml` when you use JDK 21.

### Database

```sql
CREATE DATABASE expense_tracker;
```

Or run `scripts/init-database.sql`.

### Configuration

`src/main/resources/application.properties` uses:

- `DB_USERNAME` (default: `root`)
- `DB_PASSWORD` (no default — set in environment or IDE run configuration)

Example (PowerShell):

```powershell
$env:DB_PASSWORD = "your_mysql_password"
mvn spring-boot:run
```

### Build and test

```bash
mvn clean verify
```

- **TC01** — Maven build succeeds.
- **TC05** — Context load test uses in-memory H2 (`test` profile); no MySQL required for unit tests.

### Run the application

1. Create database `expense_tracker`.
2. Set `DB_PASSWORD` (and `DB_USERNAME` if not `root`).
3. `mvn spring-boot:run`
4. App listens on **http://localhost:8080** (Spring Security is on the classpath; endpoints will be secured in later phases).

### Phase 1 test checklist

| ID | Test | Expected |
|----|------|----------|
| TC01 | `mvn clean package` | BUILD SUCCESS |
| TC02 | `mvn spring-boot:run` | Starts on port 8080 |
| TC03 | Valid MySQL credentials | Connects, no datasource errors |
| TC04 | Invalid `DB_PASSWORD` | Startup fails with datasource error |
| TC05 | `mvn test` | `ExpenseTrackerApplicationTests` passes |

### Project layout (scaffold)

Layered packages under `com.expensetracker` are prepared for upcoming phases: `config`, `controller`, `service`, `repository`, `entity`, `dto`, `security`, `exception`.