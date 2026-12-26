#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (c) 2026 Tarek Wasfy
set -eu
[ "$(/usr/bin/id -u)" = 0 ] || { echo "Administrator approval required"; exit 1; }
stage=/Users/darwin/MacDroid/guest-worker/desktop/privileged-mcp
dest=/Library/PrivilegedHelperTools/dev.macdroid.mcp
plist=/Library/LaunchDaemons/dev.macdroid.mcp.plist
label=system/dev.macdroid.mcp
case "${1:-install}" in
install)
    /bin/launchctl bootout "$label" 2>/dev/null || true
    /bin/mkdir -p "$dest"
    /usr/sbin/chown root:wheel "$dest"
    /bin/chmod 700 "$dest"
    /usr/bin/install -o root -g wheel -m 755 "$stage/workspace-mcp" "$dest/workspace-mcp"
    /usr/bin/install -o root -g wheel -m 600 "$stage/token" "$dest/token"
    /usr/bin/install -o root -g wheel -m 644 "$stage/daemon.plist" "$plist"
    /bin/launchctl bootstrap system "$plist"
    /bin/launchctl kickstart -k "$label"
    /bin/rm -f "$stage/token"
    echo "MacDroid privileged MCP installed."
    ;;
remove)
    /bin/launchctl bootout "$label" 2>/dev/null || true
    /bin/rm -f "$plist" "$dest/workspace-mcp" "$dest/token"
    /bin/rmdir "$dest" 2>/dev/null || true
    echo "MacDroid privileged MCP removed."
    ;;
*) exit 2 ;;
esac
