// swift-tools-version: 5.9
// Copyright (c) 2026 Tarek Wasfy
import PackageDescription

let package = Package(
    name: "MacDroidControl",
    platforms: [.macOS(.v13)],
    products: [.executable(name: "MacDroidControl", targets: ["MacDroidControl"])],
    targets: [.executableTarget(name: "MacDroidControl")]
)
