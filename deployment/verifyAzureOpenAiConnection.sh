#!/usr/bin/env bash
# Verifies that the Azure OpenAI endpoint used by the company service (proxy finder) is reachable with the configured
# API key. It does not run a model, so it is free of charge and fast. The actual proxy search is tested in the preview CD.
set -euo pipefail

: "${AZURE_OPENAI_ENDPOINT:?AZURE_OPENAI_ENDPOINT is not set}"
: "${AZURE_OPENAI_API_KEY:?AZURE_OPENAI_API_KEY is not set}"
: "${AZURE_OPENAI_DEPLOYMENT_NAME:?AZURE_OPENAI_DEPLOYMENT_NAME is not set}"

# The endpoint has to end with /openai/v1 (Azure v1 API, see provider-azure.properties of the company service).
if [[ "$AZURE_OPENAI_ENDPOINT" != */openai/v1 && "$AZURE_OPENAI_ENDPOINT" != */openai/v1/ ]]; then
  echo "AZURE_OPENAI_ENDPOINT must end with /openai/v1"
  exit 1
fi
url="${AZURE_OPENAI_ENDPOINT%/}/models"

http_status="000"
for attempt in 1 2 3; do
  http_status=$(curl -sS -o /dev/null -w '%{http_code}' --max-time 20 -H "api-key: ${AZURE_OPENAI_API_KEY}" "$url" || true)
  if [[ "$http_status" == "200" ]]; then
    echo "Azure OpenAI is reachable and accepts the API key (deployment: ${AZURE_OPENAI_DEPLOYMENT_NAME})."
    exit 0
  fi
  echo "Attempt ${attempt}: Azure OpenAI answered with HTTP ${http_status}."
  sleep 10
done
echo "Azure OpenAI is not reachable or rejects the API key (last status: ${http_status})."
exit 1
