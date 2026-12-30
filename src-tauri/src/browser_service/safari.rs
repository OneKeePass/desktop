// Safari web extension support on the app side.
//
// Safari cannot start onekeepass-proxy. Its extension talks to a handler process
// (an app extension inside OneKeePass.app) that Safari starts and stops as it likes.
// That handler can reach only the App Group container, so the app listens on a
// separate socket there, only while Safari is turned on in Browser Integration.
//
// The handler is a plain pipe: for each extension request it connects, writes one
// framed request, reads one framed reply and closes. Requests are handled by the same
// code as the proxy's (message.rs); only Associate differs (see Request::verify_safari).

use std::sync::Mutex;

use super::SAFARI;

// ── First-time approval ──────────────────────────────────────────────────────

// Where the user's approval of Safari stands in this app run, while Safari is not yet
// allowed. Chrome/Firefox keep their Associate request waiting for the answer instead
// (see verifier.rs); Safari cannot, because its requests die with the extension's
// background every few minutes.
#[derive(Clone, Copy, PartialEq, Eq)]
enum Approval {
    NotAsked,
    // The connection dialog is showing in the app
    Pending,
    // The user clicked Reject. Not asked again until Safari is turned on again in
    // settings or the app restarts, so the extension's retries do not keep popping the dialog
    Rejected,
}

static APPROVAL: Mutex<Approval> = Mutex::new(Approval::NotAsked);

// Called for a Safari Associate while Safari is not yet allowed. Asks the user once
// and returns the error the extension gets: ASSOCIATION_PENDING (retry later) or
// ASSOCIATION_REJECTED (stop)
pub(crate) fn approval_state_for_associate() -> &'static str {
    let mut approval = APPROVAL.lock().unwrap();
    match *approval {
        Approval::Rejected => "ASSOCIATION_REJECTED",
        Approval::Pending => "ASSOCIATION_PENDING",
        Approval::NotAsked => {
            *approval = Approval::Pending;
            super::verifier::send_browser_connection_request(SAFARI);
            "ASSOCIATION_PENDING"
        }
    }
}

// Called with the user's answer from the connection dialog. On Allow the browser is
// already recorded as confirmed (BrowserExtSupport::user_confirmation), so the next
// Associate succeeds
pub(crate) fn user_answered(confirmed: bool) {
    let mut approval = APPROVAL.lock().unwrap();
    *approval = if confirmed {
        Approval::NotAsked
    } else {
        Approval::Rejected
    };
}

fn reset_approval() {
    *APPROVAL.lock().unwrap() = Approval::NotAsked;
}

// ── The Safari socket ────────────────────────────────────────────────────────

#[cfg(target_os = "macos")]
pub(crate) use macos::{
    extension_state, show_extension_settings, start_safari_listener, stop_safari_listener,
};

#[cfg(not(target_os = "macos"))]
pub(crate) fn start_safari_listener() {}

#[cfg(not(target_os = "macos"))]
pub(crate) fn stop_safari_listener() {}

#[cfg(target_os = "macos")]
mod macos {
    use std::os::unix::fs::PermissionsExt;
    use std::path::PathBuf;
    use std::sync::Mutex;

    use swift_rs::{swift, Bool, Int, Int32, SRString};
    use tauri::async_runtime::JoinHandle;
    use tokio::net::UnixListener;

    use crate::browser_service::{
        key_share::{ConnectionKind, SessionStore},
        proxy_handler::serve_connection,
    };
    use crate::sandbox;

    swift!(fn safari_extension_peer_is_valid(pid: Int32) -> Bool);
    swift!(fn safari_extension_state() -> Int);
    swift!(fn safari_extension_show_settings() -> Bool);
    swift!(fn safari_app_group_container_path(group_id: &SRString) -> Option<SRString>);

