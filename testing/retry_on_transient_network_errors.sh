#!/usr/bin/env bash
# Runs the given command and retries it (with short waits) if it failed because of a transient network problem.
# Usage: ./testing/retry_on_transient_network_errors.sh ./gradlew <tasks...>
set -uo pipefail

retry_delays=(5 10)
transient_error_pattern='Received status code 429|Too Many Requests|Could not GET|Could not HEAD|Connection reset|Read timed out|Connect timed out|Premature end of Content-Length'

output_file=$(mktemp)
trap 'rm -f "$output_file"' EXIT

attempt=1
max_attempts=$((${#retry_delays[@]} + 1))
while true; do
  "$@" 2>&1 | tee "$output_file"
  exit_code=${PIPESTATUS[0]}
  if [ "$exit_code" -eq 0 ]; then
    exit 0
  fi
  if [ "$attempt" -ge "$max_attempts" ] || ! grep -qE "$transient_error_pattern" "$output_file"; then
    exit "$exit_code"
  fi
  delay=${retry_delays[$((attempt - 1))]}
  echo "Attempt $attempt/$max_attempts failed with a transient network error. Retrying in ${delay}s..."
  sleep "$delay"
  attempt=$((attempt + 1))
done
