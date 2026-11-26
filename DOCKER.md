# 🐳 Docker - Usage Guide for Consentidos

## Full local environment (recommended)

The backend no longer ships its own compose file. The whole system (PostgreSQL, Redis,
migrations, RSA keys, backend, frontend and Kong) runs from the workspace repository with one
command:

```bash
# from the workspace root
git submodule update --init --recursive
docker compose up --build
```

The API is then available through Kong at `http://localhost:8000/api`, for example
`http://localhost:8000/api/health`. See the workspace `README.md`.

## Standalone runs

### Image only

The image needs PostgreSQL with the schema already applied by the `consentidos-migrations`
repository, Redis and the variables of [`.env.example`](.env.example):

```bash
docker build -t consentidos-backend .
docker run --rm -p 8080:8080 --env-file .env consentidos-backend
```

`.env` is ignored by Git; never commit it. In deployed environments set the variables in the
platform's secret manager instead. The ones marked `obligatoria en entornos desplegados` are
required for the `dev` profile.

### Without Docker (local profile)

```bash
SPRING_PROFILES_ACTIVE=local ./gradlew bootRun
```

`SPRING_PROFILES_ACTIVE` is required: without it the application stops at startup with a
message naming the variable. The `local` profile uses H2 in memory and in-memory adapters, so no database or Redis
is needed. RSA keys (`AUTH_TOKEN_PRIVATE_KEY_PEM`, `AUTH_TOKEN_PUBLIC_KEY_PEM`) are still
required; see `.env.example` for how to generate them.

## Endpoints

- **Health**: `GET /api/health` returns only the global status (`{"status":"UP"}` or
  `{"status":"DOWN"}`); the image `HEALTHCHECK` uses it.
- **CORS**: set `CORS_ALLOWED_ORIGINS` to the exact frontend origins when the frontend runs on
  another host (for example Vercel). Leave it empty behind a gateway.

## 🎯 Spring Boot Profiles

There is no default profile: set `SPRING_PROFILES_ACTIVE` explicitly.

- **local**: H2 in memory, in-memory adapters.
- **dev** and any other profile: PostgreSQL + Redis (`SPRING_DATASOURCE_*`, `AUTH_REDIS_*`); the
  schema is not created by the backend (`ddl-auto=none`).

## 🔒 Secrets

- ❌ Never hardcode or commit passwords, keys or `.env` files.
- ✅ Use the deployment platform's secret manager (AWS Secrets Manager, Azure Key Vault,
  Google Secret Manager, Vault, Kubernetes Secrets, CI/CD secrets).
- ✅ Use different credentials per environment and rotate them regularly.
