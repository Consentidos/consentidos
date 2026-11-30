#!/usr/bin/env bash
# Generate and serve the Google Identity test page (macOS / Linux).
# Usage:
#   ./scripts/serve-google-identity.sh [--port 5500] [--env-file .env] [--generate-only] [--open]

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=common.sh
source "$SCRIPT_DIR/common.sh"

PORT=5500
ENV_FILE=".env"
GENERATE_ONLY=0
OPEN_BROWSER=0

while [[ $# -gt 0 ]]; do
  case "$1" in
    --port|-p)
      PORT="${2:?missing port}"
      shift 2
      ;;
    --env-file)
      ENV_FILE="${2:?missing env file}"
      shift 2
      ;;
    --generate-only)
      GENERATE_ONLY=1
      shift
      ;;
    --open)
      OPEN_BROWSER=1
      shift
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

RESOLVED_ENV="$(require_env_file "$ENV_FILE")"
CLIENT_ID="$(first_google_client_id "$RESOLVED_ENV")"

TEMPLATE="$SCRIPT_DIR/google-identity-template.html"
if [[ ! -f "$TEMPLATE" ]]; then
  echo "No se encontro la plantilla '$TEMPLATE'." >&2
  exit 1
fi

GENERATED_DIR="$SCRIPT_DIR/.generated"
mkdir -p "$GENERATED_DIR"
GENERATED_FILE="$GENERATED_DIR/google-login.html"

# Portable replace without depending on GNU sed -i.
python3 - "$TEMPLATE" "$GENERATED_FILE" "$CLIENT_ID" "$PORT" <<'PY'
import sys
from pathlib import Path
template, out, client_id, port = sys.argv[1:5]
text = Path(template).read_text(encoding="utf-8")
text = text.replace("__GOOGLE_CLIENT_ID__", client_id).replace("__PORT__", port)
Path(out).write_text(text, encoding="utf-8")
PY

echo "HTML generado en: $GENERATED_FILE"
echo "Recorda agregar este origin en Google Cloud Console: http://localhost:$PORT"

if [[ "$GENERATE_ONLY" -eq 1 ]]; then
  exit 0
fi

if ! command -v python3 >/dev/null 2>&1; then
  echo 'No se encontro python3 en PATH. Instala Python 3 o sirve el HTML con otro servidor estatico.' >&2
  exit 1
fi

URL="http://localhost:$PORT/google-login.html"
if [[ "$OPEN_BROWSER" -eq 1 ]]; then
  if command -v open >/dev/null 2>&1; then
    open "$URL"
  elif command -v xdg-open >/dev/null 2>&1; then
    xdg-open "$URL"
  fi
fi

echo "Sirviendo archivos desde $GENERATED_DIR en $URL"
echo 'Presiona Ctrl + C para detener el servidor.'
cd "$GENERATED_DIR"
exec python3 -m http.server "$PORT" --bind 127.0.0.1
