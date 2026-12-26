// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
import AppKit
import Security
import SwiftUI
import UniformTypeIdentifiers

@main
struct MacDroidControlApp: App {
    var body: some Scene {
        WindowGroup("MacDroid - XcodeServer") {
            ControlView()
                .frame(minWidth: 820, minHeight: 760)
        }
        .windowResizability(.contentSize)
    }
}

@MainActor
final class ControlModel: ObservableObject {
    @Published var cliPath = ""
    @Published var adbPath = ""
    @Published var serial = ""
    @Published var serverURL = ""
    @Published var token = "" { didSet { saveToken(token) } }
    @Published var certificatePin = ""
    @Published var useNetwork = false
    @Published var busy = false
    @Published var jobID = ""
    @Published var projectPath = ""
    @Published var scheme = ""
    @Published var sdk = "iphoneos"
    @Published var configuration = "Release"
    @Published var deployment = ""
    @Published var output = "Ready. Connect a phone with ADB or enter its paired HTTPS endpoint."
    @Published var terminalSessionID = ""
    @Published var terminalInput = ""
    @Published var terminalOffset = 0
    @Published var screenOpen = false
    private var screenProcess: Process?

    private let keychainService = "dev.macdroid.xcodeserver"

    init() {
        token = loadToken()
        serverURL = UserDefaults.standard.string(forKey: "serverURL") ?? ""
        certificatePin = UserDefaults.standard.string(forKey: "certificatePin") ?? ""
        serial = UserDefaults.standard.string(forKey: "adbSerial") ?? ""
        adbPath = UserDefaults.standard.string(forKey: "adbPath") ?? ""
        let bundledCLI = Bundle.main.resourceURL?.appendingPathComponent("macdroid").path ?? ""
        cliPath = ProcessInfo.processInfo.environment["MACDROID_CLI_PATH"]
            ?? UserDefaults.standard.string(forKey: "cliPath") ?? bundledCLI
    }

    func persistSettings() {
        UserDefaults.standard.set(cliPath, forKey: "cliPath")
        UserDefaults.standard.set(adbPath, forKey: "adbPath")
        UserDefaults.standard.set(serverURL, forKey: "serverURL")
        UserDefaults.standard.set(certificatePin, forKey: "certificatePin")
        UserDefaults.standard.set(serial, forKey: "adbSerial")
    }

    func toggleGuestScreen() {
        if let process = screenProcess, process.isRunning {
            process.terminate()
            return
        }
        guard FileManager.default.isExecutableFile(atPath: cliPath) else {
            output = "Select the MacDroid CLI executable first."
            return
        }
        persistSettings()
        let process = Process()
        let log = Pipe()
        var environment = ProcessInfo.processInfo.environment
        if !adbPath.isEmpty { environment["ADB"] = adbPath }
        process.executableURL = URL(fileURLWithPath: cliPath)
        process.arguments = (serial.isEmpty ? [] : ["-s", serial]) + ["screen", "--open-app"]
        process.environment = environment
        process.standardOutput = log
        process.standardError = log
        log.fileHandleForReading.readabilityHandler = { handle in
            let data = handle.availableData
            if data.isEmpty { handle.readabilityHandler = nil }
            else {
                let message = String(decoding: data, as: UTF8.self)
                DispatchQueue.main.async { [weak self] in self?.appendLive(message) }
            }
        }
        process.terminationHandler = { [weak self] _ in
            DispatchQueue.main.async {
                self?.screenOpen = false
                self?.screenProcess = nil
            }
        }
        do {
            try process.run()
            screenProcess = process
            screenOpen = true
        } catch {
            log.fileHandleForReading.readabilityHandler = nil
            output = "Could not open the guest screen: \(error.localizedDescription)"
        }
    }

