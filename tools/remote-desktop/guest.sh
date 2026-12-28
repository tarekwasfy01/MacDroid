#!/bin/sh
# Copyright (c) 2026 Tarek Wasfy
# SPDX-License-Identifier: GPL-3.0-or-later
set -eu
base=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
session_user=${MACDROID_GUI_USER:-darwin}
session() {
    uid=$(/usr/bin/id -u "$session_user") || { echo "GUI user unavailable" >&2; exit 1; }
    if [ "$(/usr/bin/id -u)" = "$uid" ]; then
        "$@"
        return
    fi
    /bin/launchctl asuser "$uid" /usr/bin/sudo -n -u "$session_user" "$@"
}
case "${1:-status}" in
    status)
        /usr/bin/uname -m
        /usr/bin/sw_vers
        /usr/bin/id "$session_user" || true
        uid=$(/usr/bin/id -u "$session_user" 2>/dev/null || echo 0)
        if /bin/launchctl print "gui/$uid" >/dev/null 2>&1; then
            echo "gui_session=available"
        else
            echo "gui_session=unavailable"
        fi
        ;;
    launch)
        [ "$#" -eq 2 ] || { echo "launch requires an absolute app path" >&2; exit 2; }
        case "$2" in /*.app) ;; *) echo "Expected absolute .app path" >&2; exit 2;; esac
        [ -d "$2/Contents" ] || { echo "App bundle not found" >&2; exit 1; }
        session /usr/bin/open -a "$2"
        ;;
    screenshot)
        [ "$#" -eq 2 ] || { echo "screenshot requires an output path" >&2; exit 2; }
        # The GUI user must be able to write to the destination.
        session /usr/sbin/screencapture -x -t png "$2"
        [ -s "$2" ] || { echo "No screenshot produced; check GUI and Screen Recording permission" >&2; exit 1; }
        ;;
    capture)
        # Keep screenshot bytes in a private temporary file owned by the GUI user.
        session /bin/sh -s <<'CAPTURE'
set -eu
f=$(mktemp /private/tmp/macdroid-capture-XXXXXX)
trap 'rm -f "$f"' EXIT
/usr/sbin/screencapture -x -t png "$f"
[ -s "$f" ] || { echo "No display image" >&2; exit 1; }
printf 'MACDROID_PNG_BEGIN\n'
/usr/bin/base64 -i "$f"
printf '\nMACDROID_PNG_END\n'
CAPTURE
        ;;
    input)
        shift
        [ -x "$base/input" ] || { echo "Build input helper first" >&2; exit 1; }
        if [ "$(/usr/bin/id -un)" = "$session_user" ]; then
            exec "$base/input" "$@"
        fi
        session "$base/input" "$@"
        ;;
    windows)
        [ -x "$base/input" ] || { echo "Run build-input first" >&2; exit 1; }
        session "$base/input" windows
        ;;
    build-input)
        if [ ! -x "$base/input" ] || [ "$base/input.swift" -nt "$base/input" ]; then
            temp=$(/usr/bin/mktemp "$base/.input.XXXXXX")
            trap 'rm -f "$temp"' EXIT
            /usr/bin/xcrun swiftc "$base/input.swift" -o "$temp"
            /bin/mv -f "$temp" "$base/input"
        fi
        ;;
    list)
        /usr/bin/find /Applications -maxdepth 2 -name '*.app' -prune -print
        ;;
    *)
        echo "Usage: guest.sh status|list|launch APP|screenshot FILE|capture|build-input|input ARGS" >&2
        exit 2
        ;;
esac
