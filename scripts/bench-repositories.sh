#!/usr/bin/env bash
# Times the repository list two ways, see docs/benchmark.md:
#   cold = POST /api/portfolio/repositories/github-cache/refresh (calls GitHub live)
#   warm = GET  /api/portfolio/repositories                      (reads the DB cache only)
#
# Usage:
#   BASE_URL=http://localhost:8080 ACCESS_TOKEN=... ./scripts/bench-repositories.sh
#
# ACCESS_TOKEN is the user's own H-DevPo login JWT (the "accessToken" cookie). It is read from the
# environment and sent only to BASE_URL. Never commit it or paste it into the output you share.
#
# Optional: COLD_RUNS (default 5), WARM_RUNS (default 100), MODE=both|cold|warm (default both),
#           VISIBLE_ONLY=true to time the export's visible-only list instead of page 1.
set -euo pipefail

: "${BASE_URL:?set BASE_URL, e.g. http://localhost:8080 or https://host/milestone25}"
: "${ACCESS_TOKEN:?set ACCESS_TOKEN to your own login JWT (accessToken cookie)}"
COLD_RUNS="${COLD_RUNS:-5}"
WARM_RUNS="${WARM_RUNS:-100}"
MODE="${MODE:-both}"
LIST_QUERY="page=1&per_page=20"
[ "${VISIBLE_ONLY:-false}" = "true" ] && LIST_QUERY="visible_only=true"

BASE_URL="${BASE_URL%/}"
REFRESH_URL="$BASE_URL/api/portfolio/repositories/github-cache/refresh"
LIST_URL="$BASE_URL/api/portfolio/repositories?$LIST_QUERY"

# One request; prints "<seconds> <http status>". The token goes in a header, never in the URL.
timed() {
  curl -sS -o /dev/null -w '%{time_total} %{http_code}\n' \
    -H "Authorization: Bearer $ACCESS_TOKEN" -X "$1" "$2"
}

# Reads seconds (one per line) on stdin; prints n, min, median, p95, max in milliseconds.
summarize() {
  sort -n | awk '
    { v[NR] = $1 * 1000 }
    END {
      if (NR == 0) { print "  no successful requests"; exit }
      p95 = int(NR * 0.95 + 0.999); if (p95 < 1) p95 = 1; if (p95 > NR) p95 = NR
      med = (NR % 2) ? v[(NR + 1) / 2] : (v[NR / 2] + v[NR / 2 + 1]) / 2
      printf "  n=%d  min=%.1f ms  median=%.1f ms  p95=%.1f ms  max=%.1f ms\n", NR, v[1], med, v[p95], v[NR]
    }'
}

# run <label> <method> <url> <count>
run() {
  local label="$1" method="$2" url="$3" count="$4" out status secs failed=0
  local times
  times="$(mktemp)"
  echo "$label: $count x $method ${url#"$BASE_URL"}"
  for _ in $(seq 1 "$count"); do
    out="$(timed "$method" "$url")"
    secs="${out% *}"
    status="${out#* }"
    if [ "$status" = "200" ]; then
      echo "$secs" >> "$times"
    else
      failed=$((failed + 1))
    fi
  done
  summarize < "$times"
  [ "$failed" -gt 0 ] && echo "  $failed request(s) did not return 200 and are left out"
  rm -f "$times"
}

echo "H-DevPo repository list benchmark  $(date -u +%Y-%m-%dT%H:%M:%SZ)  base=$BASE_URL"

if [ "$MODE" = "both" ] || [ "$MODE" = "cold" ]; then
  # Sequential on purpose: one user refreshing at a time, as in the app. GitHub allows 5,000
  # authenticated requests an hour, and each refresh uses one request per 100 repositories.
  run "cold (live GitHub, cache refresh)" POST "$REFRESH_URL" "$COLD_RUNS"
fi

if [ "$MODE" = "both" ] || [ "$MODE" = "warm" ]; then
  timed GET "$LIST_URL" > /dev/null   # warm-up: JIT, connection pool and DB cache, not counted
  run "warm (DB cache hit, list)" GET "$LIST_URL" "$WARM_RUNS"
fi
