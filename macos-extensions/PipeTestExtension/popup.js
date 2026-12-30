const out = document.getElementById("out");

async function send(payload) {
  out.textContent = "Sending…";
  const result = await browser.runtime.sendMessage({ kind: "native", payload });
  let text = `${result.ms} ms\n`;
  if (result.exception) {
    text += `exception: ${result.exception}`;
  } else if (result.answer && typeof result.answer.reply === "string") {
    try {
      text += "reply:\n" + JSON.stringify(JSON.parse(result.answer.reply), null, 2);
    } catch (_) {
      text += "reply (not JSON):\n" + result.answer.reply;
    }
  } else {
    text += "handler answered:\n" + JSON.stringify(result.answer, null, 2);
  }
  out.textContent = text;
}

document.getElementById("associate").onclick = () =>
  send(JSON.stringify({ action: "Associate", client_id: "Safari" }));
document.getElementById("associate-wrong").onclick = () =>
  send(JSON.stringify({ action: "Associate", client_id: "Chrome" }));
document.getElementById("not-string").onclick = () =>
  send({ action: "Associate", client_id: "Safari" });
document.getElementById("send-raw").onclick = () =>
  send(document.getElementById("raw").value);
