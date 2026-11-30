# Backend (consentidos)

Java 17, Spring Boot 3.3.2, Gradle wrapper, base package `com.veterinaria.consentidos`. Target architecture: hexagonal, in vertical slices. Docs for people: English (`README.md`, glossary).

## Layout
```
src/main/java/com/veterinaria/consentidos/
  core/       PagedResult, helper/, middleware/ (ErrorHandler, RequestInterceptor, ResponseInterceptor)
  features/<feature>/{domain,application,infrastructure,presentation}
```
Target dependency rule: `presentation -> application -> domain <- infrastructure`.

## Commands
| Goal | Command |
|------|---------|
| One test class | `./gradlew test --tests "*CreatePersonUseCaseTest"` |
| All unit tests | `./gradlew test` |
| Coverage gate (>= 80%) | `./gradlew fullCoverageCheck` |
| Full build | `./gradlew build` |

## Where the rules are
Rules in `.cursor/rules/` load by file path: `architecture`, `api`, `tests`, `devops`, and `features/person`. Do not read them manually unless you are about to edit a file they do not match.

## State of this branch
- No reference slice exists yet: `person`, `documenttype` and `documentIdentifier` predate the target pattern (see `architecture.mdc`). New code follows the target, not them.
- Flyway V1 still lives in `src/main/resources/db/migration`. The constitution moves schema ownership to `migrations/`: add no new migration files here.

## Never
- Add schema changes or migrations here; ask for them in `migrations/`.
- Read configuration from anything but environment variables; add each new variable to `.env.example`.
- Create files only to hold a `README.md` or a `.gitkeep`.
