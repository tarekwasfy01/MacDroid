// Copyright (c) 2026 Tarek Wasfy
// SPDX-License-Identifier: GPL-3.0-or-later
import AppKit

final class PanelImage: NSImageView {
    var tap: ((CGFloat, CGFloat) -> Void)?
    var guestText: ((String) -> Void)?
    var keyPress: ((Int, Bool, Bool, Bool, Bool) -> Void)?

    override var acceptsFirstResponder: Bool { true }

    override func mouseDown(with event: NSEvent) {
        window?.makeFirstResponder(self)
        super.mouseDown(with: event)
    }

    override func mouseUp(with event: NSEvent) {
        guard let tap, let size = image?.size, size.width > 0, size.height > 0 else { return }
        let scale = min(bounds.width / size.width, bounds.height / size.height)
        let rect = CGRect(x: bounds.midX - size.width * scale / 2,
                          y: bounds.midY - size.height * scale / 2,
                          width: size.width * scale, height: size.height * scale)
        let point = convert(event.locationInWindow, from: nil)
        guard rect.contains(point) else { return }
        tap((point.x - rect.minX) / rect.width, (rect.maxY - point.y) / rect.height)
    }

    override func keyDown(with event: NSEvent) {
        if let guestText, let text = event.characters, !text.isEmpty,
           !event.modifierFlags.contains(.command) {
            guestText(text)
            return
        }
        guard let keyPress, let character = event.charactersIgnoringModifiers?.lowercased(),
              let usage = Self.hidUsage(character) else {
            super.keyDown(with: event)
            return
        }
        let flags = event.modifierFlags
        keyPress(usage, flags.contains(.shift), flags.contains(.control),
                 flags.contains(.option), flags.contains(.command))
    }

    private static func hidUsage(_ value: String) -> Int? {
        if value.count == 1, let character = value.first {
            if let index = "abcdefghijklmnopqrstuvwxyz".firstIndex(of: character) {
                return 0x04 + "abcdefghijklmnopqrstuvwxyz".distance(from: "abcdefghijklmnopqrstuvwxyz".startIndex, to: index)
            }
            if let index = "123456789".firstIndex(of: character) {
                return 0x1e + "123456789".distance(from: "123456789".startIndex, to: index)
            }
        }
        let keys: [String: Int] = [
            "0":0x27, "\r":0x28, "\n":0x28, "\u{1b}":0x29, "\u{7f}":0x2a,
            "\t":0x2b, " ":0x2c, "-":0x2d, "=":0x2e, "[":0x2f, "]":0x30,
            "\\":0x31, ";":0x33, "'":0x34, "`":0x35, ",":0x36, ".":0x37, "/":0x38,
            "\u{f700}":0x52, "\u{f701}":0x51, "\u{f702}":0x50, "\u{f703}":0x4f
        ]
        return keys[value]
    }
}

final class WindowViewer: NSObject, NSApplicationDelegate {
    let remote: String
    let arguments: [String]
    let windowID: String?
    let window = NSWindow(
        contentRect: NSRect(x: 0, y: 0, width: 800, height: 500),
        styleMask: [.titled, .closable, .miniaturizable, .resizable],
        backing: .buffered, defer: false
    )
    let image = PanelImage()
    let status = NSTextField(labelWithString: "Connecting to the guest window…")
    let worker = DispatchQueue(label: "dev.macdroid.window-frame")
    let inputWorker = DispatchQueue(label: "dev.macdroid.window-input")
    private var sendingTap = false
    private var streamProcess: Process?
    private var requestedMacCaptureAccess = false

    init(remote: String, arguments: [String], windowID: String?) {
        self.remote = remote
        self.arguments = arguments
        self.windowID = windowID
    }

