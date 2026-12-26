#!/bin/bash
# Copyright (c) 2026 Tarek Wasfy
set -euo pipefail
repo=$(cd "$(dirname "$0")/../.." && pwd)
package="$repo/macos/MacDroidControl"
app="${1:-$repo/outputs/MacDroid Control.app}"
swift build --package-path "$package" --configuration release --product MacDroidControl
binary="$package/.build/release/MacDroidControl"
rm -rf "$app"
mkdir -p "$app/Contents/MacOS" "$app/Contents/Resources"
cp "$binary" "$app/Contents/MacOS/MacDroidControl"
cp "$repo/tools/cli/macdroid" "$app/Contents/Resources/macdroid"
cp "$repo/tools/cli/macdroid-mcp" "$app/Contents/Resources/macdroid-mcp"
viewer_dir="${MACDROID_SCRCPY_DIR:-$repo/build/local-deps/scrcpy}"
if [[ -x "$viewer_dir/scrcpy" && -f "$viewer_dir/scrcpy-server" ]]; then
    ditto "$viewer_dir" "$app/Contents/Resources/scrcpy"
fi
chmod 755 "$app/Contents/MacOS/MacDroidControl" "$app/Contents/Resources/macdroid"
cat > "$app/Contents/Info.plist" <<'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>CFBundleExecutable</key><string>MacDroidControl</string>
<key>CFBundleIdentifier</key><string>dev.macdroid.control</string>
<key>CFBundleName</key><string>MacDroid Control</string>
<key>CFBundlePackageType</key><string>APPL</string>
<key>CFBundleVersion</key><string>1</string>
<key>CFBundleShortVersionString</key><string>1.0.0</string>
<key>LSMinimumSystemVersion</key><string>13.0</string>
<key>NSHighResolutionCapable</key><true/>
<key>NSPrincipalClass</key><string>NSApplication</string>
</dict></plist>
PLIST
echo "$app"
