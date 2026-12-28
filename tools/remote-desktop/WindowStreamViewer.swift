// Copyright (c) 2026 Tarek Wasfy
// SPDX-License-Identifier: GPL-3.0-or-later
import AppKit

final class ImagePanel: NSImageView {
    var clicked: ((Double, Double) -> Void)?
    var rightClicked: ((Double, Double) -> Void)?
    var typed: ((String) -> Void)?
    override var acceptsFirstResponder: Bool { true }
    override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }
    var specialKey: ((UInt16) -> Void)?
    override func mouseUp(with event: NSEvent) {
        forwardClick(event, right: false)
    }
    override func rightMouseUp(with event: NSEvent) {
        forwardClick(event, right: true)
    }
    private func forwardClick(_ event: NSEvent, right: Bool) {
        guard let size = image?.size, size.width > 0, size.height > 0 else { return }
        let scale = min(bounds.width / size.width, bounds.height / size.height)
        let width = size.width * scale, height = size.height * scale
        let point = convert(event.locationInWindow, from: nil)
        let x = (point.x - (bounds.width - width) / 2) / width
        let y = ((bounds.height + height) / 2 - point.y) / height
        guard (0...1).contains(x), (0...1).contains(y) else { return }
        window?.makeFirstResponder(self)
        if right { rightClicked?(Double(x), Double(y)) }
        else { clicked?(Double(x), Double(y)) }
    }
    override func keyDown(with event: NSEvent) {
        if event.modifierFlags.contains(.command) || event.characters?.isEmpty != false
            || event.characters?.unicodeScalars.first.map({ $0.value < 32 || $0.value >= 0xf700 }) == true {
            specialKey?(event.keyCode)
        } else if let text = event.characters, !text.isEmpty {
            typed?(text)
        } else { super.keyDown(with: event) }
    }
}

final class Viewer: NSObject, NSApplicationDelegate {
    let url: URL
    let remote: String
    let serial: String
    let id: String
    let window = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 640, height: 420),
                          styleMask: [.titled, .closable, .resizable, .miniaturizable],
                          backing: .buffered, defer: false)
    let image = ImagePanel()
    let status = NSTextField(labelWithString: "Connecting…")
    let input = DispatchQueue(label: "dev.macdroid.window.input")
    let session = URLSession(configuration: .ephemeral)
    var active = true
    init(url: URL, remote: String, serial: String, id: String) {
        self.url = url; self.remote = remote; self.serial = serial; self.id = id
    }
    func applicationDidFinishLaunching(_ notification: Notification) {
        let content = NSView()
        window.contentView = content
        image.imageScaling = .scaleProportionallyUpOrDown
        for view in [image as NSView, status] {
            view.translatesAutoresizingMaskIntoConstraints = false
            content.addSubview(view)
        }
        NSLayoutConstraint.activate([
            image.topAnchor.constraint(equalTo: content.topAnchor),
            image.leadingAnchor.constraint(equalTo: content.leadingAnchor),
            image.trailingAnchor.constraint(equalTo: content.trailingAnchor),
            image.bottomAnchor.constraint(equalTo: status.topAnchor, constant: -4),
            status.leadingAnchor.constraint(equalTo: content.leadingAnchor, constant: 10),
            status.bottomAnchor.constraint(equalTo: content.bottomAnchor, constant: -6)
        ])
        image.clicked = { [weak self] x, y in
            guard let self else { return }
            self.send(["window-click", self.id, String(x), String(y)])
        }
        image.rightClicked = { [weak self] x, y in
            guard let self else { return }
            self.send(["window-click", self.id, String(x), String(y), "right"])
        }
        image.typed = { [weak self] text in self?.send(["text", text]) }
        image.specialKey = { [weak self] code in self?.send(["key", String(code)]) }
        window.title = "MacDroid · ARM64 window"
        window.center()
        window.makeKeyAndOrderFront(nil)
        window.makeFirstResponder(image)
        NSApp.activate(ignoringOtherApps: true)
        refresh()
    }
    func send(_ args: [String]) {
        input.async { [self] in
            let process = Process()
            process.executableURL = URL(fileURLWithPath: remote)
            process.arguments = ["-s", serial, "input"] + args
            process.standardOutput = FileHandle.nullDevice
            process.standardError = FileHandle.nullDevice
            do { try process.run(); process.waitUntilExit() } catch { }
        }
    }
    func refresh() {
        guard active else { return }
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData)
        request.timeoutInterval = 5
        session.dataTask(with: request) { [weak self] data, _, _ in
            DispatchQueue.main.async {
                guard let self, self.active else { return }
                if let data, let frame = NSImage(data: data) {
                    if self.image.image == nil {
                        let scale = min(1, 640 / max(frame.size.width, 1), 420 / max(frame.size.height, 1))
                        self.window.setContentSize(NSSize(width: max(240, frame.size.width * scale),
                                                          height: max(160, frame.size.height * scale) + 24))
                        self.window.center()
                    }
                    self.image.image = frame
                    self.status.stringValue = "Live guest window"
                } else { self.status.stringValue = "Waiting for guest frames…" }
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.15) { self.refresh() }
            }
        }.resume()
    }
    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool { true }
    func applicationWillTerminate(_ notification: Notification) { active = false; session.invalidateAndCancel() }
}

let args = Array(CommandLine.arguments.dropFirst())
guard args.count == 4, let url = URL(string: args[0]), url.host == "127.0.0.1",
      UInt32(args[3]) != nil else { exit(2) }
let app = NSApplication.shared
let viewer = Viewer(url: url, remote: args[1], serial: args[2], id: args[3])
app.setActivationPolicy(.regular)
app.delegate = viewer
app.run()
