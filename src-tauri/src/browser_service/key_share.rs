use crypto_box::{
    aead::{Aead, AeadCore, OsRng},
    PublicKey, SalsaBox, SecretKey,
};

use data_encoding::BASE64;
use tokio::sync::mpsc;

use std::{
    collections::HashMap,
    sync::{Arc, OnceLock},
    time::{Duration, Instant},
};

use onekeepass_core::error::{Error, Result};

pub(crate) type BrowserServiceTx = mpsc::Sender<String>;
pub(crate) type BrowserServiceRx = mpsc::Receiver<String>;

// Safari sessions have no long-lived connection that ends them: Safari replaces the
// extension's background every few minutes and each instance associates again. A
// Safari session not used for this long is dropped the next time any Safari session
// starts, so they do not pile up over a long app run.
const SAFARI_SESSION_IDLE_LIMIT: Duration = Duration::from_secs(60 * 60);

// Which listener a connection came in on. Requests are answered on the connection they
// arrived on; the kind decides which browsers may associate over it.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum ConnectionKind {
    // onekeepass-proxy, started by Firefox/Chrome/Brave through native messaging.
    // One long-lived connection per browser.
    Proxy,
    // The Safari web extension's handler (appex). One short connection per request.
    // peer_verified tells whether the connecting process passed the code-signature check
    Safari { peer_verified: bool },
}

// The reply channel of one accepted connection, plus where it came from
#[derive(Clone)]
pub(crate) struct ClientConnection {
    pub(crate) sender: Arc<BrowserServiceTx>,
    pub(crate) kind: ConnectionKind,
}

impl ClientConnection {
    pub(crate) async fn send(&self, message: String) {
        if let Err(e) = self.sender.send(message).await {
            log::error!("Reply could not be queued for the connection: {}", e);
        }
    }
}

static SESSION_STORE: OnceLock<SessionStore> = OnceLock::new();

// A session holds the keys agreed with one extension instance. It is independent of
// any connection: replies go back on the connection each request came in on, so a
// Safari session survives its per-request connections and appex restarts.
#[derive(Default)]
pub(crate) struct SessionStore {
    sessions: tokio::sync::Mutex<HashMap<String, Session>>,
}

impl SessionStore {
    fn shared() -> &'static SessionStore {
        SESSION_STORE.get_or_init(|| Default::default())
    }

    // Should be called first to create a new Session. 'push_sender' is the long-lived
    // proxy connection, kept only to tell that proxy to disconnect (see end_browser_sessions).
    // Safari has no such connection and passes None.
    pub(crate) async fn session_start(
        association_id: &str,
        client_id: &str,
        push_sender: Option<Arc<BrowserServiceTx>>,
    ) -> Result<()> {
        let session = Session {
            app_crypto_box: None,
            client_id: client_id.to_string(),
            push_sender,
            last_used: Instant::now(),
            send_counter: 0,
        };
        let mut sessions = Self::shared().sessions.lock().await;

        if client_id == super::SAFARI {
            sessions.retain(|_, s| {
                s.client_id != super::SAFARI || s.last_used.elapsed() < SAFARI_SESSION_IDLE_LIMIT
            });
        }

        sessions.insert(association_id.to_string(), session);

        Ok(())
    }

    // Removes every session of a browser, e.g. when the user turns that browser off.
    // A proxy connection is told to disconnect: the proxy exits on the special
    // DISCONNECT string and the extension's port then closes.
    pub(crate) async fn end_browser_sessions(client_id: &str) {
        let mut sessions = Self::shared().sessions.lock().await;
        let ended: Vec<Session> = {
            let ids: Vec<String> = sessions
                .iter()
                .filter(|(_, s)| s.client_id == client_id)
                .map(|(id, _)| id.clone())
                .collect();
            ids.iter().filter_map(|id| sessions.remove(id)).collect()
        };
        drop(sessions);

        log::info!("Ending {} session(s) of browser {}", ended.len(), client_id);

        for session in ended {
            if let Some(tx) = session.push_sender {
                let _ = tx.send("DISCONNECT".to_string()).await;
            }
        }
    }

    // Called to set up the crypto box for the session
    pub(crate) async fn init_session(
        association_id: &str,
        client_session_pub_key: &str,
    ) -> Result<String> {
        let mut sessions = Self::shared().sessions.lock().await;

        sessions.get_mut(association_id).map_or(
            Err(Error::DataError("Session is not available")),
            |session| session.init_session(client_session_pub_key),
        )
    }

    // Session specific message decryption
    #[allow(unused)]
    pub(crate) async fn decrypt(
        association_id: &str,
        encoded_nonce: &str,
        encoded_message: &str,
    ) -> Result<String> {
        let sessions = Self::shared().sessions.lock().await;
        sessions.get(association_id).map_or(
            Err(Error::DataError("Session is not available")),
            |session| session.decrypt(encoded_nonce, encoded_message),
        )
    }

    // Session specific message encryption
    pub(crate) async fn encrypt(association_id: &str, message: &str) -> Result<(String, String)> {
        let mut sessions = Self::shared().sessions.lock().await;
        sessions.get_mut(association_id).map_or(
            Err(Error::DataError("Session is not available")),
            |session| session.encrypt(message),
        )
    }
}