    func run(_ action: String, arguments: [String] = [], network: Bool? = nil, input: String? = nil) {
        persistSettings()
        let remote = network ?? useNetwork
        guard !cliPath.isEmpty, FileManager.default.isExecutableFile(atPath: cliPath) else {
            output = "Select the MacDroid CLI executable first."
            return
        }
        if remote && (serverURL.isEmpty || token.isEmpty || certificatePin.isEmpty) {
            output = "Enter the HTTPS URL, bearer token, and certificate pin, or start the server over ADB first."
            return
        }
        var prefix: [String] = []
        var environment = ProcessInfo.processInfo.environment
        if !adbPath.isEmpty { environment["ADB"] = adbPath }
        if remote {
            prefix += ["--server", serverURL]
            environment["MACDROID_TOKEN"] = token
            environment["MACDROID_CERT_PIN"] = certificatePin
        } else if !serial.isEmpty {
            prefix += ["-s", serial]
        }
        busy = true
        output = "Running: macdroid \((prefix + [action] + arguments).joined(separator: " "))\n"
        let executable = cliPath
        let command = prefix + [action] + arguments
        let withholdOutput = ["server-start", "network-start", "network-info"].contains(action)
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            let result: (String, Int32)
            do {
                let process = Process()
                let pipe = Pipe()
                let inputPipe = Pipe()
                process.executableURL = URL(fileURLWithPath: executable)
                process.arguments = command
                process.environment = environment
                process.standardOutput = pipe
                process.standardError = pipe
                if input != nil { process.standardInput = inputPipe }
                try process.run()
                if let input {
                    inputPipe.fileHandleForWriting.write(Data(input.utf8))
                    try inputPipe.fileHandleForWriting.close()
                }
                var captured = Data()
                while let data = try pipe.fileHandleForReading.read(upToCount: 8192), !data.isEmpty {
                    if captured.count < 262_144 {
                        captured.append(data.prefix(262_144 - captured.count))
                    }
                    if !withholdOutput {
                        let chunk = String(decoding: data, as: UTF8.self)
                        DispatchQueue.main.async { [weak self] in self?.appendLive(chunk) }
                    }
                }
                process.waitUntilExit()
                result = (String(decoding: captured, as: UTF8.self), process.terminationStatus)
            } catch {
                result = ("Could not run MacDroid CLI: \(error.localizedDescription)", 1)
            }
            DispatchQueue.main.async {
                guard let self else { return }
                self.busy = false
                self.consume(result.0, status: result.1, action: action, alreadyDisplayed: !withholdOutput)
            }
        }
    }

    private func appendLive(_ text: String) {
        guard !text.isEmpty else { return }
        let safeText = text.replacingOccurrences(of: token, with: token.isEmpty ? "" : "[token stored in Keychain]")
        output += safeText
        if output.count > 500_000 { output = String(output.suffix(500_000)) }
    }

    func chooseCLI() {
        let panel = NSOpenPanel()
        panel.title = "Choose the MacDroid CLI"
        panel.canChooseFiles = true
        panel.canChooseDirectories = false
        panel.allowsOtherFileTypes = true
        if panel.runModal() == .OK, let url = panel.url {
            cliPath = url.path
            persistSettings()
        }
    }

    func chooseADB() {
        let panel = NSOpenPanel()
        panel.title = "Choose Android Debug Bridge"
        panel.canChooseFiles = true
        panel.canChooseDirectories = false
        panel.allowsOtherFileTypes = true
        if panel.runModal() == .OK, let url = panel.url {
            adbPath = url.path
            persistSettings()
        }
    }

    func chooseProject() {
        let panel = NSOpenPanel()
        panel.title = "Choose an Xcode project or workspace"
        panel.canChooseFiles = true
        panel.canChooseDirectories = true
        panel.allowsOtherFileTypes = true
        panel.allowedContentTypes = [UTType(filenameExtension: "xcodeproj")!,
                                     UTType(filenameExtension: "xcworkspace")!]
        if panel.runModal() == .OK, let url = panel.url {
            projectPath = url.path
        }
    }

    private func consume(_ text: String, status: Int32, action: String, alreadyDisplayed: Bool = false) {
        if action == "server-start" || action == "network-start" || action == "network-info" {
            for line in text.components(separatedBy: .newlines) {
                if line.hasPrefix("https://") { serverURL = line.trimmingCharacters(in: .whitespaces) }
                if line.hasPrefix("Bearer token:") { token = line.replacingOccurrences(of: "Bearer token:", with: "").trimmingCharacters(in: .whitespaces) }
                if line.hasPrefix("SHA-256 certificate pin:") {
                    certificatePin = line.replacingOccurrences(of: "SHA-256 certificate pin:", with: "").trimmingCharacters(in: .whitespaces)
                }
            }
            if !token.isEmpty && !serverURL.isEmpty { useNetwork = true }
        }
        if action == "upload" {
            let candidate = text.components(separatedBy: .newlines).map { $0.trimmingCharacters(in: .whitespaces) }
                .first { $0.range(of: "^[a-f0-9]{32}$", options: .regularExpression) != nil }
            if let candidate { jobID = candidate }
        }
        let session = text.components(separatedBy: .newlines)
            .first(where: { $0.range(of: "^terminalSession=[a-f0-9]{32}$", options: .regularExpression) != nil })?
            .replacingOccurrences(of: "terminalSession=", with: "")
        if let session { terminalSessionID = session; terminalOffset = 0 }
        if action == "terminal-read", let match = text.range(of: "offset=([0-9]+)", options: .regularExpression) {
            let value = String(text[match]).dropFirst("offset=".count)
            terminalOffset = Int(value) ?? terminalOffset
        }
        let safeText = text
            .replacingOccurrences(of: token, with: token.isEmpty ? "" : "[token stored in Keychain]")
        if !alreadyDisplayed { output += safeText }
        output += status == 0 ? "\nFinished successfully.\n" : "\nExited with status \(status).\n"
    }

    private func saveToken(_ value: String) {
        let query: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                    kSecAttrService as String: keychainService,
                                    kSecAttrAccount as String: "pairing-token"]
        SecItemDelete(query as CFDictionary)
        guard !value.isEmpty else { return }
        var item = query
        item[kSecValueData as String] = Data(value.utf8)
        item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(item as CFDictionary, nil)
    }

    private func loadToken() -> String {
        let query: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                    kSecAttrService as String: keychainService,
                                    kSecAttrAccount as String: "pairing-token",
                                    kSecReturnData as String: true,
                                    kSecMatchLimit as String: kSecMatchLimitOne]
        var result: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
              let data = result as? Data else { return "" }
        return String(decoding: data, as: UTF8.self)
    }
}

