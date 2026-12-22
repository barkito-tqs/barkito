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
# Compose refuses a missing one too, but only after the checks below; this fails first and says where.
: "${GRAFANA_ADMIN_PASSWORD:?set GRAFANA_ADMIN_PASSWORD in $env_file}"
: "${KEYCLOAK_DB_PASSWORD:?set KEYCLOAK_DB_PASSWORD in $env_file}"
: "${DISCORD_WEBHOOK_URL:?set DISCORD_WEBHOOK_URL in $env_file}"
public_url=${BARKITO_PUBLIC_URL:-https://deti-tqs-03.ua.pt}
public_url=${public_url%/}
https_port=${BARKITO_HTTPS_PORT:-443}
tls_dir=${BARKITO_TLS_DIR:-/opt/barkito/tls}
export BARKITO_PUBLIC_URL=$public_url BARKITO_TLS_DIR=$tls_dir

# The web serves HTTPS with a self-signed certificate. It is made the first time and kept in
# tls_dir, outside the checkout, so the browser's warning does not come back with every deploy. It
# is made again only if it does not match the host of the public address any more.
public_hostport=${public_url#*://}
public_hostport=${public_hostport%%/*}
public_host=${public_hostport%%:*}
public_port=443
[[ "$public_hostport" == *:* ]] && public_port=${public_hostport##*:}
export BARKITO_PUBLIC_HOSTPORT=$public_hostport BARKITO_PUBLIC_PORT=$public_port
if [[ "$public_host" =~ ^[0-9.]+$ ]]; then
  san="IP:$public_host"
  check=(-checkip "$public_host")
else
  san="DNS:$public_host"
  check=(-checkhost "$public_host")
fi
if ! { [ -s "$tls_dir/tls.crt" ] && [ -s "$tls_dir/tls.key" ] \
    && openssl x509 -in "$tls_dir/tls.crt" -noout "${check[@]}" > /dev/null; }; then
  echo "Making a self-signed certificate for $public_host in $tls_dir"
  mkdir -p "$tls_dir"
  openssl req -x509 -newkey rsa:2048 -nodes -days 3650 -subj "/CN=$public_host" \
    -addext "subjectAltName=$san" -keyout "$tls_dir/tls.key" -out "$tls_dir/tls.crt" 2> /dev/null
  # The web container's nginx runs as another user and has to read the key. The certificate is
  # self-signed and serves a demo, so the key is not worth more than that.
  chmod 755 "$tls_dir"
  chmod 644 "$tls_dir/tls.key" "$tls_dir/tls.crt"
fi

compose=(docker compose
  --project-directory "$repo_root"
  -f "$repo_root/docker-compose.yml"
  -f "$repo_root/docker-compose.deploy.yml")

# BRK-1299: keycloak-config is a one-shot (it applies keycloak/barkito-realm.json and exits), and
# `up --wait` fails on a container that exits even with status 0. So every other service is
# started with `up --wait`, and keycloak-config is run on its own after them: its exit status
# decides the deploy.
long_running=()
mapfile -t long_running < <("${compose[@]}" config --services | grep --invert-match --line-regexp keycloak-config)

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
  # keycloak-config is not run again: it would apply the realm file of this checkout, which the
  # rollback cannot restore. The realm stays as the last successful run left it in its database.
  "${compose[@]}" up --detach --no-build --wait --remove-orphans "${long_running[@]}" \
    || echo "Rollback failed: the deployment environment is down" >&2
  exit "$status"
}
trap rollback EXIT

echo "Deploying $(git -C "$repo_root" rev-parse --short HEAD)"
"${compose[@]}" up --detach --build --wait --remove-orphans "${long_running[@]}"
"${compose[@]}" run --rm keycloak-config \
  || { echo "keycloak-config could not apply keycloak/barkito-realm.json" >&2; exit 1; }

# Smoke test, through the web's HTTPS (the certificate is self-signed, hence --insecure). `up --wait`
# has already checked that every container is healthy. Nothing is minted to log in with, so it checks
# that Keycloak answers with the public issuer and that the API refuses a request without a token.
web=https://localhost:$https_port
discovery=$(curl --fail --silent --show-error --insecure --retry 10 --retry-connrefused --retry-delay 3 \
  "$web/auth/realms/barkito/.well-known/openid-configuration")
grep --quiet "\"issuer\":\"$public_url/auth/realms/barkito\"" <<< "$discovery" \
  || { echo "Smoke test: Keycloak's issuer is not $public_url/auth/realms/barkito" >&2; exit 1; }
status=$(curl --silent --show-error --insecure --output /dev/null --write-out '%{http_code}' \
  "$web/api/v1/docks")
[ "$status" = 401 ] \
  || { echo "Smoke test: GET /api/v1/docks without a token answered $status, not 401" >&2; exit 1; }
# Grafana is public behind its own login; its health endpoint needs none.
curl --fail --silent --show-error --insecure --retry 10 --retry-connrefused --retry-delay 3 \
  --output /dev/null "$web/grafana/api/health" \
  || { echo "Smoke test: GET /grafana/api/health did not answer 200" >&2; exit 1; }
# BRK-1265: the SLO alert rules are provisioned. The uids are those of
# monitoring/grafana/provisioning/alerting/slo-rules.yml. The credentials go in through stdin, so
# they are not on the command line.
slo_rule_uids=(slo1-find-boats-latency slo2-trip-loop-latency slo2-trip-loop-errors slo3-telemetry-lag)
grafana_password=${GRAFANA_ADMIN_PASSWORD//\\/\\\\}
grafana_password=${grafana_password//\"/\\\"}
alert_rules=$(curl --fail --silent --show-error --insecure --retry 10 --retry-connrefused --retry-delay 3 \
  --config - "$web/grafana/api/v1/provisioning/alert-rules" <<< "user = \"admin:$grafana_password\"") \
  || { echo "Smoke test: the SLO alert rules are not provisioned" >&2; exit 1; }
for uid in "${slo_rule_uids[@]}"; do
  grep --quiet "\"uid\":\"$uid\"" <<< "$alert_rules" \
    || { echo "Smoke test: the SLO alert rules are not provisioned" >&2; exit 1; }
done
# The metrics have no auth, so they must not be public; the SPA answers 200, hence the body is checked.
metrics=$(curl --silent --show-error --insecure "$web/actuator/prometheus")
! grep --quiet "jvm_" <<< "$metrics" \
  || { echo "Smoke test: /actuator/prometheus is reachable through the web" >&2; exit 1; }

trap - EXIT
docker image prune --force > /dev/null
echo "Deployed: $public_url"
