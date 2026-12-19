# macOS app extensions

The Xcode project for the app extensions that ship inside `OneKeePass.app`. It holds the Safari web
extension handler now, and the AutoFill credential provider later.

## Layout

| Path | What |
| --- | --- |
| `OneKeePassExtensions.xcodeproj` | Xcode 27 project in the text `project.xcproj` format |
| `SafariExtension/` | Target **OneKeePass Safari Extension** (`com.onekeepass.safari-extension`): the handler that Safari starts for each `sendNativeMessage` call |
| `DevHost/` | Target **OneKeePass Safari Dev Host**: a development-only app that carries the extension while the desktop app runs from `tauri dev`, which has no app bundle to put it in. Never shipped |
| `PipeTestExtension/` | A small web extension that tests only the path from Safari to the desktop app |

## How the handler works

The handler is the Safari counterpart of `onekeepass-proxy`, and it is only a pipe. For each request it:

1. takes the extension's message, which must be a JSON **string**
2. connects to `okp_safari_ipc_dev.sock` (Debug) or `okp_safari_ipc.sock` (Release) in the
   `group.com.onekeepass.desktop` container
3. writes the bytes with the proxy's 4-byte native-endian length prefix, reads one framed reply, and closes

It answers the extension with `{reply: "<the app's reply text>"}`, or `{error: "<code>", detail: "<text>"}`
when the pipe failed. The error codes are:

| Code | Meaning |
| --- | --- |
| `APP_NOT_LISTENING` | The desktop app is not running, or Safari is off in its Browser Integration settings |
| `TIMEOUT` | The app did not reply within 120 s |
| `IO_FAILED` | Any other socket failure, including the app closing the connection |
| `NO_GROUP_CONTAINER` | The App Group is not available to the extension (signing problem) |
| `BAD_CONFIGURATION` | `Info.plist` lacks the group or socket name (packaging problem) |
| `BAD_MESSAGE` | The extension sent something other than a string |

No JSON is parsed or formed in Swift. Message contents are never logged; logs use subsystem
`com.onekeepass.safari-extension`.

The desktop side is `src-tauri/src/browser_service/safari.rs`. It only accepts a peer signed as
`com.onekeepass.safari-extension` by the OneKeePass team or by Apple's App Store/TestFlight re-signing. Dev
builds (`onekeepass-dev`) only log a warning.

## Building

Code signing is turned off in the project. After `xcodebuild`, the web extension is copied into the appex's
`Contents/Resources`, and the appex is signed with `SafariExtension/SafariExtension.entitlements` and a
provisioning profile that lists the App Group. The release build does this for the extension inside
`OneKeePass.app`; maintainers have a separate script that does it for the dev host.
