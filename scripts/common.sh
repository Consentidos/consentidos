#!/usr/bin/env bash
# Shared helpers for auth local-support scripts (macOS / Linux).

set -euo pipefail

scripts_dir() {
  cd "$(dirname "${BASH_SOURCE[0]}")" && pwd
}

project_root() {
  cd "$(scripts_dir)/.." && pwd
}

resolve_env_file() {
  local env_file="${1:-.env}"
  if [[ "$env_file" = /* ]]; then
    printf '%s\n' "$env_file"
  else
    printf '%s\n' "$(project_root)/$env_file"
  fi
}

require_env_file() {
  local resolved
  resolved="$(resolve_env_file "${1:-.env}")"
  if [[ ! -f "$resolved" ]]; then
    echo "No se encontro el archivo .env en '$resolved'." >&2
    exit 1
  fi
  printf '%s\n' "$resolved"
}

# Prints KEY=value lines from a .env (skips blanks and comments).
read_dotenv_lines() {
  local env_file="$1"
  while IFS= read -r line || [[ -n "$line" ]]; do
    [[ -z "$line" || "$line" =~ ^[[:space:]]*# ]] && continue
    [[ "$line" == *=* ]] || continue
    printf '%s\n' "$line"
  done < "$env_file"
}

dotenv_get() {
  local env_file="$1"
  local key="$2"
  local line
  while IFS= read -r line; do
    if [[ "$line" == "$key="* ]]; then
      printf '%s\n' "${line#*=}"
      return 0
    fi
  done < <(read_dotenv_lines "$env_file")
  return 1
}

# Updates or appends KEY=value entries. Remaining args: KEY=value ...
dotenv_set_values() {
  local env_file="$1"
  shift
  local tmp
  tmp="$(mktemp)"
  cp "$env_file" "$tmp"

  local pair key value
  for pair in "$@"; do
    key="${pair%%=*}"
    value="${pair#*=}"
    if grep -q "^${key}=" "$tmp"; then
      # macOS and Linux sed -i differ; rewrite via temp file.
      local rewritten
      rewritten="$(mktemp)"
      awk -v k="$key" -v v="$value" '
        BEGIN { done = 0 }
        index($0, k "=") == 1 {
          print k "=" v
          done = 1
          next
        }
        { print }
        END { if (!done) print k "=" v }
      ' "$tmp" > "$rewritten"
      mv "$rewritten" "$tmp"
    else
      printf '%s=%s\n' "$key" "$value" >> "$tmp"
    fi
  done

  mv "$tmp" "$env_file"
}

first_google_client_id() {
  local env_file="$1"
  local raw
  raw="$(dotenv_get "$env_file" AUTH_GOOGLE_CLIENT_IDS || true)"
  if [[ -z "${raw//[[:space:]]/}" ]]; then
    echo 'AUTH_GOOGLE_CLIENT_IDS esta vacio en el archivo .env.' >&2
    exit 1
  fi
  # First CSV entry, trimmed.
  printf '%s\n' "$raw" | awk -F',' '{ gsub(/^[[:space:]]+|[[:space:]]+$/, "", $1); print $1; exit }'
}
