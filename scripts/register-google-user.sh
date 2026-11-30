#!/usr/bin/env bash
# Decode a Google id_token and write AUTH_USER_0_* into .env (local profile allow-list).
# Usage:
#   ./scripts/register-google-user.sh --id-token 'eyJ...' [--env-file .env]

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=common.sh
source "$SCRIPT_DIR/common.sh"

ID_TOKEN=""
ENV_FILE=".env"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --id-token)
      ID_TOKEN="${2:?missing id token}"
      shift 2
      ;;
    --env-file)
      ENV_FILE="${2:?missing env file}"
      shift 2
      ;;
    -h|--help)
      sed -n '2,5p' "$0"
      exit 0
      ;;
    *)
      echo "Argumento desconocido: $1" >&2
      exit 1
      ;;
  esac
done

if [[ -z "$ID_TOKEN" ]]; then
  echo "Falta --id-token." >&2
  exit 1
fi

RESOLVED_ENV="$(require_env_file "$ENV_FILE")"

# Decode JWT payload (middle segment) with Python for base64url + JSON.
eval "$(
  ID_TOKEN="$ID_TOKEN" python3 - <<'PY'
import json, os, sys, base64
token = os.environ["ID_TOKEN"]
parts = token.split(".")
if len(parts) < 2:
    sys.stderr.write("El id_token no tiene formato JWT valido.\n")
    sys.exit(1)
pad = "=" * (-len(parts[1]) % 4)
raw = base64.urlsafe_b64decode(parts[1] + pad)
payload = json.loads(raw)
sub = payload.get("sub")
if not sub:
    sys.stderr.write("El payload del id_token no contiene el campo sub.\n")
    sys.exit(1)
email = payload.get("email") or ""
name = payload.get("name") or ""
# Shell-escape via shlex
import shlex
print(f"SUB={shlex.quote(str(sub))}")
print(f"EMAIL={shlex.quote(str(email))}")
print(f"NAME={shlex.quote(str(name))}")
PY
)"

dotenv_set_values "$RESOLVED_ENV" \
  "AUTH_USER_0_GOOGLE_SUB=$SUB" \
  "AUTH_USER_0_EMAIL=$EMAIL" \
  "AUTH_USER_0_DISPLAY_NAME=$NAME" \
  "AUTH_USER_0_ACTIVE=true"

echo 'Se actualizaron estos valores en .env:'
echo "- AUTH_USER_0_GOOGLE_SUB=$SUB"
echo "- AUTH_USER_0_EMAIL=$EMAIL"
echo "- AUTH_USER_0_DISPLAY_NAME=$NAME"
echo "- AUTH_USER_0_ACTIVE=true"
