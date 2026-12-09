#!/usr/bin/env bash
# Runs a build command. If it fails because a download failed for a while
# (Maven Central refusing with HTTP 429, too many requests, or a server error
# such as 504 from Maven Central or GitHub, or a network timeout), waits two
# minutes and runs it once more. Other failures are not retried.
set -o pipefail
log=$(mktemp)
"$@" 2>&1 | tee "$log" && exit 0
grep -q -E '(status code|response code:) (429|5[0-9][0-9])|Read timed out|Connect timed out|Connection reset' "$log" || exit 1
echo "A download failed (the server was busy or did not answer); trying again in two minutes."
sleep 120
exec "$@"
