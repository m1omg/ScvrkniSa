#!/bin/sh
# Checks that Shrink!'s window opens on Linux: starts a virtual screen (Xvfb),
# runs the given command and waits up to a minute for a window called "Shrink!".
# Needs Xvfb and xwininfo. Used by the package tests:
#
#   tools/check-linux-window.sh shrink
set -u

display=:99
Xvfb "$display" -screen 0 1280x800x24 -nolisten tcp > /dev/null 2>&1 &
xvfb=$!
log=$(mktemp)
DISPLAY=$display "$@" > "$log" 2>&1 &
app=$!

result=1
waited=0
while [ "$waited" -lt 60 ]; do
    if ! kill -0 "$app" 2> /dev/null; then
        echo "Shrink! quit before its window opened:"
        break
    fi
    if DISPLAY=$display xwininfo -root -tree 2> /dev/null | grep -q '"Shrink!'; then
        echo "Shrink!'s window opened after about $waited s."
        result=0
        break
    fi
    sleep 1
    waited=$((waited + 1))
done
[ "$waited" -lt 60 ] || echo "No window after a minute:"
kill "$app" 2> /dev/null
sleep 1
[ "$result" -eq 0 ] || cat "$log"
kill "$xvfb" 2> /dev/null
rm -f "$log"
exit "$result"