struct Session {
    app_crypto_box: Option<SalsaBox>,
    // The browser the session belongs to ("Firefox", "Chrome", "Brave", "Safari")
    client_id: String,
    // Set only for proxy connections; see SessionStore::session_start
    push_sender: Option<Arc<BrowserServiceTx>>,
    last_used: Instant,

    // Monotonically increasing counter embedded in every encrypted message
    // (inside the plaintext envelope) to prevent replay attacks.
    // Starts at 1 on the first encrypted message sent this session.
    send_counter: u64,
}

impl Session {
    fn init_session(&mut self, client_session_pub_key: &str) -> Result<String> {
        self.last_used = Instant::now();
        let app_session_private_key = SecretKey::generate(&mut OsRng);
        let pub_key = app_session_private_key.public_key().as_bytes().clone();

        // self.app_session_private_key = Some(app_session_private_key);

        // self.client_session_pub_key = BASE64
        //     .decode(client_session_pub_key.as_bytes())
        //     .map_err(|_| "Base64 decoding of client public key failed ")?;

        // self.app_session_pub_key = BASE64.encode(&pub_key);

        let client_session_pub_key_bytes = BASE64
            .decode(client_session_pub_key.as_bytes())
            .map_err(|_| "Base64 decoding of client public key failed ")?;

        let client_session_pub_key = PublicKey::from_slice(client_session_pub_key_bytes.as_slice())
            .map_err(|_| "Error in creating client pub key")?;

        let app_crypto_box = SalsaBox::new(&client_session_pub_key, &app_session_private_key);

        self.app_crypto_box = Some(app_crypto_box);

        Ok(BASE64.encode(&pub_key))
    }

    fn encrypt(&mut self, message: &str) -> Result<(String, String)> {
        self.last_used = Instant::now();
        let Some(app_crypto_box) = self.app_crypto_box.as_ref() else {
            return Err(Error::DataError("App crypto box is not available"));
        };

        // Increment per-session counter and embed it in the plaintext before
        // encrypting. The extension validates that each received seq is strictly
        // greater than the previous one, preventing replay attacks.
        self.send_counter += 1;
        let envelope = serde_json::json!({
            "seq": self.send_counter,
            "msg": message,
        })
        .to_string();

        // Each encryption uses a fresh random nonce
        let nonce = SalsaBox::generate_nonce(&mut OsRng);

        let enc_data = app_crypto_box
            .encrypt(&nonce, envelope.as_bytes())
            .map_err(|_| "Error in encryption")?;

        Ok((BASE64.encode(&nonce), BASE64.encode(&enc_data)))
    }

    fn decrypt(&self, encoded_nonce: &str, encoded_message: &str) -> Result<String> {
        let Some(app_crypto_box) = self.app_crypto_box.as_ref() else {
            return Err(Error::DataError("App crypto box is not available"));
        };

        // Need to decode the base64 encoded data
        let nonce = BASE64
            .decode(encoded_nonce.as_bytes())
            .map_err(|_| "Base64 decoding of encoded_nonce failed ")?;

        // Need to decode the base64 encoded data
        let message_bytes = BASE64
            .decode(encoded_message.as_bytes())
            .map_err(|_| "Base64 decoding of encoded_message failed ")?;

        let dec_data = app_crypto_box
            .decrypt(nonce.as_slice().into(), message_bytes.as_slice())
            .map_err(|_| "Error in encryption")?;

        let msg = String::from_utf8(dec_data).unwrap();

        Ok(msg)
    }

    // pub(crate) fn app_session_pub_key(&self) -> Option<String> {
    //     self.app_session_private_key.as_ref().map(|sk| {
    //         let pub_key = sk.public_key().as_bytes().clone();
    //         BASE64.encode(&pub_key)
    //     })
    // }
}

#[cfg(test)]
mod tests {
    use super::*;

    async fn session_count(client_id: &str) -> usize {
        let sessions = SessionStore::shared().sessions.lock().await;
        sessions.values().filter(|s| s.client_id == client_id).count()
    }

    // Ending one browser's sessions leaves other browsers alone, and a proxy session is
    // told to disconnect over its long-lived connection
    #[test]
    fn end_browser_sessions_only_ends_that_browser() {
        tauri::async_runtime::block_on(async {
            let (tx, mut rx) = mpsc::channel::<String>(4);
            SessionStore::session_start("test-proxy-1", "TestProxyBrowser", Some(Arc::new(tx)))
                .await
                .unwrap();
            SessionStore::session_start("test-other-1", "TestOtherBrowser", None)
                .await
                .unwrap();

            SessionStore::end_browser_sessions("TestProxyBrowser").await;

            assert_eq!(session_count("TestProxyBrowser").await, 0);
            assert_eq!(session_count("TestOtherBrowser").await, 1);
            assert_eq!(rx.recv().await.as_deref(), Some("DISCONNECT"));
        });
    }

    // A session is not tied to a connection: it encrypts for any later request
    #[test]
    fn session_without_connection_encrypts() {
        tauri::async_runtime::block_on(async {
            SessionStore::session_start("test-safari-1", "TestSafariLike", None)
                .await
                .unwrap();
            let client_key = SecretKey::generate(&mut OsRng);
            let client_pub = BASE64.encode(client_key.public_key().as_bytes());
            SessionStore::init_session("test-safari-1", &client_pub).await.unwrap();

            assert!(SessionStore::encrypt("test-safari-1", "first").await.is_ok());
            assert!(SessionStore::encrypt("test-safari-1", "second").await.is_ok());
        });
    }
}
