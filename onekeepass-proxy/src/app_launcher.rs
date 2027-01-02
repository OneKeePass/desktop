// Opens the main app when the user asks for it in the browser extension and the app is not running.
//
// The browser also starts this proxy on its own, for example each time the browser is opened. So the
// proxy never opens the app just because the connection failed. The extension has to ask for it with
// a 'LAUNCH_APP' message, which it sends only after a user's click.

use std::{
    io::Read,
    path::PathBuf,
    process::{Child, Command, Stdio},
    time::Duration,
};

use tipsy::{Connection, Endpoint, ServerId};
use tokio::time::{sleep, timeout, Instant};

const LAUNCH_APP_ACTION: &str = "LAUNCH_APP";

// The extension sends the launch message right after the browser starts this proxy. An extension that
// does not know this message sends nothing at this stage, and gets the connection error after this wait
const LAUNCH_REQUEST_WAIT: Duration = Duration::from_millis(500);

// How long the started app may take to listen to this proxy
const APP_START_WAIT: Duration = Duration::from_secs(20);
const CONNECT_RETRY_INTERVAL: Duration = Duration::from_millis(200);

// A launch message is tiny. Anything bigger is some other message and is not parsed here
const MAX_LAUNCH_MESSAGE_SIZE: usize = 256;

pub(crate) fn is_launch_request(message: &[u8]) -> bool {
    message.len() <= MAX_LAUNCH_MESSAGE_SIZE && serde_json::from_slice::<serde_json::Value>(message).is_ok_and(|v| v["action"] == LAUNCH_APP_ACTION)
}

fn read_launch_request(reader: &mut impl Read) -> bool {
    let mut length_bytes = [0; 4];
    if reader.read_exact(&mut length_bytes).is_err() {
        return false;
    }
    let message_length = u32::from_ne_bytes(length_bytes) as usize;
    if message_length > MAX_LAUNCH_MESSAGE_SIZE {
        return false;
    }
    let mut message = vec![0; message_length];
    reader.read_exact(&mut message).is_ok() && is_launch_request(&message)
}

// The reading thread may be left blocked on stdin when nothing is received in time. That is fine as the
// caller exits the process in that case
pub(crate) async fn launch_requested() -> bool {
    let read_task = tokio::task::spawn_blocking(|| read_launch_request(&mut std::io::stdin().lock()));
    matches!(timeout(LAUNCH_REQUEST_WAIT, read_task).await, Ok(Ok(true)))
}

// Only the app installed next to this proxy is started (e.g the deb and rpm packages). The path never
// comes from the extension.
// In a Flatpak this proxy runs in a sandbox that ends with the browser connection, and the app would end with it
#[cfg(target_os = "linux")]
fn main_app_path() -> Option<PathBuf> {
    if std::path::Path::new("/.flatpak-info").exists() {
        return None;
    }
    let app_path = std::env::current_exe().ok()?.parent()?.join("OneKeePass");
    app_path.is_file().then_some(app_path)
}

#[cfg(not(target_os = "linux"))]
fn main_app_path() -> Option<PathBuf> {
    None
}

fn launch(app_path: &PathBuf) -> std::io::Result<Child> {
    let mut command = Command::new(app_path);
    // stdout of this proxy is the channel to the browser and the app should not write to it
    command.stdin(Stdio::null()).stdout(Stdio::null()).stderr(Stdio::null());

    // The app should stay open when the browser ends this proxy
    #[cfg(unix)]
    std::os::unix::process::CommandExt::process_group(&mut command, 0);

    command.spawn()
}

// Starts the main app and waits till it accepts the connection
pub(crate) async fn launch_and_connect(server_id: impl Fn() -> ServerId<&'static str>) -> Option<Connection> {
    let Some(app_path) = main_app_path() else {
        log::warn!("The main app is not found next to this proxy and it is not launched");
        return None;
    };

    let mut app = match launch(&app_path) {
        Ok(child) => child,
        Err(e) => {
            log::error!("Launching the main app {} failed with error {}", app_path.display(), e);
            return None;
        }
    };

    log::info!("Launched the main app {} on the extension's request", app_path.display());

    let deadline = Instant::now() + APP_START_WAIT;
    while Instant::now() < deadline {
        if let Ok(connection) = Endpoint::connect(server_id()).await {
            return Some(connection);
        }
        if let Ok(Some(status)) = app.try_wait() {
            log::error!("The launched main app exited with {}", status);
            return None;
        }
        sleep(CONNECT_RETRY_INTERVAL).await;
    }

    log::error!("The launched main app did not accept a connection in time");
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    fn framed(message: &str) -> Vec<u8> {
        let mut bytes = (message.len() as u32).to_ne_bytes().to_vec();
        bytes.extend_from_slice(message.as_bytes());
        bytes
    }

    #[test]
    fn accepts_only_the_launch_action() {
        assert!(read_launch_request(&mut framed(r#"{"action":"LAUNCH_APP"}"#).as_slice()));
        assert!(!read_launch_request(
            &mut framed(r#"{"action":"Associate","client_id":"LAUNCH_APP"}"#).as_slice()
        ));
        assert!(!read_launch_request(&mut framed("LAUNCH_APP").as_slice()));
        assert!(!read_launch_request(&mut framed("[]").as_slice()));
    }

    #[test]
    fn rejects_closed_truncated_and_oversized_input() {
        assert!(!read_launch_request(&mut [].as_slice()));
        assert!(!read_launch_request(&mut framed(r#"{"action":"LAUNCH_APP"}"#)[..10].as_ref()));
        assert!(!read_launch_request(&mut u32::MAX.to_ne_bytes().as_slice()));
        let padded = format!(r#"{{"action":"LAUNCH_APP","pad":"{}"}}"#, "x".repeat(MAX_LAUNCH_MESSAGE_SIZE));
        assert!(!read_launch_request(&mut framed(&padded).as_slice()));
    }
}
