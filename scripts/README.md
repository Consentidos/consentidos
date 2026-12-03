# Scripts de soporte para probar auth localmente

Hay pares equivalentes: `.ps1` (Windows / PowerShell) y `.sh` (macOS / Linux / zsh o bash).

Con el **workspace Docker Compose**, las claves RSA las genera el servicio `auth-keys`; no hace falta el paso 1. El login se prueba vía Kong en `http://localhost:8000/api/...`. El perfil `local` + IntelliJ usa el `.env` del backend y el paso 1.

## 1) Generar llaves RSA para JWT

Actualiza `AUTH_TOKEN_PRIVATE_KEY_PEM` y `AUTH_TOKEN_PUBLIC_KEY_PEM` dentro de `backend/.env`.

**macOS / Linux**

```bash
cd backend
chmod +x scripts/*.sh   # solo la primera vez
./scripts/generate-rsa-keys.sh
```

**Windows**

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\generate-rsa-keys.ps1
```

> Requiere un JDK 17 accesible por `java`/`javac` o por `JAVA_HOME`.

## 2) Generar y servir HTML de Google Identity

Crea `scripts/.generated/google-login.html` usando `AUTH_GOOGLE_CLIENT_IDS` del `.env` y lo sirve con Python 3.

Antes, en Google Cloud Console → tu OAuth Client ID (Web) → **Authorized JavaScript origins**:

- `http://localhost:5500`

En `backend/.env` debe existir:

```bash
AUTH_GOOGLE_CLIENT_IDS=tu-client-id.apps.googleusercontent.com
```

**macOS / Linux**

```bash
cd backend
./scripts/serve-google-identity.sh --port 5500
# opcional: --open   (abre el navegador en macOS)
# opcional: --generate-only
```

**Windows**

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\serve-google-identity.ps1 -Port 5500
```

Luego abre:

- `http://localhost:5500/google-login.html`

Copiá el `id_token` que muestra la página.

## 3) Registrar el usuario de prueba en `.env` (perfil `local`)

Solo para el allow-list en memoria del perfil `local`. Con Docker/`dev` + Postgres usá el seed SQL (`seed-auth-admin.sql`) en su lugar.

**macOS / Linux**

```bash
cd backend
./scripts/register-google-user.sh --id-token 'PEGA_AQUI_EL_ID_TOKEN'
```

**Windows**

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\register-google-user.ps1 -IdToken 'PEGA_AQUI_EL_ID_TOKEN'
```

Esto completa:

- `AUTH_USER_0_GOOGLE_SUB`
- `AUTH_USER_0_EMAIL`
- `AUTH_USER_0_DISPLAY_NAME`
- `AUTH_USER_0_ACTIVE=true`

## 4) Levantar el backend

### Opción A — Workspace Docker (recomendado)

Desde la raíz del workspace: `docker compose up --build`.  
API: `http://localhost:8000/api/...`

### Opción B — IntelliJ (perfil `local`)

En la configuración de `ConsentidosApplication`:

- Usa perfil `local`
- Carga las variables del `.env` manualmente o con plugin tipo EnvFile
- Presiona `Debug`

## 5) Probar login (cookie de sesión; sin JWT en el body)

Requires Redis (`AUTH_REDIS_*`). Response: `sessionId` + `sessionExpiresAt` + `Set-Cookie`.

**Via Kong (Docker)**

```bash
curl -sS -c /tmp/consentidos.jar -X POST 'http://localhost:8000/api/auth/login' \
  -H 'Content-Type: application/json' \
  -d '{"idToken":"PEGA_AQUI_EL_ID_TOKEN"}'

curl -sS -b /tmp/consentidos.jar 'http://localhost:8000/api/auth/session'
# sin jar → 401 Authentication required
```

**Via IntelliJ / puerto directo** (mismo patrón con `http://localhost:8080`).

Refresh / logout need Custom Request Header `X-Token-CSRF: 1` and the cookie jar. Full guide:
[docs/login-test.md](../../docs/login-test.md).

## 6) Seed manual de usuario auth (PostgreSQL / perfil `dev`)

Editá placeholders en `scripts/seed-auth-admin.sql` (`v_email`; `v_google_sub` puede quedar `NULL`) y ejecutaló contra Postgres.

**macOS / Linux (workspace compose)**

```bash
# desde la raíz del workspace, con el stack levantado
docker compose exec -T postgres psql -U consentidos consentidos \
  < backend/scripts/seed-auth-admin.sql
```

**Windows / psql directo**

```powershell
psql ($env:SPRING_DATASOURCE_URL -replace '^jdbc:', '') -U "$env:SPRING_DATASOURCE_USERNAME" -f .\scripts\seed-auth-admin.sql
```
