#!/bin/sh
# Copyright (c) 2026 Tarek Wasfy
# SPDX-License-Identifier: GPL-3.0-or-later
set -eu
umask 077
directory=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
exec >> "$directory/mcp.log" 2>&1
uid=$(/usr/bin/id -u)
if ! /bin/launchctl print "gui/$uid" >/dev/null 2>&1; then
    echo "Cannot access the macOS desktop bootstrap for uid $uid"
    exit 1
fi
if [ "${1:-}" = "--register" ]; then
    # Build and request permission from the same executable used for capture.
    # macOS still requires the user to approve Screen Recording in Settings.
    if "$directory/guest.sh" build-input; then
        if [ ! -e "$directory/capture-requested" ]; then
            : > "$directory/capture-requested"
            "$directory/input" request-capture-access || \
                echo "Screen Recording approval is required in System Settings."
        fi
    else
        echo "Could not build the desktop capture helper."
    fi
    domain="gui/$uid"
    label=dev.macdroid.desktop-mcp
    agent="$HOME/Library/LaunchAgents/$label.plist"
    if ! /bin/launchctl print "$domain/$label" >/dev/null 2>&1; then
        /bin/launchctl bootstrap "$domain" "$agent"
    fi
    exec /bin/launchctl kickstart "$domain/$label"
fi
echo "Starting MacDroid MCP in desktop session for uid $uid"
exec "$directory/workspace-mcp" -listen 127.0.0.1:18768 \
    -profile full -root computer=/ -token-file "$directory/token"
