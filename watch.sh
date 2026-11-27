#!/usr/bin/env sh
# Repeatedly run the same authorized-site monitoring crawl. State persists in data/monitoring.
set -eu
cd "$(dirname "$0")"
INTERVAL="${CRAWLER_WATCH_INTERVAL_SECONDS:-21600}"
PROFILE="${CRAWLER_WATCH_PROFILE:-monitor}"
case "$INTERVAL" in *[!0-9]*|'') echo "CRAWLER_WATCH_INTERVAL_SECONDS must be a positive integer" >&2; exit 2;; esac
if [ "$INTERVAL" -lt 60 ]; then echo "Monitoring interval must be at least 60 seconds" >&2; exit 2; fi
mvn -q package
while true; do
  echo "[$(date -Iseconds)] Starting monitoring profile: $PROFILE"
  java -jar target/advanced-web-crawler-1.2.0.jar "$@" --profile "$PROFILE" || echo "Crawl run failed; next cycle remains scheduled."
  echo "Next crawl in $INTERVAL seconds. Press Ctrl+C to stop."
  sleep "$INTERVAL"
done