    func applicationDidFinishLaunching(_ notification: Notification) {
        image.imageScaling = .scaleProportionallyUpOrDown
        status.lineBreakMode = .byTruncatingTail
        let content = NSView()
        window.contentView = content
        for view in [image as NSView, status] {
            view.translatesAutoresizingMaskIntoConstraints = false
            content.addSubview(view)
        }
        NSLayoutConstraint.activate([
            image.topAnchor.constraint(equalTo: content.topAnchor),
            image.leadingAnchor.constraint(equalTo: content.leadingAnchor),
            image.trailingAnchor.constraint(equalTo: content.trailingAnchor),
            image.bottomAnchor.constraint(equalTo: status.topAnchor, constant: -5),
            status.leadingAnchor.constraint(equalTo: content.leadingAnchor, constant: 10),
            status.trailingAnchor.constraint(equalTo: content.trailingAnchor, constant: -10),
            status.bottomAnchor.constraint(equalTo: content.bottomAnchor, constant: -7)
        ])
        let iosWindow = arguments.contains("ios-screenshot") || arguments.contains("ios-stream")
        window.title = iosWindow ? "MacDroid iOS" : "MacDroid Guest Window"
        if iosWindow {
            image.tap = { [weak self] x, y in self?.sendTap(x: x, y: y) }
            image.keyPress = { [weak self] usage, shift, control, alt, command in
                self?.sendKey(usage: usage, shift: shift, control: control, alt: alt, command: command)
            }
        } else if let windowID {
            image.tap = { [weak self] x, y in
                self?.sendGuestInput(["window-click", windowID, String(Double(x)), String(Double(y))])
            }
            image.guestText = { [weak self] text in self?.sendGuestInput(["text", text]) }
        }
        window.center()
        window.makeKeyAndOrderFront(nil)
        window.makeFirstResponder(image)
        NSApp.activate(ignoringOtherApps: true)
        if arguments.last == "ios-screenshot" {
            worker.async { [self] in
                let process = Process()
                process.executableURL = URL(fileURLWithPath: remote)
                process.arguments = Array(arguments.dropLast()) + ["ios-open"]
                process.standardOutput = FileHandle.nullDevice
                process.standardError = FileHandle.nullDevice
                do {
                    try process.run()
                    process.waitUntilExit()
                } catch {
                    DispatchQueue.main.async { [self] in status.stringValue = error.localizedDescription }
                }
                DispatchQueue.main.async { [self] in refresh() }
            }
        } else {
            refresh()
        }
    }

