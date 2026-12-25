// Copyright (c) 2026 Tarek Wasfy
import Foundation

// Use the guest's working curl TLS stack. Request secrets travel through stdin
// and private temporary files, never command arguments or diagnostic output.
enum MacDroidTransport {
    static func data(for request: URLRequest, session: URLSession) async throws -> (Data, URLResponse) {
        guard let url = request.url, url.scheme == "https",
              let host = url.host, host.hasSuffix(".apple.com") else {
            return try await session.data(for: request)
        }
        let fm = FileManager.default
        let dir = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try fm.createDirectory(at: dir, withIntermediateDirectories: false,
                               attributes: [.posixPermissions: 0o700])
        defer { try? fm.removeItem(at: dir) }
        let bodyFile = dir.appendingPathComponent("request")
        let responseFile = dir.appendingPathComponent("response")
        let headerFile = dir.appendingPathComponent("headers")
        func quote(_ value: String) -> String {
            "\"" + value.replacingOccurrences(of: "\\", with: "\\\\")
                .replacingOccurrences(of: "\"", with: "\\\"")
                .replacingOccurrences(of: "\r", with: "\\r")
                .replacingOccurrences(of: "\n", with: "\\n") + "\""
        }
        var config = "url = " + quote(url.absoluteString) + "\n"
        config += "request = " + quote(request.httpMethod ?? "GET") + "\n"
        for (key, value) in request.allHTTPHeaderFields ?? [:] {
            config += "header = " + quote(key + ": " + value) + "\n"
        }
        if request.httpShouldHandleCookies,
           let cookies = session.configuration.httpCookieStorage?.cookies(for: url), !cookies.isEmpty {
            let fields = HTTPCookie.requestHeaderFields(with: cookies)
            for (key, value) in fields { config += "header = " + quote(key + ": " + value) + "\n" }
        }
        if let body = request.httpBody {
            try body.write(to: bodyFile, options: .atomic)
            try fm.setAttributes([.posixPermissions: 0o600], ofItemAtPath: bodyFile.path)
            config += "data-binary = " + quote("@" + bodyFile.path) + "\n"
        }
        let process = Process()
        process.executableURL = URL(fileURLWithPath: "/usr/bin/curl")
        process.arguments = ["--config", "-", "--silent", "--max-time", "120",
                             "--output", responseFile.path, "--dump-header", headerFile.path,
                             "--write-out", "%{http_code}", "--noproxy", "*"]
        // Some Android-hosted guests cannot use the macOS resolver. Resolve
        // through the Android-maintained hosts entries while retaining TLS SNI.
        if let hosts = try? String(contentsOfFile: "/etc/hosts", encoding: .utf8) {
            for line in hosts.components(separatedBy: .newlines) {
                let fields = line.split(whereSeparator: { $0 == " " || $0 == "\t" })
                if fields.count >= 2, fields[1] == Substring(host),
                   fields[0].allSatisfy({ $0.isNumber || $0 == "." }) {
                    process.arguments?.append(contentsOf: ["--resolve", "\(host):443:\(fields[0])"])
                    break
                }
            }
        }
        let directArguments = process.arguments ?? []
        let proxy = ProcessInfo.processInfo.environment["MACDROID_HTTPS_PROXY"]
        func run(_ arguments: [String]) throws -> Int {
            let child = Process()
            child.executableURL = URL(fileURLWithPath: "/usr/bin/curl")
            child.arguments = arguments
            let stdin = Pipe(), stdout = Pipe()
            child.standardInput = stdin
            child.standardOutput = stdout
            child.standardError = FileHandle.nullDevice
            try child.run()
            stdin.fileHandleForWriting.write(Data(config.utf8))
            try stdin.fileHandleForWriting.close()
            let data = stdout.fileHandleForReading.readDataToEndOfFile()
            child.waitUntilExit()
            guard child.terminationStatus == 0 else { return 0 }
            return Int(String(decoding: data, as: UTF8.self)) ?? 0
        }
        var status = 0
        if let proxy, !proxy.isEmpty {
            status = try run(["--config", "-", "--silent", "--max-time", "120",
                              "--output", responseFile.path, "--dump-header", headerFile.path,
                              "--write-out", "%{http_code}", "--proxy", proxy, "--noproxy", "",
                              "--suppress-connect-headers"])
        }
        if status == 0 { status = try run(directArguments) }
        guard status > 0 else {
            throw NSError(domain: "MacDroid.AppleTransport", code: NSURLErrorCannotFindHost,
                          userInfo: [NSLocalizedDescriptionKey: "Apple HTTPS connection failed for \(host), including available proxy fallback."])
        }
        let raw = try String(contentsOf: headerFile, encoding: .isoLatin1)
        var headers = [String:String]()
        var cookieHeaders = [HTTPCookie]()
        for line in raw.components(separatedBy: "\n") {
            if line.hasPrefix("HTTP/") { headers.removeAll(); continue }
            guard let colon = line.firstIndex(of: ":") else { continue }
            let key = String(line[..<colon])
            let value = String(line[line.index(after: colon)...]).trimmingCharacters(in: .whitespacesAndNewlines)
            headers[key] = value
            if key.lowercased() == "set-cookie" {
                cookieHeaders += HTTPCookie.cookies(withResponseHeaderFields: ["Set-Cookie": value], for: url)
            }
        }
        if request.httpShouldHandleCookies {
            for cookie in cookieHeaders { session.configuration.httpCookieStorage?.setCookie(cookie) }
        }
        guard let response = HTTPURLResponse(url: url, statusCode: status,
                                             httpVersion: "HTTP/1.1", headerFields: headers) else {
            throw URLError(.badServerResponse)
        }
        return (try Data(contentsOf: responseFile), response)
    }
}
