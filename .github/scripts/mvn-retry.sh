#!/usr/bin/env bash
set -euo pipefail

if [ "$#" -lt 2 ]; then
  echo "Usage: $0 <log-file> <command...>" >&2
  exit 2
fi

log_file="$1"
shift

mkdir -p "$(dirname "$log_file")"

max_attempts=4
delays=(15 30 60)
transient_pattern='(HTTP[^0-9]*429|Too Many Requests|status code: 429|status code: 50[234]|Could not transfer artifact|Could not resolve dependencies|Connection reset|Read timed out|Connect timed out|Temporary failure in name resolution|UnknownHostException|Service Unavailable|Bad Gateway|Gateway Timeout)'

attempt=1
while true; do
  set +e
  "$@" 2>&1 | tee "$log_file"
  rc=${PIPESTATUS[0]}
  set -e

  if [ "$rc" -eq 0 ]; then
    exit 0
  fi

  if [ "$attempt" -ge "$max_attempts" ]; then
    echo "Command failed after $attempt attempts (exit code $rc)." >&2
    exit "$rc"
  fi

  if grep -Eqi "$transient_pattern" "$log_file"; then
    delay="${delays[$((attempt - 1))]}"
    echo "Transient dependency/network error detected (attempt $attempt/$max_attempts). Retrying in ${delay}s..." >&2
    sleep "$delay"
    attempt=$((attempt + 1))
  else
    echo "Non-transient failure detected (exit code $rc); not retrying." >&2
    exit "$rc"
  fi
done
