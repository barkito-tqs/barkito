#!/usr/bin/env bash
# D4: builds the checked-out commit and (re)starts the deployment environment, then smoke-tests it.
# Usage:
#   .github/scripts/deploy.sh /opt/barkito/deploy.env
set -euo pipefail

env_file=${1:?usage: deploy.sh <deployment env file, see deploy.env.example>}
repo_root=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)

# KEY=value lines, values taken literally: never sourced, so a secret with $, quotes or spaces
# is neither expanded nor run.
while IFS= read -r line || [ -n "$line" ]; do
  line=${line%$'\r'}
  [[ -z "$line" || "$line" == \#* ]] && continue
  [[ "$line" =~ ^([A-Z_][A-Z0-9_]*)=(.*)$ ]] || { echo "Malformed line in $env_file: $line" >&2; exit 1; }
  export "${BASH_REMATCH[1]}=${BASH_REMATCH[2]}"
done < "$env_file"
: "${BARKITO_DEMO_JWT_SECRET:?BARKITO_DEMO_JWT_SECRET is missing from $env_file}"
web_port=${BARKITO_WEB_PORT:-80}

# Until the identity provider (US-01), the web UI acts as each persona with a token per role.
# Deploys happen once per iteration, so the tokens outlive the gap between two deploys.
readonly TOKEN_LIFETIME_SECONDS=$((60 * 24 * 3600))
readonly ROLES=(END_USER OPERATOR TECHNICIAN CLIENT_MANAGER ADMIN)

base64url() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }

# Subject dev-<role>: the seeded technician's id.
mint_token() {
  local role=$1 now header payload signature
  now=$(date +%s)
  header=$(printf '{"alg":"HS256","typ":"JWT"}' | base64url)
  payload=$(printf '{"iss":"barkito-demo","sub":"dev-%s","iat":%d,"exp":%d,"realm_access":{"roles":["%s"]}}' \
    "${role,,}" "$now" "$((now + TOKEN_LIFETIME_SECONDS))" "$role" | base64url)
  # The secret is read from the environment, not argv, so other users of the VM cannot see it in ps.
  signature=$(printf '%s.%s' "$header" "$payload" | python3 -c '
import hashlib, hmac, os, sys
key = os.environ["BARKITO_DEMO_JWT_SECRET"].encode()
sys.stdout.buffer.write(hmac.new(key, sys.stdin.buffer.read(), hashlib.sha256).digest())' \
    | base64url)
  printf '%s.%s.%s' "$header" "$payload" "$signature"
}

tokens=""
for role in "${ROLES[@]}"; do
  tokens+="${tokens:+,}\"$role\":\"$(mint_token "$role")\""
done
export BARKITO_DEMO_TOKENS="{$tokens}"

compose=(docker compose
  --project-directory "$repo_root"
  -f "$repo_root/docker-compose.yml"
  -f "$repo_root/docker-compose.deploy.yml")

# The images this repository builds (no tag, unlike postgres) that are on the VM now are kept as
# :previous; a failed deploy puts them back, so the VM keeps serving the last good version.
# The database is not rolled back: migrations the new version applied stay applied.
previous_images=()
for image in $("${compose[@]}" config --images | grep --invert-match ':'); do
  if docker image inspect "$image" > /dev/null 2>&1; then
    docker tag "$image" "$image:previous"
    previous_images+=("$image")
  fi
done

rollback() {
  local status=$?
  [ "$status" -eq 0 ] || [ "${#previous_images[@]}" -eq 0 ] && return
  echo "Deploy failed; rolling back to the previous images" >&2
  for image in "${previous_images[@]}"; do
    docker tag "$image:previous" "$image"
  done
  "${compose[@]}" up --detach --no-build --wait --remove-orphans \
    || echo "Rollback failed: the deployment environment is down" >&2
  exit "$status"
}
trap rollback EXIT

echo "Deploying $(git -C "$repo_root" rev-parse --short HEAD)"
"${compose[@]}" up --detach --build --wait --remove-orphans

curl --fail --silent --show-error --retry 5 --retry-connrefused --retry-delay 3 \
  "http://localhost:$web_port/" > /dev/null
docks=$(curl --fail --silent --show-error -H "Authorization: Bearer $(mint_token OPERATOR)" \
  "http://localhost:$web_port/api/v1/docks")
# The first dock of DevDockSeeder, whose fixed id the web UI also uses.
readonly SEEDED_DOCK_ID=d0c0a000-0000-4000-8000-000000000001
grep --quiet "$SEEDED_DOCK_ID" <<< "$docks" \
  || { echo "Smoke test: GET /api/v1/docks has no dock $SEEDED_DOCK_ID (demo seed data)" >&2; exit 1; }

trap - EXIT
docker image prune --force > /dev/null
echo "Deployed: web UI on port $web_port"
