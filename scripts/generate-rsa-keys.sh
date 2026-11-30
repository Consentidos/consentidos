#!/usr/bin/env bash
# Generate RS256 JWT key material into .env (for standalone / IntelliJ runs).
# With the workspace docker compose, prefer the auth-keys service instead.
# Usage:
#   ./scripts/generate-rsa-keys.sh [--env-file .env]

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=common.sh
source "$SCRIPT_DIR/common.sh"

ENV_FILE=".env"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --env-file)
      ENV_FILE="${2:?missing env file}"
      shift 2
      ;;
    -h|--help)
      sed -n '2,6p' "$0"
      exit 0
      ;;
    *)
      echo "Argumento desconocido: $1" >&2
      exit 1
      ;;
  esac
done

RESOLVED_ENV="$(require_env_file "$ENV_FILE")"

resolve_java_bin() {
  local name="$1"
  if command -v "$name" >/dev/null 2>&1; then
    command -v "$name"
    return 0
  fi
  if [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/$name" ]]; then
    printf '%s\n' "$JAVA_HOME/bin/$name"
    return 0
  fi
  echo "No se encontro '$name'. Asegurate de tener un JDK 17 instalado y JAVA_HOME configurado." >&2
  exit 1
}

JAVAC="$(resolve_java_bin javac)"
JAVA="$(resolve_java_bin java)"

SOURCE="$SCRIPT_DIR/GenerateJwtKeys.java"
if [[ ! -f "$SOURCE" ]]; then
  echo "No se encontro el helper Java '$SOURCE'." >&2
  exit 1
fi

BUILD_DIR="$SCRIPT_DIR/.generated/java"
mkdir -p "$BUILD_DIR"
"$JAVAC" -d "$BUILD_DIR" "$SOURCE"

PRIVATE=""
PUBLIC=""
while IFS= read -r line; do
  case "$line" in
    AUTH_TOKEN_PRIVATE_KEY_PEM=*) PRIVATE="${line#*=}" ;;
    AUTH_TOKEN_PUBLIC_KEY_PEM=*) PUBLIC="${line#*=}" ;;
  esac
done < <("$JAVA" -cp "$BUILD_DIR" GenerateJwtKeys)

if [[ -z "$PRIVATE" || -z "$PUBLIC" ]]; then
  echo 'La salida generada no contiene ambas llaves RSA esperadas.' >&2
  exit 1
fi

dotenv_set_values "$RESOLVED_ENV" \
  "AUTH_TOKEN_PRIVATE_KEY_PEM=$PRIVATE" \
  "AUTH_TOKEN_PUBLIC_KEY_PEM=$PUBLIC"

echo 'Llaves RSA generadas y guardadas en .env:'
echo "- AUTH_TOKEN_PRIVATE_KEY_PEM (longitud): ${#PRIVATE}"
echo "- AUTH_TOKEN_PUBLIC_KEY_PEM  (longitud): ${#PUBLIC}"
echo 'Listo. Ya puedes usar estas llaves para firmar y validar JWT RS256 en el backend.'
