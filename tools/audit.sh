#!/usr/bin/env bash
# Starts target/landing.jar, measures its main pages (tools/audit.mjs, audit.json) in audit-report.json, fails when a
# page has an accessibility defect (tools/audit-accessibility.mjs, socle:REQ-WAC-005), checks that an
# error of JavaScript in a page is counted (socle:REQ-JRW-004, #213), and stops it.
# Its port is its own: `bb local` may be running on 8080. The rate limits are raised: the audit loads many pages in quick
# succession from one address. The password is the one of /stats, where the counts are read.
set -euo pipefail
cd "$(dirname "$0")/.."

mkdir -p target
LANDING_PORT=8089 LANDING_LIMITS_FACTOR=100 LANDING_STATS_PASSWORD=audit java -jar target/landing.jar > target/server.log 2>&1 &
server=$!
trap 'kill $server 2>/dev/null || true' EXIT

for _ in $(seq 60); do
  if ! kill -0 $server 2> /dev/null; then
    cat target/server.log; exit 1
  fi
  if curl -sf -o /dev/null http://localhost:8089/ping; then
    node tools/audit.mjs audit.json audit-report.json
    node tools/audit-accessibility.mjs audit-report.json
    STATS_PASSWORD=audit node test/browser/js-error-e2e.mjs http://localhost:8089 /fr/index.html
    exit
  fi
  sleep 1
done
echo "The server did not answer"
cat target/server.log
exit 1
