import Foundation
import SafariServices
import os.log

// Safari starts this handler for every browser.runtime.sendNativeMessage call made by
// the OneKeePass web extension. It is the Safari counterpart of onekeepass-proxy: a
// plain pipe to the desktop app, with no logic of its own.
//
// The extension sends the request as a JSON *string*. Its bytes go to the desktop app's
// Safari socket unchanged, and the app's reply goes back unchanged. No JSON is parsed or
// formed here. The reply to the extension is a dictionary:
//   { "reply": "<the app's reply text>" }              on success
//   { "error": "<code>", "detail": "<text for logs>" } when the pipe failed
// The error codes are the PipeError cases below.
//
// Safari recycles this process every few minutes, so nothing is kept between requests.

let handlerLog = OSLog(subsystem: "com.onekeepass.safari-extension", category: "handler")

final class SafariWebExtensionHandler: NSObject, NSExtensionRequestHandling {

    func beginRequest(with context: NSExtensionContext) {
        let item = context.inputItems.first as? NSExtensionItem
        let message = item?.userInfo?[SFExtensionMessageKey]

        guard let text = message as? String else {
            let kind = String(describing: type(of: message as Any))
            os_log("Request is not a string but %{public}@", log: handlerLog, type: .error, kind)
            complete(context, failure: PipeFailure(.badMessage, "the request must be a JSON string, got \(kind)"))
            return
        }

        // The socket calls block, so they run off the thread Safari called us on
        DispatchQueue.global(qos: .userInitiated).async {
            switch SocketPipe.roundTrip(Data(text.utf8)) {
            case .success(let replyData):
                // Message contents can hold entry data, so only sizes are logged
                os_log("Request %d bytes, reply %d bytes", log: handlerLog, type: .debug,
                       text.utf8.count, replyData.count)
                complete(context, reply: String(decoding: replyData, as: UTF8.self))
            case .failure(let failure):
                os_log("Pipe failed: %{public}@ %{public}@", log: handlerLog, type: .error,
                       failure.code.rawValue, failure.detail)
                complete(context, failure: failure)
            }
        }
    }
}

private func complete(_ context: NSExtensionContext, reply: String) {
    send(context, ["reply": reply])
}

private func complete(_ context: NSExtensionContext, failure: PipeFailure) {
    send(context, ["error": failure.code.rawValue, "detail": failure.detail])
}

private func send(_ context: NSExtensionContext, _ message: [String: String]) {
    let response = NSExtensionItem()
    response.userInfo = [SFExtensionMessageKey: message]
    context.completeRequest(returningItems: [response], completionHandler: nil)
}
