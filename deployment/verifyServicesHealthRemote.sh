#!/usr/bin/env bash
# Verifies that all Dataland services of the deployed environment report to be healthy.
# Spring services must answer /actuator/health with HTTP 200 and a top-level "status":"UP". Unlike /actuator/health/ping
# this also includes the database and RabbitMQ health indicators.
set -euo pipefail

base_url="https://${TARGETSERVER_URL}"
declare -A services
services["backend"]="/api/actuator/health"
services["internal-storage"]="/internal-storage/actuator/health"
services["document-manager"]="/documents/actuator/health"
services["api-key-manager"]="/api-keys/actuator/health"
services["qa-service"]="/qa/actuator/health"
services["user-service"]="/users/actuator/health"
services["community-manager"]="/community/actuator/health"
services["accounting-service"]="/accounting/actuator/health"
services["data-sourcing-service"]="/data-sourcing/actuator/health"
services["email-service"]="/email/actuator/health"
services["specification-service"]="/specifications/actuator/health"

# Keycloak is not a Spring service and has no actuator endpoint, so only its realm is checked.
keycloak_url="${base_url}/keycloak/realms/datalandsecurity/"

# Returns 0 if the url answers with HTTP 200 and the JSON body has a top-level status of UP.
# Only the top-level status counts, as show-details=always also lists the status of each component.
is_spring_service_up() {
  local url="$1" body_file http_code
  body_file="$(mktemp)"
  http_code="$(curl -sSL --max-time 10 -o "$body_file" -w '%{http_code}' "$url" || true)"
  if [[ "$http_code" == "200" ]] && jq -e '.status == "UP"' "$body_file" > /dev/null 2>&1; then
    rm -f "$body_file"
    return 0
  fi
  rm -f "$body_file"
  return 1
}

is_keycloak_up() {
  local http_code body
  body="$(mktemp)"
  http_code="$(curl -sSL --max-time 10 -o "$body" -w '%{http_code}' "$keycloak_url" || true)"
  if [[ "$http_code" == "200" ]] && grep -q 'datalandsecurity' "$body"; then rm -f "$body"; return 0; fi
  rm -f "$body"
  return 1
}

failed=0
check() {
  local name="$1" url="$2"; shift 2
  for _ in 1 2 3 4 5 6; do
    if "$@"; then echo "OK: $name"; return 0; fi
    sleep 10
  done
  echo "NOT HEALTHY: $name ($url)"
  failed=1
}

for service in "${!services[@]}"; do
  url="${base_url}${services[$service]}"
  check "$service" "$url" is_spring_service_up "$url"
done
check "keycloak" "$keycloak_url" is_keycloak_up

exit $failed