    // The extension handler builds the same path from the same names. The file is
    // <name>.sock, as tipsy names the proxy socket
    cfg_if::cfg_if! {
        if #[cfg(feature = "onekeepass-dev")] {
            const SAFARI_SOCKET_NAME: &str = "okp_safari_ipc_dev.sock";
        } else {
            const SAFARI_SOCKET_NAME: &str = "okp_safari_ipc.sock";
        }
    }

    // sockaddr_un.sun_path on macOS, including the terminating NUL
    const SUN_PATH_MAX: usize = 104;

    static LISTENER_TASK: Mutex<Option<JoinHandle<()>>> = Mutex::new(None);
    // The socket file the listener bound, removed again when it stops
    static BOUND_SOCKET: Mutex<Option<PathBuf>> = Mutex::new(None);

    // The folder comes from the system (FileManager.containerURL) so that a Developer ID
    // build, which claims the group through its provisioning profile, is let in without
    // the "access data from other apps" prompt. The path built by hand is only a
    // fallback, e.g. for `tauri dev`, which has no profile and is prompted anyway.
    // Blocking: the system call may wait for that prompt to be answered
    fn socket_path() -> Option<PathBuf> {
        let group_id = SRString::from(sandbox::APP_GROUP_ID);
        let dir = match unsafe { safari_app_group_container_path(&group_id) } {
            Some(path) => Some(PathBuf::from(path.as_str())),
            None => {
                log::warn!("The system gave no App Group container; using the built path");
                sandbox::safari_ipc_dir()
            }
        };
        dir.map(|dir| dir.join(SAFARI_SOCKET_NAME))
    }

    // Starts listening for the Safari extension unless already listening.
    // Called at app start when Safari is turned on, and when the user turns it on
    pub(crate) fn start_safari_listener() {
        let mut task = LISTENER_TASK.lock().unwrap();
        // A listener that ended on an error (e.g. bind failed) is started again
        if task.as_ref().is_some_and(|t| !t.inner().is_finished()) {
            log::debug!("Safari listener is already running");
            return;
        }
        super::reset_approval();
        *task = Some(tauri::async_runtime::spawn(run_listener()));
    }

    // Stops listening, removes the socket file and ends the Safari sessions. Called when
    // the user turns Safari or browser integration off
    pub(crate) fn stop_safari_listener() {
        tauri::async_runtime::spawn(SessionStore::end_browser_sessions(super::SAFARI));

        if let Some(task) = LISTENER_TASK.lock().unwrap().take() {
            task.abort();
            if let Some(path) = BOUND_SOCKET.lock().unwrap().take() {
                let _ = std::fs::remove_file(&path);
            }
            log::info!("Safari listener is stopped");
        }
    }

    async fn run_listener() {
        let path = tauri::async_runtime::spawn_blocking(socket_path)
            .await
            .ok()
            .flatten();
        let Some(path) = path else {
            log::error!("No home folder; the Safari listener is not started");
            return;
        };

        if path.as_os_str().len() >= SUN_PATH_MAX {
            log::error!(
                "Safari socket path is longer than the {} byte limit: {:?}",
                SUN_PATH_MAX,
                &path
            );
            return;
        }

        // The container exists once any sandboxed member of the group has run. A
        // Developer ID build may be the first, so it is created here
        if let Some(dir) = path.parent() {
            if let Err(e) = std::fs::create_dir_all(dir) {
                log::error!("Creating the App Group folder {:?} failed: {}", dir, e);
                return;
            }
        }

        // A socket file left by an earlier run would make bind fail
        let _ = std::fs::remove_file(&path);

        let listener = match UnixListener::bind(&path) {
            Ok(l) => l,
            Err(e) => {
                log::error!("Binding the Safari socket {:?} failed: {}", &path, e);
                return;
            }
        };

        // Only processes of this user may connect
        if let Err(e) = std::fs::set_permissions(&path, std::fs::Permissions::from_mode(0o600)) {
            log::error!("Setting permissions on the Safari socket failed: {}", e);
        }

        log::info!("Listening for the Safari extension at {:?}", &path);
        *BOUND_SOCKET.lock().unwrap() = Some(path.clone());

        loop {
            match listener.accept().await {
                Ok((stream, _)) => {
                    let peer_pid = stream.peer_cred().ok().and_then(|c| c.pid());
                    let peer_verified = match peer_pid {
                        Some(pid) => tauri::async_runtime::spawn_blocking(move || unsafe {
                            safari_extension_peer_is_valid(pid)
                        })
                        .await
                        .unwrap_or(false),
                        None => false,
                    };
                    log::debug!(
                        "Safari connection from pid {:?}, verified: {}",
                        peer_pid,
                        peer_verified
                    );
                    serve_connection(stream, ConnectionKind::Safari { peer_verified });
                }
                Err(e) => {
                    log::error!("Accepting a Safari connection failed: {}", e);
                }
            }
        }
    }

    // What Safari reports about our extension, for the settings page:
    // "not-installed", "disabled" or "enabled". Blocks; call it off the main thread
    pub(crate) fn extension_state() -> &'static str {
        match unsafe { safari_extension_state() } {
            2 => "enabled",
            1 => "disabled",
            _ => "not-installed",
        }
    }

    // Opens Safari's Extensions settings at our extension. Blocks; call it off the main thread
    pub(crate) fn show_extension_settings() -> bool {
        unsafe { safari_extension_show_settings() }
    }
}