struct ControlView: View {
    @StateObject private var model = ControlModel()
    @State private var confirmCleanAll = false

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Image(systemName: "hammer.fill").font(.system(size: 28)).foregroundStyle(.mint)
                VStack(alignment: .leading, spacing: 3) {
                    Text("MacDroid - XcodeServer").font(.title2.bold())
                    Text("Mac control panel for Android-hosted Xcode builds").foregroundStyle(.secondary)
                }
                Spacer()
                Button("Refresh") { model.run("server-status") }.disabled(model.busy)
            }.padding(18)
            Divider()
            Form {
                Section("Connection") {
                    HStack {
                        TextField("MacDroid CLI path", text: $model.cliPath)
                        Button("Choose…", action: model.chooseCLI)
                    }
                    HStack {
                        TextField("ADB executable (optional; uses PATH if blank)", text: $model.adbPath)
                        Button("Choose…", action: model.chooseADB)
                    }
                    Picker("Transport", selection: $model.useNetwork) {
                        Text("ADB over USB / Wi-Fi").tag(false)
                        Text("HTTPS over LAN / VPN").tag(true)
                    }.pickerStyle(.segmented)
                    if model.useNetwork {
                        TextField("https://phone-ip:8765", text: $model.serverURL)
                        SecureField("Pairing bearer token", text: $model.token)
                        SecureField("SHA-256 certificate pin", text: $model.certificatePin)
                        HStack {
                            Button("Server status") { model.run("server-status") }
                            Button("Start XcodeServer via ADB") { model.run("server-start", network: false) }
                            Button("Stop XcodeServer via ADB") { model.run("server-stop", network: false) }
                        }
                        HStack {
                            Button("Network status") { model.run("network-status", network: false) }
                            Button("Network details") { model.run("network-info", network: false) }
                            Button("Start network via ADB") { model.run("network-start", network: false) }
                            Button("Stop network via ADB") { model.run("network-stop", network: false) }
                        }
                    } else {
                        TextField("ADB serial (optional)", text: $model.serial)
                        HStack {
                            Button("List devices") { model.run("devices") }
                            Button("Start XcodeServer") { model.run("server-start") }
                            Button("Server status") { model.run("server-status") }
                            Button("Stop XcodeServer") { model.run("server-stop") }
                        }
                        HStack {
                            Button("Network status") { model.run("network-status") }
                            Button("Network details") { model.run("network-info") }
                            Button("Start network") { model.run("network-start") }
                            Button("Stop network") { model.run("network-stop") }
                            Button("Server profile") { model.run("server-profile") }
                        }
                    }
                    if model.useNetwork {
                        TextField("ADB serial for recovery", text: $model.serial)
                        Button("Server profile") { model.run("server-profile") }
                    }
                    HStack {
                        Button("Start Mac VM") { model.run("guest-start") }
                        Button("Restart VM") { model.run("guest-restart") }
                        Button("Stop VM") { model.run("guest-stop") }
                        Button("Guest status") { model.run("guest-status") }
                    }
                }

                Section("Build job") {
                    HStack {
                        TextField("Job ID", text: $model.jobID)
                        Button("List jobs") { model.run("jobs") }
                        Button("Cancel all") { model.run("cancel-all") }
                        Button("Clean all job data", role: .destructive) { confirmCleanAll = true }
                    }
                    HStack {
                        TextField("Project or workspace", text: $model.projectPath)
                        Button("Choose…", action: model.chooseProject)
                        Button("Upload") {
                            guard !model.projectPath.isEmpty else { return }
                            model.run("upload", arguments: [model.projectPath])
                        }
                    }
                    HStack {
                        TextField("Scheme", text: $model.scheme)
                        Picker("SDK", selection: $model.sdk) {
                            Text("iOS device").tag("iphoneos")
                            Text("macOS").tag("macosx")
                        }.frame(width: 170)
                    }
                    HStack {
                        TextField("Configuration", text: $model.configuration)
                        TextField("Deployment target", text: $model.deployment)
                    }
                    HStack {
                        Button("Schemes") { withJob { model.run("schemes", arguments: [$0]) } }
                        Button("Resolve") { withScheme { job, _ in model.run("resolve", arguments: [job, "--scheme", model.scheme]) } }
                        Button("Build") { withScheme { job, scheme in model.run("build", arguments: buildArgs(job, scheme: scheme)) } }
                        Button("Archive") { withScheme { job, scheme in model.run("archive", arguments: buildArgs(job, scheme: scheme)) } }
                        Button("Export IPA") { withJob { model.run("export", arguments: [$0]) } }
                        Button("Download") { withJob { model.run("download", arguments: [$0]) } }
                    }
                    HStack {
                        Button("Show log") { withJob { model.run("log", arguments: [$0]) } }
                        Button("Cancel job") { withJob { model.run("cancel", arguments: [$0]) } }
                        Button("Clean job data") { withJob { model.run("clean", arguments: [$0]) } }
                    }
                }

                Section("Guest screen and local MCP") {
                    HStack {
                        Button(model.screenOpen ? "Close guest window" : "Open guest window") {
                            model.toggleGuestScreen()
                        }
                        Button("Start MCP") { model.run("mcp-start", network: false) }
                        Button("MCP status") { model.run("mcp-status", network: false) }
                        Button("Stop MCP") { model.run("mcp-stop", network: false) }
                        Button("Test ARM64") { model.run("arm64-test", network: false) }
                    }
                    Text("The guest window mirrors the connected phone and accepts mouse and keyboard input over ADB.")
                        .foregroundStyle(.secondary)
                }
                Section("Xcode setup and guest terminal") {
                    HStack {
                        Button("Install latest Xcode") { model.run("xcode-install") }
                        Button("Start terminal") { model.run("terminal-start") }
                        Button("Read output") {
                            guard !model.terminalSessionID.isEmpty else { return }
                            model.run("terminal-read", arguments: [model.terminalSessionID, "--offset", String(model.terminalOffset)])
                        }
                        Button("Stop session", role: .destructive) {
                            guard !model.terminalSessionID.isEmpty else { return }
                            model.run("terminal-stop", arguments: [model.terminalSessionID])
                        }
                    }
                    TextField("Terminal session ID", text: $model.terminalSessionID)
                    HStack {
                        SecureField("Command or Apple sign-in response", text: $model.terminalInput)
                        Button("Send") {
                            guard !model.terminalSessionID.isEmpty else { return }
                            let line = model.terminalInput + "\n"
                            model.terminalInput = ""
                            model.run("terminal-write", arguments: [model.terminalSessionID], input: line)
                        }
                    }
                    Text("Xcode installation uses Apple's official XIP through checksum-verified xcodes. Sign-in and verification codes are sent to the guest terminal without saving them in MacDroid preferences.")
                        .font(.caption).foregroundStyle(.secondary)
                }

                Section("Minimal server profile") {
                    HStack {
                        Button("Trim plan") { model.run("trim-plan") }
                        Button("Remove simulator data") { model.run("trim-simulators") }
                        Button("Xcode / SDK probe") { model.run("probe") }
                        Button("List SDKs") { model.run("sdks") }
                    }
                    Text("Simulator data removal requires Xcode 27 and permanently removes installed simulator runtimes and volumes. Xcode and macOS system files are retained.")
                        .font(.caption).foregroundStyle(.secondary)
                }

                Section("Command output") {
                    TextEditor(text: $model.output)
                        .font(.system(.caption, design: .monospaced))
                        .frame(minHeight: 180)
                        .textSelection(.enabled)
                    if model.busy { ProgressView("Working…") }
                }
            }
            .formStyle(.grouped)
            .padding(.horizontal, 12)
            .alert("Clean all job data?", isPresented: $confirmCleanAll) {
                Button("Cancel", role: .cancel) { }
                Button("Clean all data", role: .destructive) { model.run("clean-all") }
            } message: {
                Text("This removes every stored project, Derived Data folder, archive, and build result. It will stop if any build job is active.")
            }
        }
    }

    private func withJob(_ action: (String) -> Void) {
        let value = model.jobID.trimmingCharacters(in: .whitespacesAndNewlines)
        if !value.isEmpty { action(value) }
    }

    private func withScheme(_ action: (String, String) -> Void) {
        let job = model.jobID.trimmingCharacters(in: .whitespacesAndNewlines)
        let scheme = model.scheme.trimmingCharacters(in: .whitespacesAndNewlines)
        if !job.isEmpty && !scheme.isEmpty { action(job, scheme) }
    }

    private func buildArgs(_ job: String, scheme: String) -> [String] {
        var args = [job, "--scheme", scheme, "--sdk", model.sdk, "--configuration", model.configuration]
        if !model.deployment.isEmpty { args += ["--deployment", model.deployment] }
        return args
    }
}
