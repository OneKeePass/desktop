use std::collections::HashSet;

use serde::{Deserialize, Serialize};

use onekeepass_core::db_service::browser_extension::UrlMatchRule;
use onekeepass_core::error::{self, Result};

use crate::browser_service::{
    self, safari, start_proxy_handler, BraveNativeMessagingConfig, ChromeNativeMessagingConfig,
    FirefoxNativeMessagingConfig, BRAVE, CHROME, FIREFOX, SAFARI,
};

#[cfg(any(target_os = "macos", target_os = "windows"))]
fn has_chromium_browser(browsers: &Vec<String>) -> bool {
    browsers.contains(&CHROME.to_string()) || browsers.contains(&BRAVE.to_string())
}

#[derive(Debug, Deserialize)]
pub(crate) struct BrowserExtSupportData {
    extension_use_enabled: bool,
    allowed_browsers: Vec<String>,
    #[serde(default)]
    reconnect_browsers: Vec<String>,
    #[serde(default)]
    url_match_rule: UrlMatchRule,
}

// App level extension preference
#[derive(Default, Clone, Serialize, Deserialize, Debug)]
pub(crate) struct BrowserExtSupport {
    extension_use_enabled: bool,

    // Browsers granted to use extension to connect OneKeePass app
    // Still we need to enable browser ext connection to use individual database separately

    // If a browser name is in the allowed list, then we to add native message config file - org.onekeepass.onekeepass_browser.json
    // Need to remove native message config file when the browser name is removed from the list
    allowed_browsers: Vec<String>,

    // We do not get this value from frontend when we update this preference through 'update' fn
    // We update this field through 'user_confirmation' fn separately
    #[serde(skip)]
    user_confirmed_browsers: HashSet<String>,

    // Which URL matches the extension is offered for a page. Older preference
    // files do not have it and load with the default (prefer exact host).
    #[serde(default)]
    url_match_rule: UrlMatchRule,
}

impl BrowserExtSupport {
    pub(crate) fn url_match_rule(&self) -> UrlMatchRule {
        log::debug!("Returning url_match_rule {:?}",self.url_match_rule);
        self.url_match_rule
    }

    pub(crate) fn is_extension_use_enabled(&self, browser_id: &str) -> bool {
        let val = browser_id.to_string();
        self.extension_use_enabled
            && self.allowed_browsers.contains(&val)
            && self.user_confirmed_browsers.contains(&val)
    }

    pub(crate) fn _extension_use_enabled(&self) -> bool {
        self.extension_use_enabled
    }

    pub(crate) fn _is_allowed_browser(&self, browser_id: &str) -> bool {
        self.allowed_browsers.contains(&browser_id.to_string())
    }

    // Writes the native-messaging manifest for `browser_id`, establishing the
    // scoped folder access if sandboxed. Called after the user has picked the
    // folder via NSOpenPanel and the bookmark has already been stored.
    // Also (re)starts the proxy handler on success.
    pub(crate) fn write_browser_manifest_for(&mut self, browser_id: &str) -> Result<()> {
        match browser_id {
            FIREFOX => {
                self.write_manifest_with_scope(FIREFOX, FirefoxNativeMessagingConfig::write)?;
            }
            CHROME => {
                self.write_manifest_with_scope(CHROME, ChromeNativeMessagingConfig::write)?;
            }
            BRAVE => {
                self.write_manifest_with_scope(BRAVE, BraveNativeMessagingConfig::write)?;
            }
            _ => {
                return Err(error::Error::UnexpectedError(format!(
                    "Unknown browser id '{}'",
                    browser_id
                )));
            }
        }
        start_proxy_handler();
        Ok(())
    }

    // Need user's permission first time the browser extension tries to connect
    // It is assumed that the user has already checked the browsers to use with app after enabling the ap level extension use
    pub(super) fn user_confirmation(&mut self, browser_id: &str, confirmed: bool) {
        if confirmed {
            // We need to this browser id so that we do not ask for the user permission again
            self.user_confirmed_browsers.insert(browser_id.to_string());
        } else {
            // User has rejected the connection
            self.user_confirmed_browsers.remove(&browser_id.to_string());
        }

        // Safari has no request waiting for the answer (see safari.rs), and running the
        // stored verifier here would answer a waiting Chrome/Firefox request instead
        if browser_id == SAFARI {
            safari::user_answered(confirmed);
        } else {
            browser_service::run_verifier(confirmed);
        }
    }

