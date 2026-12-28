import AppKit
import Darwin

@main
@MainActor
final class AppDelegate: NSObject, NSApplicationDelegate {
    private var windowController: MirrorWindowController!
    private var onboarding: OnboardingWindowController?
    private var guestWindow: MacDroidGuestWindow?

    static func main() {
        _ = signal(SIGPIPE, SIG_IGN)
        let app = NSApplication.shared
        let delegate = AppDelegate()
        app.delegate = delegate
        app.setActivationPolicy(.regular)
        app.run()
        _ = delegate
    }

    func applicationDidFinishLaunching(_ notification: Notification) {
        let args = CommandLine.arguments
        if args.count == 5, args[1] == "--macdroid-guest" {
            guestWindow = MacDroidGuestWindow(cli: args[2], adb: args[3], serial: args[4])
            guestWindow?.showWindow(nil)
            NSApp.activate(ignoringOtherApps: true)
            return
        }
        Log.info("Mirrorcord \(Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") ?? "?") starting on macOS \(ProcessInfo.processInfo.operatingSystemVersionString)")
        AirDropRadio.shared.recoverAtLaunch()
        let firstRun = OnboardingWindowController.isNeeded
        windowController = MirrorWindowController()
        NSApp.mainMenu = buildMenu()
        if firstRun {
            showWelcome()
        } else {
            windowController.showWindow(nil)
            windowController.askHowToConnect()   // every launch: cable or Wi-Fi?
        }
        NSApp.activate(ignoringOtherApps: true)
        UpdateChecker.checkInBackground()
    }

    @objc func checkForUpdates() { UpdateChecker.checkNow() }

    /// The pinned "does it work on your device?" thread.
    @objc func sendFeedback() {
        NSWorkspace.shared.open(URL(string: "https://github.com/az-13/mirrorcord/discussions/1")!)
    }

    /// The project page, where the Star button is.
    @objc func starOnGitHub() { NSWorkspace.shared.open(MirrorWindowController.repoPage) }

    /// The bug report form, which asks for the Mac, macOS, iPhone and iOS versions.
    @objc func reportProblem() {
        NSWorkspace.shared.open(URL(string: "https://github.com/az-13/mirrorcord/issues/new?template=bug_report.yml")!)
    }

    /// The welcome screen. On first launch it comes alone (it asks cable or Wi-Fi); the iPhone window appears when it
    /// closes.
    @objc func showWelcome() {
        if let onboarding { onboarding.window?.makeKeyAndOrderFront(nil); return }
        let main = windowController!
        let controller = OnboardingWindowController()
        controller.phoneStatus = { main.connectionSummary }
        controller.onConnectPage = { connection in main.use(connection) }
        controller.onFinish = { [weak self] engine, connection in
            main.use(connection)
            main.showWindow(nil)
            main.setEngine(engine)
            DispatchQueue.main.async { self?.onboarding = nil }
        }
        onboarding = controller
        controller.window?.centerOnBuiltInScreen()
        controller.showWindow(nil)
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool { true }

    func applicationWillTerminate(_ notification: Notification) {
        windowController?.prepareToQuit()
    }

    @objc func showLog() {
        let url = FileManager.default.homeDirectoryForCurrentUser.appendingPathComponent("Library/Logs/Mirrorcord.log")
        NSWorkspace.shared.activateFileViewerSelecting([url])
    }

    private func buildMenu() -> NSMenu {
        let main = NSMenu()
        func submenu(_ title: String, _ items: [NSMenuItem]) {
            let holder = NSMenuItem(title: title, action: nil, keyEquivalent: "")
            let menu = NSMenu(title: title)
            items.forEach(menu.addItem)
            holder.submenu = menu
            main.addItem(holder)
        }
        func item(_ title: String, _ action: Selector?, _ key: String = "", _ mods: NSEvent.ModifierFlags = [.command],
                  target: AnyObject? = nil) -> NSMenuItem {
            let i = NSMenuItem(title: title, action: action, keyEquivalent: key)
            i.keyEquivalentModifierMask = mods
            i.target = target
            return i
        }
        func hidden(_ i: NSMenuItem) -> NSMenuItem {
            i.isHidden = true
            i.allowsKeyEquivalentWhenHidden = true
            return i
        }
        let up = String(Character(UnicodeScalar(NSUpArrowFunctionKey)!))
        let down = String(Character(UnicodeScalar(NSDownArrowFunctionKey)!))

        submenu("Mirrorcord", [
            item("About Mirrorcord", #selector(NSApplication.orderFrontStandardAboutPanel(_:))),
            item("Check for Updates…", #selector(checkForUpdates), target: self),
            .separator(),
            item("Hide Mirrorcord", #selector(NSApplication.hide(_:)), "h"),
            item("Hide Others", #selector(NSApplication.hideOtherApplications(_:)), "h", [.command, .option]),
            item("Show All", #selector(NSApplication.unhideAllApplications(_:))),
            .separator(),
            item("Quit Mirrorcord", #selector(NSApplication.terminate(_:)), "q"),
        ])
        submenu("File", [
            item("Save Screenshot to Desktop", #selector(MirrorWindowController.saveScreenshot), "s"),
            .separator(),
            item("Close Window", #selector(NSWindow.performClose(_:)), "w"),
        ])
        submenu("Edit", [
            item("Paste to iPhone", #selector(MirrorView.paste(_:)), "v"),
            .separator(),
            item("Emoji & Symbols", #selector(NSApplication.orderFrontCharacterPalette(_:)), " ", [.command, .control]),
        ])
        // iPhone Mirroring's View menu and shortcuts.
        submenu("View", [
            item("Home Screen", #selector(MirrorWindowController.pressHome), "1"),
            item("App Switcher", #selector(MirrorWindowController.openAppSwitcher), "2"),
            item("Spotlight", #selector(MirrorWindowController.openSpotlight), "3"),
            item("Control Center", #selector(MirrorWindowController.openControlCenter), "4"),
            .separator(),
            item("Zoom In", #selector(MirrorWindowController.zoomIn), "+"),
            hidden(item("Zoom In", #selector(MirrorWindowController.zoomIn), "=")),
            item("Zoom Out", #selector(MirrorWindowController.zoomOut), "-"),
            item("Actual Size", #selector(MirrorWindowController.actualSize), "0"),
            // iPhone Mirroring keeps iPhone Size on the toolbar, not in this menu — but ⌘9 still works.
            hidden(item("iPhone Size", #selector(MirrorWindowController.iPhoneSize), "9")),
            .separator(),
            item("Always Show Toolbar", #selector(MirrorWindowController.toggleAlwaysShowToolbar)),
        ])
        submenu("Device", [
            // Mirrorcord's first shortcuts still work.
            hidden(item("Home", #selector(MirrorWindowController.pressHome), "h", [.command, .shift])),
            hidden(item("App Switcher", #selector(MirrorWindowController.openAppSwitcher), "h", [.command, .shift, .control])),
            item("Volume Up", #selector(MirrorWindowController.volumeUp), up),
            item("Volume Down", #selector(MirrorWindowController.volumeDown), down),
            item("Lock", #selector(MirrorWindowController.lockPhone), "l"),
            .separator(),
            item("Control iPhone", #selector(MirrorWindowController.toggleControl), "k"),
            engineMenu(),
            item("Mute iPhone Sound on Mac", #selector(MirrorWindowController.toggleSound)),
            item("Reconnect", #selector(MirrorWindowController.reconnect), "r"),
            .separator(),
            item("Connect With Cable", #selector(MirrorWindowController.connectWithCable)),
            item("Connect Over Wi-Fi", #selector(MirrorWindowController.connectOverWiFi)),
            item("Pause AirDrop Radio on Wi-Fi", #selector(MirrorWindowController.toggleAirDropPause)),
            .separator(),
            item("Show Latency…", #selector(MirrorWindowController.showLatency)),
        ])
        submenu("Window", [
            item("Keep on Top", #selector(MirrorWindowController.toggleKeepOnTop), "t", [.command, .option]),
            item("Show Real Time and Battery", #selector(MirrorWindowController.toggleRealStatusBar)),
            padClockMenu(),
            item("Show Clicks", #selector(MirrorWindowController.toggleShowClicks)),
            item("Minimize", #selector(NSWindow.performMiniaturize(_:)), "m"),
        ])
        submenu("Help", [
            item("Welcome to Mirrorcord…", #selector(showWelcome), target: self),
            .separator(),
            item("Send Feedback…", #selector(sendFeedback), target: self),
            item("Report a Problem…", #selector(reportProblem), target: self),
            item("Star Mirrorcord on GitHub…", #selector(starOnGitHub), target: self),
            .separator(),
            item("Show Log File", #selector(showLog), target: self),
        ])
        return main
    }

    /// How the iPad's clock is written, for when Mirrorcord can't tell from the picture (see PadClock).
    private func padClockMenu() -> NSMenuItem {
        let holder = NSMenuItem(title: "iPad Status Bar", action: nil, keyEquivalent: "")
        let menu = NSMenu(title: "iPad Status Bar")
        for (title, clock) in [("Match the iPad", PadClock.automatic), ("24-Hour Time", .twentyFour), ("12-Hour Time", .twelve),
                               ("12-Hour Time With AM/PM", .twelveWithMarker)] {
            let item = NSMenuItem(title: title, action: #selector(MirrorWindowController.choosePadClock(_:)), keyEquivalent: "")
            item.representedObject = clock.rawValue
            menu.addItem(item)
        }
        menu.addItem(.separator())
        menu.addItem(NSMenuItem(title: "Show Date", action: #selector(MirrorWindowController.togglePadDate), keyEquivalent: ""))
        holder.submenu = menu
        return holder
    }

    private func engineMenu() -> NSMenuItem {
        let holder = NSMenuItem(title: "Control Engine", action: nil, keyEquivalent: "")
        let menu = NSMenu(title: "Control Engine")
        for (title, action) in [("Native (built in, faster)", #selector(MirrorWindowController.useNativeEngine)),
                                ("Python (pymobiledevice3)", #selector(MirrorWindowController.usePythonEngine))] {
            let item = NSMenuItem(title: title, action: action, keyEquivalent: "")
            item.target = windowController
            menu.addItem(item)
        }
        holder.submenu = menu
        return holder
    }
}

// Copyright (c) 2026 Tarek Wasfy
// MacDroid transport for the Android-hosted iOS guest.
private final class MacDroidGuestImage: NSImageView {
    override var intrinsicContentSize: NSSize {
        NSSize(width: NSView.noIntrinsicMetric, height: NSView.noIntrinsicMetric)
    }
    var touch: ((Int, CGFloat, CGFloat) -> Void)?
    var key: ((NSEvent) -> Void)?
    override var acceptsFirstResponder: Bool { true }
    override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }

    private func position(_ event: NSEvent) -> (CGFloat, CGFloat)? {
        guard let size = image?.size, size.width > 0, size.height > 0 else { return nil }
        let scale = min(bounds.width / size.width, bounds.height / size.height)
        let width = size.width * scale, height = size.height * scale
        let point = convert(event.locationInWindow, from: nil)
        let x = (point.x - (bounds.width - width) / 2) / width
        let y = ((bounds.height + height) / 2 - point.y) / height
        return (min(1, max(0, x)), min(1, max(0, y)))
    }

    private var touching = false
    override func mouseDown(with event: NSEvent) {
        guard let (x, y) = position(event) else { return }
        window?.makeFirstResponder(self)
        touching = true
        touch?(0, x, y)
    }
    override func mouseDragged(with event: NSEvent) {
        guard touching, let (x, y) = position(event) else { return }
        touch?(1, x, y)
    }
    override func mouseUp(with event: NSEvent) {
        guard touching else { return }
        touching = false
        if let (x, y) = position(event) { touch?(2, x, y) }
    }
    override func keyDown(with event: NSEvent) { key?(event) }
}

@MainActor
private final class MacDroidGuestWindow: NSWindowController, NSWindowDelegate {
    private let image = MacDroidGuestImage()
    private let status = NSTextField(labelWithString: "Connecting to the MacDroid iOS VM…")
    private let cli: String
    private let adb: String
    private let serial: String
    private var capture: Process?
    private let inputQueue = DispatchQueue(label: "dev.macdroid.mirrorcord.input")
    private var inputProcess: Process?
    private var inputHandle: FileHandle?
    private var supportsInputStream: Bool?
    private var legacyTouch: (Double, Double)?
    private var closed = false

    init(cli: String, adb: String, serial: String) {
        self.cli = cli
        self.adb = adb
        self.serial = serial
        let window = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 260, height: 560),
                              styleMask: [.titled, .closable, .miniaturizable, .resizable],
                              backing: .buffered, defer: false)
        super.init(window: window)
        window.delegate = self
        window.title = "Mirrorcord · MacDroid iOS"
        image.imageScaling = .scaleProportionallyDown
        image.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        image.setContentCompressionResistancePriority(.defaultLow, for: .vertical)
        status.lineBreakMode = .byTruncatingTail
        let content = NSView()
        for view in [image as NSView, status] {
            view.translatesAutoresizingMaskIntoConstraints = false
            content.addSubview(view)
        }
        NSLayoutConstraint.activate([
            image.topAnchor.constraint(equalTo: content.topAnchor),
            image.leadingAnchor.constraint(equalTo: content.leadingAnchor),
            image.trailingAnchor.constraint(equalTo: content.trailingAnchor),
            image.bottomAnchor.constraint(equalTo: status.topAnchor, constant: -6),
            status.leadingAnchor.constraint(equalTo: content.leadingAnchor, constant: 8),
            status.trailingAnchor.constraint(equalTo: content.trailingAnchor, constant: -8),
            status.bottomAnchor.constraint(equalTo: content.bottomAnchor, constant: -8)
        ])
        window.contentView = content
        window.contentMinSize = NSSize(width: 160, height: 200)
        window.contentMaxSize = NSSize(width: 1600, height: 1600)
        if let screen = NSScreen.main {
            let visible = screen.visibleFrame
            let height = min(560, max(200, visible.height - 80))
            let width = min(260, max(160, visible.width - 40))
            window.setContentSize(NSSize(width: width, height: height))
        }
        window.center()
        window.makeFirstResponder(image)
        image.touch = { [weak self] phase, x, y in
            self?.sendEvent(["type": "touch", "phase": phase, "x": Double(x), "y": Double(y)])
        }
        image.key = { [weak self] event in
            guard let usage = VirtualKeyboard.usage(forKeyCode: event.keyCode) else { return }
            var eventData: [String: Any] = ["type": "key", "usage": Int(usage), "page": 7]
            let modifiers: [(NSEvent.ModifierFlags, String)] =
                [(.shift, "shift"), (.control, "control"), (.option, "alt"), (.command, "command")]
            for (flag, name) in modifiers { eventData[name] = event.modifierFlags.contains(flag) }
            self?.sendEvent(eventData)
        }
        refresh()
    }

    required init?(coder: NSCoder) { nil }

    private func process(_ args: [String]) -> Process {
        let child = Process()
        child.executableURL = URL(fileURLWithPath: "/usr/bin/python3")
        child.arguments = [cli, "-s", serial] + args
        child.environment = ProcessInfo.processInfo.environment.merging(["ADB": adb]) { _, new in new }
        child.standardError = FileHandle.nullDevice
        return child
    }

    private func sendEvent(_ event: [String: Any]) {
        guard !closed, let encoded = try? JSONSerialization.data(withJSONObject: event) else { return }
        var line = encoded
        line.append(0x0a)
        inputQueue.async { [weak self] in
            guard let self else { return }
            do {
                if self.supportsInputStream == nil {
                    let probe = Process()
                    let output = Pipe()
                    probe.executableURL = URL(fileURLWithPath: self.adb)
                    probe.arguments = ["-s", self.serial, "shell", "cmd", "package", "list",
                                       "packages", "--show-versioncode", "dev.macdroid.s21"]
                    probe.standardOutput = output
                    probe.standardError = FileHandle.nullDevice
                    try probe.run()
                    let result = String(decoding: output.fileHandleForReading.readDataToEndOfFile(), as: UTF8.self)
                    probe.waitUntilExit()
                    let version = result.components(separatedBy: "versionCode:").last
                        .flatMap { Int($0.trimmingCharacters(in: .whitespacesAndNewlines)) } ?? 0
                    self.supportsInputStream = version >= 45
                }
                if self.supportsInputStream != true {
                    var args: [String] = []
                    if event["type"] as? String == "touch",
                       let phase = event["phase"] as? Int,
                       let x = event["x"] as? Double, let y = event["y"] as? Double {
                        if phase == 0 { self.legacyTouch = (x, y) }
                        if phase == 2, self.legacyTouch != nil {
                            args = ["ios-tap", "--x", String(x), "--y", String(y)]
                            self.legacyTouch = nil
                        }
                    } else if event["type"] as? String == "key", let usage = event["usage"] as? Int {
                        args = ["ios-key", "--usage", String(usage)]
                        for name in ["shift", "control", "alt", "command"] where event[name] as? Bool == true {
                            args.append("--" + name)
                        }
                    }
                    if !args.isEmpty {
                        let child = self.process(args)
                        child.standardOutput = FileHandle.nullDevice
                        try child.run()
                        child.waitUntilExit()
                    }
                    return
                }
                if self.inputProcess?.isRunning != true {
                    let child = Process()
                    let pipe = Pipe()
                    child.executableURL = URL(fileURLWithPath: self.adb)
                    child.arguments = ["-s", self.serial, "shell", "-T", "content", "write",
                        "--uri", "content://dev.macdroid.s21.build/ios-input/stream", "--user", "0"]
                    child.standardInput = pipe
                    child.standardOutput = FileHandle.nullDevice
                    child.standardError = FileHandle.nullDevice
                    try child.run()
                    self.inputProcess = child
                    self.inputHandle = pipe.fileHandleForWriting
                }
                try self.inputHandle?.write(contentsOf: line)
            } catch {
                self.inputHandle = nil
                self.inputProcess?.terminate()
                self.inputProcess = nil
                DispatchQueue.main.async { [weak self] in self?.status.stringValue = "Input disconnected; retrying" }
            }
        }
    }

    func windowWillClose(_ notification: Notification) {
        closed = true
        if let capture, capture.isRunning { capture.terminate() }
        capture = nil
        inputQueue.async { [weak self] in
            try? self?.inputHandle?.close()
            if let child = self?.inputProcess, child.isRunning { child.terminate() }
            self?.inputHandle = nil
            self?.inputProcess = nil
        }
    }

    private func refresh() {
        guard !closed else { return }
        let child = process(["ios-stream"])
        let output = Pipe()
        child.standardOutput = output
        do { try child.run() }
        catch { status.stringValue = error.localizedDescription; return }
        capture = child
        status.stringValue = "Connecting to the iOS VM…"
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            var buffer = Data()
            let boundary = Data("--macdroidframe".utf8)
            let separator = Data("\r\n\r\n".utf8)
            while true {
                let chunk = output.fileHandleForReading.availableData
                if chunk.isEmpty { break }
                buffer.append(chunk)
                // ADB includes the HTTP response header. The network path starts at the boundary.
                while let marker = buffer.range(of: boundary) {
                    if marker.lowerBound != buffer.startIndex {
                        buffer.removeSubrange(buffer.startIndex..<marker.lowerBound)
                    }
                    guard let headerEnd = buffer.range(of: separator) else { break }
                    let header = String(decoding: buffer[..<headerEnd.lowerBound], as: UTF8.self)
                    guard let lengthLine = header.components(separatedBy: "\r\n").first(where: {
                        $0.lowercased().hasPrefix("content-length:")
                    }), let length = Int(lengthLine.split(separator: ":").last?.trimmingCharacters(in: .whitespaces) ?? ""),
                          length > 0, length <= 32 * 1024 * 1024 else {
                        buffer.removeFirst(boundary.count)
                        continue
                    }
                    let payloadStart = headerEnd.upperBound
                    guard buffer.distance(from: payloadStart, to: buffer.endIndex) >= length else { break }
                    let payloadEnd = buffer.index(payloadStart, offsetBy: length)
                    let frame = Data(buffer[payloadStart..<payloadEnd])
                    buffer.removeSubrange(buffer.startIndex..<payloadEnd)
                    DispatchQueue.main.async { [weak self] in
                        guard let self, !self.closed, let decoded = NSImage(data: frame) else { return }
                        self.image.image = decoded
                        self.status.stringValue = "Live iOS VM · ADB"
                    }
                }
                // Bound memory if a disconnected or malformed stream never sends a boundary.
                if buffer.count > 32 * 1024 * 1024 { buffer.removeAll(keepingCapacity: false) }
            }
            child.waitUntilExit()
            DispatchQueue.main.async { [weak self] in
                guard let self, !self.closed else { return }
                self.capture = nil
                self.status.stringValue = "Reconnecting to the iOS VM…"
                self.snapshotFallback()
            }
        }
    }

    // Older Android builds do not expose the streaming action yet.
    private func snapshotFallback() {
        guard !closed else { return }
        let child = process(["ios-screenshot"])
        let output = Pipe()
        child.standardOutput = output
        do { try child.run() }
        catch { status.stringValue = error.localizedDescription; return }
        capture = child
        DispatchQueue.main.asyncAfter(deadline: .now() + 20) {
            if child.isRunning { child.terminate() }
        }
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            let data = output.fileHandleForReading.readDataToEndOfFile()
            child.waitUntilExit()
            DispatchQueue.main.async {
                guard let self, !self.closed else { return }
                self.capture = nil
                if child.terminationStatus == 0, let frame = NSImage(data: data) {
                    self.image.image = frame
                    self.status.stringValue = "iOS VM · compatibility capture"
                }
                DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in self?.refresh() }
            }
        }
    }
}

extension MirrorWindowController: NSMenuItemValidation {
    func validateMenuItem(_ menuItem: NSMenuItem) -> Bool { validate(menuItem) }
}
