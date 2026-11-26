# consentidos

**Consentidos** is a backend system designed to manage the processes carried out by the clinic.

This project is built in Java (17) with Spring Boot (3.3.2). It uses hexagonal architecture and vertical slicing as its fundamental pillars.

For more information about these concepts or the project you can visit the [documentation](https://github.com/Consentidos/documentaciones).

## Installation

To get started with Consentidos, you'll need to set up the project and install its dependencies. Follow the steps below:

1. **Clone the repository:**
   ```shell
   git clone https://github.com/Consentidos/consentidos.git
   ```
2. **Navigate to the Project Directory:**
   ```shell
   cd consentidos
   ```
3. **Install Dependencies:**

   - Ensure you have [Gradle](https://gradle.org/) installed on your machine. Verify by running `gradle -v` in your terminal.
   - Ensure you have [Java 17](https://www.oracle.com/java/technologies/javase/jdk17-archive-downloads.html) on your machine or in your IDE.
   - Build the project and download all necessary dependencies using your tools from your IDE for Gradle or by running `gradle build` in your terminal.

   **Note**: If you encounter issues, make sure Gradle is properly installed and configured.

## Testing

This project includes comprehensive testing capabilities with coverage reporting. Below are the different ways to run tests:

### 🧪 Running Tests

#### Basic Test Execution

```shell
# Run all tests
./gradlew test

# Run tests with console output
./gradlew test --console=plain

# Run specific test class
./gradlew test --tests "com.veterinaria.consentidos.SomeTestClass"

# Run tests matching a pattern
./gradlew test --tests "*Helper*"
```

#### Running tests without a local Java ("Pruebas sin Java local")

Any Gradle task can run inside a JDK 17 container; the named volume caches dependencies between runs.
The Redis adapter tests start a Redis container with Testcontainers, so the JDK container needs the
Docker socket. `TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal` is for Docker Desktop; on Linux
use the Docker bridge gateway (usually `172.17.0.1`):

```shell
docker run --rm -v "$PWD":/app -v consentidos-gradle-cache:/root/.gradle \
  -v /var/run/docker.sock:/var/run/docker.sock -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal \
  -w /app eclipse-temurin:17-jdk sh ./gradlew test --no-daemon

# Same for the coverage gate
docker run --rm -v "$PWD":/app -v consentidos-gradle-cache:/root/.gradle \
  -v /var/run/docker.sock:/var/run/docker.sock -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal \
  -w /app eclipse-temurin:17-jdk sh ./gradlew fullCoverageCheck --no-daemon
```

Without Docker the Redis tests are skipped and `fullCoverageCheck` falls below its 80% minimum.

#### Test with Coverage Report

```shell
# Run tests and generate coverage report
./gradlew test jacocoTestReport

# The coverage report will be available at:
# build/reports/jacoco/test/html/index.html
```

#### Full Coverage Verification

```shell
# Run tests with coverage and verify minimum coverage (80%)
./gradlew fullCoverageCheck

# This task will:
# 1. Run all tests
# 2. Generate coverage report
# 3. Verify coverage meets minimum threshold
```

### 📊 Coverage Reports

Coverage reports are generated using JaCoCo and provide detailed information about:

- Line coverage
- Branch coverage
- Method coverage
- Class coverage

**Viewing Coverage Reports:**

1. **HTML Report**: Open `build/reports/jacoco/test/html/index.html` in your browser
2. **XML Report**: Located at `build/reports/jacoco/test/jacocoTestReport.xml` (for CI/CD)

**Quick Coverage Check:**

```shell
# Generate and open coverage report (Windows)
git coverage

# Or using Gradle tasks
./gradlew test jacocoTestReport && start build/reports/jacoco/test/html/index.html
```

### 🔧 VS Code Integration

If you're using VS Code, you can run tests using the integrated tasks:

1. Open Command Palette (`Ctrl+Shift+P`)
2. Type `Tasks: Run Task`
3. Select one of:
   - `test` - Run basic tests
   - `coverage-report` - Run tests with coverage
   - `full-coverage-check` - Run tests with coverage verification
   - `open-coverage-report` - Generate and open coverage report

### ⚡ Quick Test Commands

```shell
# Fast tests (no coverage)
./gradlew test -x jacocoTestReport

# Build without tests
./gradlew build -x test

# Clean and test
./gradlew clean test

# Test with info logging
./gradlew test --info
```

### 🎯 Quality Checks Before Commit/Push

We provide scripts to ensure code quality:

#### Pre-commit Checks (Fast)

```shell
# Windows
./pre-commit.bat

# Linux/macOS
./pre-commit.sh
```

#### Pre-push Checks (Complete)

```shell
# Windows
./pre-push.bat

# Linux/macOS
./pre-push.sh
```

These scripts will:

- Compile source code
- Compile test code
- Run all tests
- Generate coverage reports
- Verify coverage thresholds

For more detailed information about testing workflows, see [QUALITY_GUIDE.md](QUALITY_GUIDE.md).

### 📈 Coverage Standards

- **Minimum Coverage**: 80% overall
- **Reports Generated**: HTML (human-readable) and XML (CI/CD)
- **Coverage Types**: Line, Branch, Method, and Class coverage
- **Exclusions**: Application main class and configuration classes

## Glossary

| Term | Code | Meaning |
|------|------|---------|
| Person | `Person` (`persons`) | An individual registered by the clinic: names, surnames, sex, birth date and city. |
| Document type | `DocumentType` (`document_types`) | Catalog entry with a unique code (`CI`, `RUC`, `PASAPORTE`) and a description. |
| Person document | `person_documents` | An identity document of a person. A person has at most one active document; registering a new one deactivates the previous ones. |
| Document identifier | `DocumentIdentifier` (`document_identifiers`) | Catalog entry with a unique type and its issuing country. |
| Auth user | `AuthUser` (`auth_users`) | The account of a person (one per person) linked to a unique Google identity. |
| Refresh token session | `RefreshTokenSession` | A refresh token issued to an auth user. Only the latest one is active; rotating it revokes the previous one, and only one concurrent rotation can win. |
| Active session link | `activeTokenByUserId` / `refresh:active-user:{userId}` | The pointer from a user to the refresh token that is currently valid. It is removed only if it still points to the session being revoked, and it never reports a revoked or expired session. |
| Client address | `request.getRemoteAddr()` | The caller's IP used for the login lockout. `X-Forwarded-For` counts only when `SERVER_FORWARD_HEADERS_STRATEGY=native` and `SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES` lists the proxies in front of the backend. |
| Profile | `SPRING_PROFILES_ACTIVE` | Required execution mode: `local` (H2 and in-memory adapters) or `dev`/deployed (PostgreSQL and Redis). There is no default. |
| Login attempt key | `LoginAttemptKey` | What a login limit counts: the client address (hashed) before the token is verified, or the Google account after. Nothing the client declares (device id, user agent) is part of it. |
| Login attempt reservation | `LoginAttemptRepository.acquire/release/clear` | One indivisible step that decides whether a key is blocked and counts the attempt, so simultaneous requests cannot exceed the limit. A failure keeps its reservation; a valid token gives the address one back; a success clears only the account. A blocked login answers `429` with `Retry-After`. |
| Login attempt policy | `LoginAttemptPolicy`, `LoginAttemptPolicies` | Threshold, window and lockout for a key kind: `AUTH_LOGIN_ATTEMPTS_ADDRESS_MAX` (default 20) per address and `AUTH_LOGIN_ATTEMPTS_MAX` (default 3) per account, sharing the window and lockout. |
| Allowed origin | `AllowedOrigins` | An exact `http(s)://host[:port]` origin accepted for cross-origin browser calls, read from `CORS_ALLOWED_ORIGINS`. Wildcards are rejected. |
| Health status | `GET /api/health` | The global availability of the backend: only `{"status":"UP"}` or `{"status":"DOWN"}`, without component details. |
| Correlation ID | `X-Correlation-ID` | Identifier of a request, taken from the request header or generated, and returned in the response for tracing. |