    // Wraps a manifest file operation (write or remove) with a security-scoped
    // folder access grant when running under macOS App Sandbox.
    //
    // Non-sandboxed: calls `op` directly.
    // Sandboxed, bookmark present: resolves the bookmark, calls `op`, releases.
    //   If the OS flagged the bookmark as stale, the refreshed blob is persisted.
    // Sandboxed, bookmark absent: returns BrowserManifestNeedsUserGrant so
    //   the caller can surface a folder-picker dialog to the user.
    fn write_manifest_with_scope(
        &mut self,
        browser_id: &str,
        op: impl FnOnce() -> Result<()>,
    ) -> Result<()> {
        if !crate::sandbox::is_sandboxed() {
            return op();
        }

        let b64 = match crate::mas::bookmarks::load_browser_dir(browser_id) {
            Some(b) => b.clone(),
            None => return Err(needs_user_grant_error(browser_id)),
        };

        let (handle, refreshed) = match crate::mas::bookmarks::resolve_and_start(&b64) {
            Ok(r) => r,
            Err(e) => {
                // For example the folder was deleted. Only a new grant can help
                log::error!("Browser dir bookmark of {} is not usable: {}", browser_id, e);
                crate::mas::bookmarks::remove_browser_dir(browser_id);
                return Err(needs_user_grant_error(browser_id));
            }
        };

        if let Some(new_b64) = refreshed {
            if let Some(path) = crate::sandbox::browser_manifest_dir(browser_id) {
                crate::mas::bookmarks::store_browser_dir(
                    browser_id,
                    &path.to_string_lossy(),
                    &new_b64,
                );
            }
        }

        let result = op();
        crate::mas::bookmarks::release(handle);

        if let Err(e) = &result {
            // The bookmark does not give the access needed, for example when a parent of
            // a missing manifest folder was picked. Dropping it makes the next save ask
            // again instead of failing the same way every time.
            log::error!("Browser manifest change failed for {}: {}", browser_id, e);
            crate::mas::bookmarks::remove_browser_dir(browser_id);

            let dir_missing = crate::sandbox::browser_manifest_dir(browser_id)
                .is_some_and(|dir| !dir.exists());
            if dir_missing {
                return Err(needs_user_grant_error(browser_id));
            }
        }
        result
    }

