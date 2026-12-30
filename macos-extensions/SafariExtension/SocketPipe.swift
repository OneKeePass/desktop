import Foundation

// One request/reply exchange with the desktop app over its Safari socket, using the same
// framing as onekeepass-proxy: a 4-byte native-endian length, then that many bytes.
//
// The socket is <App Group container>/<socket name>. Both names come from Info.plist,
// which gets them from build settings: Debug builds use the socket of `tauri dev`
// (feature onekeepass-dev) and Release builds the socket of a release app. The desktop
// app builds the same path in src-tauri/src/browser_service/safari.rs.

enum PipeError: String {
    // The request from the extension was not a string
    case badMessage = "BAD_MESSAGE"
    // Info.plist lacks the App Group or socket name: a packaging error
    case badConfiguration = "BAD_CONFIGURATION"
    // The App Group container is not available to this process: a signing error
    case noGroupContainer = "NO_GROUP_CONTAINER"
    // No socket to connect to: the desktop app is not running, or Safari is not turned
    // on in its Browser Integration settings
    case appNotListening = "APP_NOT_LISTENING"
    // The app did not reply in time
    case timeout = "TIMEOUT"
    // Any other socket failure
    case ioFailed = "IO_FAILED"
}

struct PipeFailure: Error {
    let code: PipeError
    let detail: String

    init(_ code: PipeError, _ detail: String) {
        self.code = code
        self.detail = detail
    }
}

enum SocketPipe {

    // Requests that wait for the user are answered at once with a "pending" reply, so a
    // reply normally takes milliseconds. This only frees the handler if the app hangs;
    // Safari ends the extension's background within a few minutes anyway
    private static let replyTimeoutSeconds = 120
    private static let sendTimeoutSeconds = 10

    // Larger replies are treated as a broken stream. Real replies are a few KB
    private static let maxReplyBytes: UInt32 = 64 * 1024 * 1024

    static func roundTrip(_ request: Data) -> Result<Data, PipeFailure> {
        switch socketPath() {
        case .success(let path): return roundTrip(request, socketPath: path)
        case .failure(let f): return .failure(f)
        }
    }

    static func roundTrip(_ request: Data, socketPath path: String) -> Result<Data, PipeFailure> {
        let fd = socket(AF_UNIX, SOCK_STREAM, 0)
        if fd < 0 {
            return .failure(PipeFailure(.ioFailed, "socket() failed: \(errnoText())"))
        }
        defer { close(fd) }

        // A closed peer must give an error, not kill this process with SIGPIPE
        var on: Int32 = 1
        setsockopt(fd, SOL_SOCKET, SO_NOSIGPIPE, &on, socklen_t(MemoryLayout<Int32>.size))
        setTimeout(fd, SO_RCVTIMEO, replyTimeoutSeconds)
        setTimeout(fd, SO_SNDTIMEO, sendTimeoutSeconds)

        if let failure = connect(fd, path) {
            return .failure(failure)
        }

        var length = UInt32(request.count)
        let header = Data(bytes: &length, count: 4)
        if let failure = writeAll(fd, header) ?? writeAll(fd, request) {
            return .failure(failure)
        }

        let replyHeader: Data
        switch readExactly(fd, 4) {
        case .success(let d): replyHeader = d
        case .failure(let f): return .failure(f)
        }
        let replyLength = replyHeader.withUnsafeBytes { $0.loadUnaligned(as: UInt32.self) }
        if replyLength > maxReplyBytes {
            return .failure(PipeFailure(.ioFailed, "reply length \(replyLength) is over the limit"))
        }
        return readExactly(fd, Int(replyLength))
    }

    private static func socketPath() -> Result<String, PipeFailure> {
        let info = Bundle.main.infoDictionary ?? [:]
        guard let group = info["OKPAppGroup"] as? String, !group.isEmpty,
              let socketName = info["OKPSafariSocketName"] as? String, !socketName.isEmpty
        else {
            return .failure(PipeFailure(.badConfiguration, "OKPAppGroup or OKPSafariSocketName missing from Info.plist"))
        }
        guard let container = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group) else {
            return .failure(PipeFailure(.noGroupContainer, "no container for App Group \(group)"))
        }
        return .success(container.appendingPathComponent(socketName).path)
    }

    private static func connect(_ fd: Int32, _ path: String) -> PipeFailure? {
        var addr = sockaddr_un()
        addr.sun_family = sa_family_t(AF_UNIX)
        let pathBytes = Array(path.utf8)
        // sun_path needs room for the terminating NUL
        if pathBytes.count >= MemoryLayout.size(ofValue: addr.sun_path) {
            return PipeFailure(.badConfiguration, "socket path is too long (\(pathBytes.count) bytes): \(path)")
        }
        withUnsafeMutableBytes(of: &addr.sun_path) { raw in
            raw.copyBytes(from: pathBytes)
            raw[pathBytes.count] = 0
        }
        let result = withUnsafePointer(to: &addr) {
            $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                Darwin.connect(fd, $0, socklen_t(MemoryLayout<sockaddr_un>.size))
            }
        }
        if result == 0 {
            return nil
        }
        let e = errno
        // ENOENT: no socket file. ECONNREFUSED: a file left behind with nobody listening
        if e == ENOENT || e == ECONNREFUSED {
            return PipeFailure(.appNotListening, "connect to \(path): \(errnoText(e))")
        }
        return PipeFailure(.ioFailed, "connect to \(path): \(errnoText(e))")
    }

    private static func writeAll(_ fd: Int32, _ data: Data) -> PipeFailure? {
        return data.withUnsafeBytes { raw -> PipeFailure? in
            var offset = 0
            while offset < raw.count {
                let n = write(fd, raw.baseAddress! + offset, raw.count - offset)
                if n < 0 && errno == EINTR { continue }
                if n <= 0 { return ioFailure("write", n) }
                offset += n
            }
            return nil
        }
    }

    private static func readExactly(_ fd: Int32, _ count: Int) -> Result<Data, PipeFailure> {
        var data = Data(count: count)
        var failure: PipeFailure?
        data.withUnsafeMutableBytes { raw in
            var offset = 0
            while offset < count {
                let n = read(fd, raw.baseAddress! + offset, count - offset)
                if n < 0 && errno == EINTR { continue }
                if n <= 0 {
                    failure = ioFailure("read", n)
                    return
                }
                offset += n
            }
        }
        if let failure = failure {
            return .failure(failure)
        }
        return .success(data)
    }

    // n == 0 means the app closed the connection; n < 0 is an error in errno
    private static func ioFailure(_ call: String, _ n: Int) -> PipeFailure {
        if n == 0 {
            return PipeFailure(.ioFailed, "\(call): the app closed the connection")
        }
        let e = errno
        if e == EAGAIN || e == EWOULDBLOCK {
            return PipeFailure(.timeout, "\(call): no answer from the app in time")
        }
        return PipeFailure(.ioFailed, "\(call): \(errnoText(e))")
    }

    private static func setTimeout(_ fd: Int32, _ option: Int32, _ seconds: Int) {
        var tv = timeval(tv_sec: seconds, tv_usec: 0)
        setsockopt(fd, SOL_SOCKET, option, &tv, socklen_t(MemoryLayout<timeval>.size))
    }

    private static func errnoText(_ e: Int32 = errno) -> String {
        return "errno \(e) (\(String(cString: strerror(e))))"
    }
}
