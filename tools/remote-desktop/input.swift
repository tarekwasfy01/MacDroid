// Copyright (c) 2026 Tarek Wasfy
// SPDX-License-Identifier: GPL-3.0-or-later
import CoreGraphics
import AppKit
import ScreenCaptureKit
import Foundation

func fail(_ message: String) -> Never {
    FileHandle.standardError.write(Data((message + "\n").utf8))
    exit(2)
}
let args = Array(CommandLine.arguments.dropFirst())
guard let action = args.first else { fail("Expected click, move, key or text") }
switch action {
case "request-capture-access":
    if CGPreflightScreenCaptureAccess() { exit(0) }
    if CGRequestScreenCaptureAccess() { exit(0) }
    if let settings = URL(string: "x-apple.systempreferences:com.apple.preference.security?Privacy_ScreenCapture") {
        NSWorkspace.shared.open(settings)
    }
    fail("Approve Screen Recording for the capture process in the macOS guest.")
case "capture-window":
    guard args.count == 3, let id = UInt32(args[1]), id > 0 else { fail("Expected window ID and output path") }
    guard #available(macOS 14, *) else { fail("Window capture requires macOS 14 or later") }
    guard CGPreflightScreenCaptureAccess() else {
        fail("MACDROID_CAPTURE_PERMISSION_REQUIRED")
    }
    Task {
        do {
            let content = try await SCShareableContent.excludingDesktopWindows(true, onScreenWindowsOnly: true)
            guard let window = content.windows.first(where: { $0.windowID == id }) else {
                fail("Window is unavailable to ScreenCaptureKit")
            }
            let configuration = SCStreamConfiguration()
            let scale = min(1, 900 / max(window.frame.width, window.frame.height, 1))
            configuration.width = max(1, Int(window.frame.width * scale))
            configuration.height = max(1, Int(window.frame.height * scale))
            configuration.showsCursor = false
            let filter = SCContentFilter(desktopIndependentWindow: window)
            let frame = try await SCScreenshotManager.captureImage(contentFilter: filter, configuration: configuration)
            guard let jpeg = NSBitmapImageRep(cgImage: frame).representation(using: .jpeg, properties: [:]) else {
                fail("Could not encode the captured window")
            }
            try jpeg.write(to: URL(fileURLWithPath: args[2]))
            exit(0)
        } catch { fail(error.localizedDescription) }
    }
    dispatchMain()
case "find-window":
    guard args.count == 2 else { fail("Expected application path") }
    let path = URL(fileURLWithPath: args[1]).standardizedFileURL
    let pids = Set(NSWorkspace.shared.runningApplications.compactMap { app -> Int32? in
        guard app.bundleURL?.standardizedFileURL == path else { return nil }
        return app.processIdentifier
    })
    let rows = CGWindowListCopyWindowInfo([.optionOnScreenOnly, .excludeDesktopElements],
                                         kCGNullWindowID) as? [[String: Any]] ?? []
    guard let row = rows.first(where: {
        guard let pid = $0[kCGWindowOwnerPID as String] as? Int32,
              let bounds = $0[kCGWindowBounds as String] as? [String: CGFloat],
              let rect = CGRect(dictionaryRepresentation: bounds as CFDictionary) else { return false }
        return pids.contains(pid) && ($0[kCGWindowLayer as String] as? Int) == 0
            && rect.width > 20 && rect.height > 20
    }), let id = row[kCGWindowNumber as String] as? UInt32 else { fail("No visible app window") }
    print(id)
case "window-click":
    guard (args.count == 4 || (args.count == 5 && args[4] == "right")), let id = UInt32(args[1]),
          let x = Double(args[2]), let y = Double(args[3]),
          x.isFinite, y.isFinite, (0...1).contains(x), (0...1).contains(y),
          let rows = CGWindowListCopyWindowInfo([.optionIncludingWindow], id) as? [[String: Any]],
          let row = rows.first(where: { ($0[kCGWindowNumber as String] as? UInt32) == id }),
          let bounds = row[kCGWindowBounds as String] as? [String: CGFloat],
          let rect = CGRect(dictionaryRepresentation: bounds as CFDictionary),
          rect.width > 0, rect.height > 0 else { fail("Window unavailable") }
    let point = CGPoint(x: rect.minX + x * rect.width, y: rect.minY + y * rect.height)
    let right = args.count == 5
    let types: [CGEventType] = right ? [.rightMouseDown, .rightMouseUp] : [.leftMouseDown, .leftMouseUp]
    for type in types {
        CGEvent(mouseEventSource: nil, mouseType: type, mouseCursorPosition: point, mouseButton: right ? .right : .left)?.post(tap: .cghidEventTap)
    }
case "windows":
    guard let windows = CGWindowListCopyWindowInfo([.optionOnScreenOnly, .excludeDesktopElements],
                                                   kCGNullWindowID) as? [[String: Any]] else {
        fail("No window server in this session")
    }
    let rows = windows.filter { ($0[kCGWindowLayer as String] as? Int) == 0 }
    guard let data = try? JSONSerialization.data(withJSONObject: rows, options: [.prettyPrinted]) else {
        fail("Could not encode window list")
    }
    FileHandle.standardOutput.write(data)
case "click", "move":
    guard args.count == 3, let x = Double(args[1]), let y = Double(args[2]),
          x.isFinite, y.isFinite, x >= 0, y >= 0 else { fail("Expected x y") }
    let point = CGPoint(x: x, y: y)
    if action == "move" {
        CGEvent(mouseEventSource: nil, mouseType: .mouseMoved, mouseCursorPosition: point, mouseButton: .left)?.post(tap: .cghidEventTap)
    } else {
        for type in [CGEventType.leftMouseDown, .leftMouseUp] {
            CGEvent(mouseEventSource: nil, mouseType: type, mouseCursorPosition: point, mouseButton: .left)?.post(tap: .cghidEventTap)
        }
    }
case "key":
    guard args.count == 2, let key = UInt16(args[1]) else { fail("Expected macOS virtual key code") }
    for down in [true, false] {
        CGEvent(keyboardEventSource: nil, virtualKey: key, keyDown: down)?.post(tap: .cghidEventTap)
    }
case "text":
    guard args.count == 2 else { fail("Expected text") }
    let text = Array(args[1].utf16)
    for down in [true, false] {
        guard let event = CGEvent(keyboardEventSource: nil, virtualKey: 0, keyDown: down) else { fail("Cannot create event") }
        text.withUnsafeBufferPointer { event.keyboardSetUnicodeString(stringLength: $0.count, unicodeString: $0.baseAddress) }
        event.post(tap: .cghidEventTap)
    }
default: fail("Unknown input action")
}
