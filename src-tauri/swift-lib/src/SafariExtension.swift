import Foundation
import SafariServices
import Security
import SwiftRs

// The Safari web extension that ships inside OneKeePass.app/Contents/PlugIns
private let safariExtensionBundleId = "com.onekeepass.safari-extension"

// What the process on the other end of the Safari socket must be: our extension,
// signed with an Apple-issued certificate of our team (Developer ID or Apple
// Development), or re-signed by Apple for distribution. Apple's re-signing leaf
// does not carry our team in subject.OU but a marker instead: 6.1.9 for the
// Mac App Store, 6.1.25.1 for TestFlight
private let safariExtensionRequirement =
    "identifier \"\(safariExtensionBundleId)\" and anchor apple generic and "
    + "(certificate leaf[subject.OU] = \"R632HLC6HR\" "
    + "or certificate leaf[field.1.2.840.113635.100.6.1.9] "
    + "or certificate leaf[field.1.2.840.113635.100.6.1.25.1])"

private let safariLogger = OkpLogger(tag: "SafariExtension")

// Holds a value set from a completion handler that runs on another thread
private final class ResultBox<T> {
    var value: T
    init(_ value: T) { self.value = value }
}

// True when the running process `pid` satisfies safariExtensionRequirement.
// Called for each connection accepted on the Safari socket.
@_cdecl("safari_extension_peer_is_valid")
public func safariExtensionPeerIsValid(pid: Int32) -> Bool {
    let attributes = [kSecGuestAttributePid: NSNumber(value: pid)] as CFDictionary
    var code: SecCode?
    var status = SecCodeCopyGuestWithAttributes(nil, attributes, [], &code)
    guard status == errSecSuccess, let peerCode = code else {
        safariLogger.error("No code object for peer pid \(pid): \(status)")
        return false
    }

    var requirement: SecRequirement?
    status = SecRequirementCreateWithString(safariExtensionRequirement as CFString, [], &requirement)
    guard status == errSecSuccess, let peerRequirement = requirement else {
        safariLogger.error("Safari extension code requirement did not compile: \(status)")
        return false
    }

    status = SecCodeCheckValidity(peerCode, [], peerRequirement)
    if status != errSecSuccess {
        safariLogger.error("Peer pid \(pid) is not the OneKeePass Safari extension: \(status)")
        return false
    }
    return true
}

// Whether the user has turned the extension on in Safari Settings → Extensions.
// Returns 0 when Safari does not know the extension (not installed, or the app was
// never launched from where it is now), 1 when it is off, 2 when it is on.
// Blocks for up to 5 seconds; never call it on the main thread.
@_cdecl("safari_extension_state")
public func safariExtensionState() -> Int {
    let result = ResultBox(0)
    let done = DispatchSemaphore(value: 0)

    SFSafariExtensionManager.getStateOfSafariExtension(withIdentifier: safariExtensionBundleId) {
        state, error in
        if let state = state {
            result.value = state.isEnabled ? 2 : 1
        } else {
            safariLogger.error("Safari extension state is not available: \(String(describing: error))")
        }
        done.signal()
    }

    if done.wait(timeout: .now() + 5) == .timedOut {
        safariLogger.error("Timed out reading the Safari extension state")
    }
    return result.value
}

// Opens Safari with its Extensions settings showing our extension.
// Returns false if Safari reported an error. Blocks for up to 10 seconds;
// never call it on the main thread.
@_cdecl("safari_extension_show_settings")
public func safariExtensionShowSettings() -> Bool {
    let result = ResultBox(false)
    let done = DispatchSemaphore(value: 0)

    SFSafariApplication.showPreferencesForExtension(withIdentifier: safariExtensionBundleId) {
        error in
        if let error = error {
            safariLogger.error("Opening Safari extension settings failed: \(error)")
        } else {
            result.value = true
        }
        done.signal()
    }

    if done.wait(timeout: .now() + 10) == .timedOut {
        safariLogger.error("Timed out opening Safari extension settings")
    }
    return result.value
}

// The App Group container that holds the Safari socket, as the system reports it.
// Since macOS 15 a non-sandboxed (Developer ID) app is let into a group container
// without the "access data from other apps" prompt only when it claims the group in
// its signature and finds the folder through this API; a path built by hand is
// prompted at every launch. Returns nil when the system gives no container.
// May wait for the user to answer that prompt; never call it on the main thread.
@_cdecl("safari_app_group_container_path")
public func safariAppGroupContainerPath(groupId: SRString) -> SRString? {
    guard let url = FileManager.default.containerURL(
        forSecurityApplicationGroupIdentifier: groupId.toString())
    else {
        safariLogger.error("No App Group container for \(groupId.toString())")
        return nil
    }
    return SRString(url.path)
}
