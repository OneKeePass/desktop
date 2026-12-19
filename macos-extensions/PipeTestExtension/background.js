// Passes the popup's request to the native handler and returns what it answered.
// The request goes as a JSON string; the handler answers {reply: "<json text>"} or
// {error: "<code>", detail: "<text>"}.

// Safari ignores the application id and always uses the containing app's extension
const APP_ID = "com.onekeepass";

browser.runtime.onMessage.addListener((msg, _sender, sendResponse) => {
  if (msg && msg.kind === "native") {
    const started = performance.now();
    browser.runtime
      .sendNativeMessage(APP_ID, msg.payload)
      .then((answer) => sendResponse({ answer, ms: Math.round(performance.now() - started) }))
      .catch((e) => sendResponse({ exception: String(e), ms: Math.round(performance.now() - started) }));
    return true;
  }
  return false;
});
