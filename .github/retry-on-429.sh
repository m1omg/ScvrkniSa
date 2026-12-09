#!/usr/bin/env bash
# Runs a build command. If it fails because Maven Central refused downloads
# (HTTP 429, too many requests), waits two minutes and runs it once more.
# Other failures are not retried.
set -o pipefail
log=$(mktemp)
"$@" 2>&1 | tee "$log" && exit 0
grep -q 'status code 429' "$log" || exit 1
echo "Maven Central refused downloads (HTTP 429); trying again in two minutes."
sleep 120
exec "$@"
