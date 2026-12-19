// Copyright (c) 2026 Tarek Wasfy
import SwiftUI

@main
struct SmokeApp: App {
    var body: some Scene {
        WindowGroup {
            VStack(spacing: 12) {
                Text("MacDroid Xcode toolchain smoke")
                Text("Objective-C bridge: \(SmokeProbe.value())")
                Rectangle().fill(Color("SmokeAccent")).frame(width: 48, height: 48)
            }
            .padding()
        }
    }
}
