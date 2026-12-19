import AppKit
import SafariServices

// Development-only app that carries the Safari extension while the desktop app runs
// from `tauri dev`, which has no app bundle to put the extension in. Launch it once so
// Safari registers the extension; it does nothing else. The released extension ships
// inside OneKeePass.app instead.

private let extensionBundleId = "com.onekeepass.safari-extension"

final class AppDelegate: NSObject, NSApplicationDelegate {
    private var window: NSWindow!
    private let stateLabel = NSTextField(labelWithString: "Extension state: checking…")

    func applicationDidFinishLaunching(_ notification: Notification) {
        buildWindow()
        refreshState()
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool {
        return true
    }

    private func buildWindow() {
        let socketName = Bundle.main.object(forInfoDictionaryKey: "OKPSafariSocketName") as? String ?? "?"
        let intro = NSTextField(wrappingLabelWithString: """
            This development app only carries the OneKeePass Safari extension. \
            The extension talks to the desktop app over \(socketName) in the \
            group.com.onekeepass.desktop container. Turn on Safari in the desktop app's \
            Browser Integration settings, then turn on the extension in Safari.
            """)
        let buttons = NSStackView(views: [
            NSButton(title: "Refresh", target: self, action: #selector(refreshState)),
            NSButton(title: "Open Safari Extension Settings", target: self, action: #selector(openSettings)),
        ])
        buttons.orientation = .horizontal

        let stack = NSStackView(views: [intro, stateLabel, buttons])
        stack.orientation = .vertical
        stack.alignment = .leading
        stack.spacing = 12
        stack.edgeInsets = NSEdgeInsets(top: 16, left: 16, bottom: 16, right: 16)

        window = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 520, height: 180),
                          styleMask: [.titled, .closable, .miniaturizable],
                          backing: .buffered, defer: false)
        window.title = "OneKeePass Safari Dev Host"
        window.contentView = stack
        intro.preferredMaxLayoutWidth = 488
        window.center()
        window.makeKeyAndOrderFront(nil)
        NSApp.activate(ignoringOtherApps: true)
    }

    @objc private func refreshState() {
        SFSafariExtensionManager.getStateOfSafariExtension(withIdentifier: extensionBundleId) { state, error in
            let text: String
            if let state = state {
                text = state.isEnabled ? "Extension state: turned on in Safari" : "Extension state: turned off in Safari"
            } else {
                text = "Extension state: unknown (\(error?.localizedDescription ?? "no answer"))"
            }
            DispatchQueue.main.async { self.stateLabel.stringValue = text }
        }
    }

    @objc private func openSettings() {
        SFSafariApplication.showPreferencesForExtension(withIdentifier: extensionBundleId) { error in
            if let error = error {
                DispatchQueue.main.async {
                    self.stateLabel.stringValue = "Opening Safari settings failed: \(error.localizedDescription)"
                }
            }
        }
    }
}

let app = NSApplication.shared
let delegate = AppDelegate()
app.delegate = delegate
app.setActivationPolicy(.regular)
app.run()