    // Called when the app level "Browser extension support" settings are changed
    pub(super) fn update(&mut self, other: BrowserExtSupportData) -> Result<()> {
        // log::debug!("BrowserExtSupport update is called - existing allowed_browsers {:?}, new allowed_browsers {:?}",
        //     &self.allowed_browsers, &other.allowed_browsers, );

        log::debug!("BrowserExtSupportData update is called - incoming data {:?}",&other);

        // Independent of the browser manifests below, so it is kept even if writing
        // a manifest fails.
        self.url_match_rule = other.url_match_rule;

        // Save prior state so we can roll back if writing the manifest fails.
        let orig_enabled = self.extension_use_enabled;

        self.extension_use_enabled = other.extension_use_enabled;

        let allowed_browsers = self.allowed_browsers.clone();

        let result = if self.extension_use_enabled {
            // We call browser specific config file writing/removal first
            let r = self
                .firefox_ext_add_or_remove(&allowed_browsers, &other.allowed_browsers)
                .and_then(|_| {
                    #[cfg(any(target_os = "macos", target_os = "windows"))]
                    {
                        self.chromium_ext_add_or_remove(&allowed_browsers, &other.allowed_browsers)
                    }

                    #[cfg(not(any(target_os = "macos", target_os = "windows")))]
                    {
                        self.chrome_ext_add_or_remove(&allowed_browsers, &other.allowed_browsers)
                    }
                })
                .and_then(|_| {
                    #[cfg(any(target_os = "macos", target_os = "windows"))]
                    {
                        Ok(())
                    }

                    #[cfg(not(any(target_os = "macos", target_os = "windows")))]
                    {
                        self.brave_ext_add_or_remove(&allowed_browsers, &other.allowed_browsers)
                    }
                })
                .and_then(|_| {
                    #[cfg(any(target_os = "macos", target_os = "windows"))]
                    {
                        if other
                            .reconnect_browsers
                            .iter()
                            .any(|browser_id| browser_id == CHROME || browser_id == BRAVE)
                            && has_chromium_browser(&other.allowed_browsers)
                        {
                            self.write_browser_manifest_for(CHROME)?;
                        }
                    }

                    #[cfg(not(any(target_os = "macos", target_os = "windows")))]
                    {
                        for browser_id in &other.reconnect_browsers {
                            if other.allowed_browsers.contains(browser_id) {
                                self.write_browser_manifest_for(browser_id)?;
                            }
                        }
                    }
                    Ok(())
                })
                .and_then(|_| {
                    self.safari_ext_add_or_remove(&allowed_browsers, &other.allowed_browsers);
                    Ok(())
                });

            if r.is_ok() {
                // Finally update the allowed browsers list. Done only when all writes succeeded.
                self.allowed_browsers = other.allowed_browsers;
            }
            r
        } else {
            self.allowed_browsers = vec![];
            self.user_confirmed_browsers = HashSet::default();

            // Remove all existing browser native messaging config files as app level
            // extension use is disabled. Bookmark scope is used if sandboxed.
            let _ = self.write_manifest_with_scope(FIREFOX, FirefoxNativeMessagingConfig::remove);
            let _ = self.write_manifest_with_scope(CHROME, ChromeNativeMessagingConfig::remove);

            #[cfg(not(any(target_os = "macos", target_os = "windows")))]
            let _ = self.write_manifest_with_scope(BRAVE, BraveNativeMessagingConfig::remove);

            // Clear the stored bookmark files when integration is fully disabled so that
            // the next enable re-prompts via NSOpenPanel (fresh grant).
            crate::mas::bookmarks::clear_browser_dirs();

            safari::stop_safari_listener();

            Ok(())
        };

        if result.is_err() {
            self.extension_use_enabled = orig_enabled;
        }

        result
    }

    // Called onetime to start the extension proxy listener from app side when the app starts
    pub(crate) fn start_proxy_handling_service(&self) {
        // Assuming 'allowed_browsers' will have one or more  browser ids
        if self.extension_use_enabled {
            // Here we are assuming the native messsage config file is already written/copied
            // to browser specific location
            // TODO: Ensure that the config files are copied if required for all enabled browsers
            start_proxy_handler();

            if self.allowed_browsers.contains(&SAFARI.to_string()) {
                safari::start_safari_listener();
            }
        }
    }

    // Safari has no manifest to write. Turning it on starts the app's Safari socket,
    // turning it off stops the socket and ends the Safari sessions
    fn safari_ext_add_or_remove(
        &mut self,
        existing_allowed_browsers: &Vec<String>,
        new_allowed_browsers: &Vec<String>,
    ) {
        let safari = SAFARI.to_string();
        let was_on = existing_allowed_browsers.contains(&safari);
        let is_on = new_allowed_browsers.contains(&safari);

        if !was_on && is_on {
            log::debug!("Starting the Safari listener");
            safari::start_safari_listener();
        } else if was_on && !is_on {
            log::debug!("Stopping the Safari listener");
            self.user_confirmed_browsers.remove(SAFARI);
            safari::stop_safari_listener();
        }
    }

