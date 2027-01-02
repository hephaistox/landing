#!/usr/bin/env bash
# Starts target/landing.jar, measures its main pages (tools/audit.mjs, audit.json) in audit-report.json, fails when a
# page has an accessibility defect (socle:REQ-WAC-005), checks that an
# error of JavaScript in a page is counted (socle:REQ-JRW-004, #213), and stops it.
# Run by `bb audit`, which gives its port in LANDING_AUDIT_PORT, and stops what it started when it is interrupted. The rate limits are raised: the audit loads many pages in quick
# succession from one address. The password is the one of /stats, where the counts are read.
set -euo pipefail
cd "$(dirname "$0")/.."

mkdir -p target
port="${LANDING_AUDIT_PORT:-8089}"
site="http://localhost:$port"
node -e 'const fs = require("fs"); const a = JSON.parse(fs.readFileSync("audit.json")); a.baseUrl = process.argv[1]; fs.writeFileSync("target/audit.json", JSON.stringify(a))' "$site"
LANDING_PORT="$port" LANDING_LIMITS_FACTOR=100 LANDING_STATS_PASSWORD=audit java -jar target/landing.jar > target/server.log 2>&1 &
server=$!
trap 'kill $server 2>/dev/null || true' EXIT

for _ in $(seq 60); do
  if ! kill -0 $server 2> /dev/null; then
    cat target/server.log; exit 1
  fi
  if curl -sf -o /dev/null "$site/ping"; then
    node tools/audit.mjs target/audit.json audit-report.json --fail-on-accessibility
    STATS_PASSWORD=audit node test/browser/js-error-e2e.mjs "$site" /fr/index.html
    exit
  fi
  sleep 1
done
echo "The server did not answer"
cat target/server.log
exit 1