    private func sendGuestInput(_ input: [String]) {
        inputWorker.async { [self] in
            let process = Process()
            process.executableURL = URL(fileURLWithPath: remote)
            process.arguments = Array(arguments.dropLast(3)) + ["input"] + input
            process.standardOutput = FileHandle.nullDevice
            process.standardError = FileHandle.nullDevice
            do { try process.run(); process.waitUntilExit() }
            catch { DispatchQueue.main.async { [self] in status.stringValue = error.localizedDescription } }
        }
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool {
        true
    }

    func applicationWillTerminate(_ notification: Notification) {
        if let process = streamProcess, process.isRunning { process.terminate() }
    }

    private func sendTap(x: CGFloat, y: CGFloat) {
        guard !sendingTap else { return }
        sendingTap = true
        let tapArguments = Array(arguments.dropLast()) + ["ios-tap", "--x", String(Double(x)),
                                                          "--y", String(Double(y))]
        inputWorker.async { [self] in
            let process = Process()
            process.executableURL = URL(fileURLWithPath: remote)
            process.arguments = tapArguments
            process.standardOutput = FileHandle.nullDevice
            process.standardError = FileHandle.nullDevice
            do {
                try process.run()
                process.waitUntilExit()
            } catch {
                DispatchQueue.main.async { [self] in status.stringValue = error.localizedDescription }
            }
            DispatchQueue.main.async { [self] in sendingTap = false }
        }
    }

    private func refresh() {
        if arguments.last == "ios-stream" {
            startStream()
            return
        }
        worker.async { [self] in
            let process = Process()
            let output = Pipe()
            process.executableURL = URL(fileURLWithPath: remote)
            process.arguments = arguments
            process.standardOutput = output
            process.standardError = output
            let data: Data
            let succeeded: Bool
            do {
                try process.run()
                data = output.fileHandleForReading.readDataToEndOfFile()
                process.waitUntilExit()
                succeeded = process.terminationStatus == 0
            } catch {
                data = Data(error.localizedDescription.utf8)
                succeeded = false
            }
            DispatchQueue.main.async { [self] in
                if succeeded, let frame = NSImage(data: data) {
                    if image.image == nil { window.contentAspectRatio = frame.size }
                    image.image = frame
                    status.stringValue = "Guest window preview"
                } else {
                    let message = String(decoding: data.prefix(300), as: UTF8.self)
                        .trimmingCharacters(in: .whitespacesAndNewlines)
                    if windowID != nil && message.contains("MACDROID_CAPTURE_PERMISSION_REQUIRED") {
                        status.stringValue = "Approve Screen Recording in the macOS guest. Reconnecting automatically…"
                        if !requestedMacCaptureAccess {
                            requestedMacCaptureAccess = true
                            requestMacCaptureAccess()
                        }
                    } else {
                        status.stringValue = message
                    }
                    if status.stringValue.isEmpty { status.stringValue = "No frame received. Retrying…" }
                }
                DispatchQueue.main.asyncAfter(deadline: .now() + (succeeded ? 0.4 : 2)) { [self] in
                    refresh()
                }
            }
        }
    }

    private func requestMacCaptureAccess() {
        let process = Process()
        process.executableURL = URL(fileURLWithPath: remote)
        process.arguments = Array(arguments.dropLast(3)) + ["input", "request-capture-access"]
        process.standardOutput = FileHandle.nullDevice
        process.standardError = FileHandle.nullDevice
        do {
            try process.run()
            streamProcess = process
        } catch {
            status.stringValue = "Could not open the guest Screen Recording settings: " + error.localizedDescription
        }
    }

    private func startStream() {
        worker.async { [self] in
            let process = Process()
            let output = Pipe()
            process.executableURL = URL(fileURLWithPath: remote)
            process.arguments = arguments
            process.standardOutput = output
            process.standardError = FileHandle.nullDevice
            defer {
                if process.isRunning { process.terminate() }
                DispatchQueue.main.asyncAfter(deadline: .now() + 3) { [weak self] in
                    guard let self, self.window.isVisible else { return }
                    self.startStream()
                }
            }
            do {
                try process.run()
                streamProcess = process
                let input = output.fileHandleForReading
                var buffered = Data()
                let boundary = Data("--macdroidframe\r\n".utf8)
                let headerTerminator = Data("\r\n\r\n".utf8)
                while true {
                    guard let next = try input.read(upToCount: 65536), !next.isEmpty else { break }
                    buffered.append(next)
                    while true {
                        guard buffered.starts(with: boundary) else {
                            if let found = buffered.range(of: boundary) {
                                buffered.removeSubrange(..<found.lowerBound)
                                continue
                            }
                            else if buffered.count > boundary.count { buffered = Data(buffered.suffix(boundary.count)) }
                            break
                        }
                        let headerStart = buffered.index(buffered.startIndex, offsetBy: boundary.count)
                        guard let headerEnd = buffered[headerStart...].range(of: headerTerminator) else {
                            if buffered.count > 8192 {
                                throw NSError(domain: "MacDroidStream", code: 2,
                                              userInfo: [NSLocalizedDescriptionKey: "Invalid iOS frame header"])
                            }
                            break
                        }
                        let header = String(decoding: buffered[headerStart..<headerEnd.lowerBound], as: UTF8.self)
                        guard let lengthLine = header.components(separatedBy: "\r\n").first(where: { $0.lowercased().hasPrefix("content-length:") }),
                              let length = Int(lengthLine.split(separator: ":", maxSplits: 1).last?.trimmingCharacters(in: .whitespaces) ?? ""),
                              length > 0, length <= 32 * 1024 * 1024 else {
                            throw NSError(domain: "MacDroidStream", code: 1,
                                          userInfo: [NSLocalizedDescriptionKey: "Invalid iOS frame length"])
                        }
                        let bodyStart = headerEnd.upperBound
                        guard buffered.endIndex - bodyStart >= length + 2 else { break }
                        let frameData = Data(buffered[bodyStart..<(bodyStart + length)])
                        buffered.removeSubrange(..<(bodyStart + length + 2))
                        DispatchQueue.main.async { [self] in
                            if let frame = NSImage(data: frameData) {
                                if image.image == nil { window.contentAspectRatio = frame.size }
                                image.image = frame
                                status.stringValue = "Live iOS panel · streaming"
                            }
                        }
                    }
                }
                process.waitUntilExit()
                DispatchQueue.main.async { [self] in status.stringValue = "iOS stream disconnected. Reconnecting…" }
            } catch {
                DispatchQueue.main.async { [self] in status.stringValue = error.localizedDescription }
            }
        }
    }

    private func sendKey(usage: Int, shift: Bool, control: Bool, alt: Bool, command: Bool) {
        // Queue every keystroke on the serial input worker, even during a tap
        // or a previous key request. Dropping events makes typing unreliable.
        var keyArguments = Array(arguments.dropLast()) + ["ios-key", "--page", "7", "--usage", String(usage)]
        if shift { keyArguments.append("--shift") }
        if control { keyArguments.append("--control") }
        if alt { keyArguments.append("--alt") }
        if command { keyArguments.append("--command") }
        inputWorker.async { [self] in
            let process = Process()
            process.executableURL = URL(fileURLWithPath: remote)
            process.arguments = keyArguments
            process.standardOutput = FileHandle.nullDevice
            process.standardError = FileHandle.nullDevice
            do { try process.run(); process.waitUntilExit() }
            catch { DispatchQueue.main.async { [self] in status.stringValue = error.localizedDescription } }
        }
    }
}

let arguments = Array(CommandLine.arguments.dropFirst())
guard arguments.count >= 2, let target = arguments.last,
      target == "ios" || UInt32(target).map({ $0 > 0 }) == true else {
    FileHandle.standardError.write(Data("Usage: WindowViewer.swift MACDROID_CLI [-s SERIAL | --server URL] WINDOW_ID|ios\n".utf8))
    exit(2)
}
let app = NSApplication.shared
let frameArguments = target == "ios" ? [arguments.contains("--server") ? "ios-stream" : "ios-screenshot"] : ["window-frame", target, "-"]
let viewer = WindowViewer(remote: arguments[0],
                          arguments: Array(arguments.dropFirst().dropLast()) + frameArguments,
                          windowID: target == "ios" ? nil : target)
app.setActivationPolicy(.regular)
app.delegate = viewer
app.run()