    fn firefox_ext_add_or_remove(
        &mut self,
        existing_allowed_browsers: &Vec<String>,
        new_allowed_browsers: &Vec<String>,
    ) -> Result<()> {
        // We call the config file writing/removal only if there is a change in allowed_browsers
        if !existing_allowed_browsers.contains(&FIREFOX.to_string())
            && new_allowed_browsers.contains(&FIREFOX.to_string())
        {
            // Extension is enabled at the app level and browser Firefox is ext support enabled

            log::debug!("Writing the firefox config....");

            self.write_manifest_with_scope(FIREFOX, FirefoxNativeMessagingConfig::write)?;

            // As app level ext is enabled, we need to start the app side Endpoint to listen messages from proxy
            start_proxy_handler();
        } else if existing_allowed_browsers.contains(&FIREFOX.to_string())
            && !new_allowed_browsers.contains(&FIREFOX.to_string())
        {
            // This means browser Firefox ext support is disabled and the allowed list does not have firefox
            // Then we remove the any previous config written so that next time
            // if user enables firefox in the allowed list, the config is written again

            // Need to remove any previous user confirmations
            self.user_confirmed_browsers.remove(FIREFOX);

            log::debug!("Removing the firefox config...");
            let r = self.write_manifest_with_scope(FIREFOX, FirefoxNativeMessagingConfig::remove);
            crate::mas::bookmarks::remove_browser_dir(FIREFOX);
            log::debug!(
                "After remove call for firefox native messaging config with result {:?}",
                &r
            );
        }

        Ok(())
    }

    #[cfg(any(target_os = "macos", target_os = "windows"))]
    fn chromium_ext_add_or_remove(
        &mut self,
        existing_allowed_browsers: &Vec<String>,
        new_allowed_browsers: &Vec<String>,
    ) -> Result<()> {
        let existing_chromium = has_chromium_browser(existing_allowed_browsers);
        let new_chromium = has_chromium_browser(new_allowed_browsers);

        if !existing_chromium && new_chromium {
            log::debug!("Writing the shared Chromium config for Chrome/Brave....");
            self.write_manifest_with_scope(CHROME, ChromeNativeMessagingConfig::write)?;
            start_proxy_handler();
        // Migration branch: rewrites the shared Chromium config when a user had
        // only Brave enabled under the previous (separate Brave config) model.
        // Not needed for this release, since Brave support is being introduced
        // for the first time and there is no prior Brave-only preference to migrate.
        // } else if existing_chromium
        //     && new_chromium
        //     && !existing_allowed_browsers.contains(&CHROME.to_string())
        //     && new_allowed_browsers.contains(&BRAVE.to_string())
        // {
        //     log::debug!("Writing the shared Chromium config for existing Brave preference....");
        //     self.write_manifest_with_scope(CHROME, ChromeNativeMessagingConfig::write)?;
        //     start_proxy_handler();
        } else if existing_chromium && !new_chromium {
            self.user_confirmed_browsers.remove(CHROME);
            self.user_confirmed_browsers.remove(BRAVE);

            log::debug!("Removing the shared Chromium config for Chrome/Brave...");
            let r = self.write_manifest_with_scope(CHROME, ChromeNativeMessagingConfig::remove);
            crate::mas::bookmarks::remove_browser_dir(CHROME);
            log::debug!(
                "After remove call for shared Chromium native messaging config with result {:?}",
                &r
            );
        }

        Ok(())
    }

    #[cfg(not(any(target_os = "macos", target_os = "windows")))]
    fn chrome_ext_add_or_remove(
        &mut self,
        existing_allowed_browsers: &Vec<String>,
        new_allowed_browsers: &Vec<String>,
    ) -> Result<()> {
        // We call the config file writing/removal only if there is a change in allowed_browsers
        if !existing_allowed_browsers.contains(&CHROME.to_string())
            && new_allowed_browsers.contains(&CHROME.to_string())
        {
            // Extension is enabled at the app level and browser Chrome is ext support enabled

            log::debug!("Writing the chrome config....");

            self.write_manifest_with_scope(CHROME, ChromeNativeMessagingConfig::write)?;

            // As app level ext is enabled, we need to start the app side Endpoint to listen messages from proxy
            start_proxy_handler();
        } else if existing_allowed_browsers.contains(&CHROME.to_string())
            && !new_allowed_browsers.contains(&CHROME.to_string())
        {
            // This means browser Chrome ext support is disabled and the allowed list does not have Chrome
            // Then we remove the any previous config written so that next time
            // if user enables Chrome in the allowed list, the config is written again

            // Need to remove any previous user confirmations
            self.user_confirmed_browsers.remove(CHROME);

            log::debug!("Removing the chrome config...");
            let r = self.write_manifest_with_scope(CHROME, ChromeNativeMessagingConfig::remove);
            crate::mas::bookmarks::remove_browser_dir(CHROME);
            log::debug!(
                "After remove call for chrome native messaging config with result {:?}",
                &r
            );
        }

        Ok(())
    }

