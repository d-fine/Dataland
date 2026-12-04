#!/usr/bin/env bash
# Verifies that all Dataland services of the deployed environment report to be healthy.
set -euo pipefail

base_url="https://${TARGETSERVER_URL}"
declare -A services
services["backend"]="/api/actuator/health/ping"
services["internal-storage"]="/internal-storage/actuator/health/ping"
services["document-manager"]="/documents/actuator/health/ping"
services["api-key-manager"]="/api-keys/actuator/health/ping"
services["qa-service"]="/qa/actuator/health/ping"
services["user-service"]="/users/actuator/health/ping"
services["community-manager"]="/community/actuator/health/ping"
services["keycloak"]="/keycloak/realms/datalandsecurity/"

failed=0
for service in "${!services[@]}"; do
  url="${base_url}${services[$service]}"
  ok=false
  for _ in 1 2 3 4 5 6; do
    if curl -sSL --max-time 10 "$url" | grep -q 'UP\|alive\|datalandsecurity'; then ok=true; break; fi
    sleep 10
  done
  if [[ "$ok" == true ]]; then echo "OK: $service"; else echo "NOT HEALTHY: $service ($url)"; failed=1; fi
done
exit $failed