    #[cfg(not(any(target_os = "macos", target_os = "windows")))]
    fn brave_ext_add_or_remove(
        &mut self,
        existing_allowed_browsers: &Vec<String>,
        new_allowed_browsers: &Vec<String>,
    ) -> Result<()> {
        // We call the config file writing/removal only if there is a change in allowed_browsers
        if !existing_allowed_browsers.contains(&BRAVE.to_string())
            && new_allowed_browsers.contains(&BRAVE.to_string())
        {
            // Extension is enabled at the app level and browser Brave is ext support enabled

            log::debug!("Writing the brave config....");

            self.write_manifest_with_scope(BRAVE, BraveNativeMessagingConfig::write)?;

            // As app level ext is enabled, we need to start the app side Endpoint to listen messages from proxy
            start_proxy_handler();
        } else if existing_allowed_browsers.contains(&BRAVE.to_string())
            && !new_allowed_browsers.contains(&BRAVE.to_string())
        {
            // This means browser Brave ext support is disabled and the allowed list does not have Brave
            // Then we remove the any previous config written so that next time
            // if user enables Brave in the allowed list, the config is written again

            // Need to remove any previous user confirmations
            self.user_confirmed_browsers.remove(BRAVE);

            log::debug!("Removing the brave config...");
            let r = self.write_manifest_with_scope(BRAVE, BraveNativeMessagingConfig::remove);
            crate::mas::bookmarks::remove_browser_dir(BRAVE);
            log::debug!(
                "After remove call for brave native messaging config with result {:?}",
                &r
            );
        }

        Ok(())
    }
}

// For now this feature is not used in the UI

// Browser permision for each individual database needs to be enabled or disabled
// #[derive(Default, Clone, Serialize, Deserialize, Debug)]
// pub(crate) struct DatabaseBrowserExtSupport {
//     db_key: String,
//     // List of browsers granted to use extension to connect to this database in 'db_key'
//     allowed_browsers: Vec<String>,
// }

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn older_preference_without_url_match_rule_loads_default() {
        let support: BrowserExtSupport = toml::from_str(
            "extension_use_enabled = true\nallowed_browsers = [\"Firefox\"]\n",
        )
        .unwrap();
        assert_eq!(support.url_match_rule(), UrlMatchRule::PreferExactHost);
    }

    #[test]
    fn url_match_rule_round_trips_through_toml() {
        let support: BrowserExtSupport = toml::from_str(
            "extension_use_enabled = true\nallowed_browsers = []\nurl_match_rule = \"whole_domain\"\n",
        )
        .unwrap();
        assert_eq!(support.url_match_rule(), UrlMatchRule::WholeDomain);
        let written = toml::to_string(&support).unwrap();
        assert!(written.contains("url_match_rule = \"whole_domain\""));
    }
}

// The prefix is parsed by the cljs bg-update-preference callback to distinguish this from
// a generic error and show the folder-picker dialog. Fields after it are separated by "|||":
// the browser id, the real manifest dir, and the folder the picker will open in when the
// manifest dir does not exist (empty when it does).
fn needs_user_grant_error(browser_id: &str) -> error::Error {
    let actual_dir = crate::sandbox::browser_manifest_dir(browser_id);
    let start_dir = actual_dir
        .as_deref()
        .filter(|dir| !dir.exists())
        .and_then(crate::sandbox::nearest_existing_dir);
    let to_text = |dir: Option<std::path::PathBuf>| {
        dir.map(|p| p.to_string_lossy().into_owned())
            .unwrap_or_default()
    };
    error::Error::UnexpectedError(format!(
        "BrowserManifestNeedsUserGrant:{}|||{}|||{}",
        browser_id,
        to_text(actual_dir.clone()),
        to_text(start_dir)
    ))
}
