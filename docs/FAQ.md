# Frequently Asked Questions

Here are some common ones. More will be added in due time

## Where and how the database is stored?
OneKeePass stores all your passwords and other details in a single encrypted file in any place of your choosing in the file system 

## What is the format of the OneKeePass database?
OneKeePass supports the well known [KeePass](https://keepass.info/help/kb/kdbx_4.1.html) database format KDBX 4

## How many databases can be opened ?
You can open many databases at the same time. Each database is opened in a separate tab

## How to synchrozie the database file between devices?
OneKeePass does not do any automatic synchronization at this time. As the password database is a single file, you can 
use any of the cloud storage service for the synchronization between devices and also for the backup

## What is a key file ?
A key file is a file containing random bytes that is used in addition to your master key for additional security. You can basically use any file you want as a key file. Such a file should have random bytes data and the content of this random data remains the same as long as it is used as key file.

## What is a master key?
The database file is encrypted using a master key. This master key is derived using multiple components: a master password, a key file or both

Accordingly you can use only a master password or only a key file or both to secure your database

## What happens when a database is locked?

Locking is not only about hiding the screen. From release 0.25.0 onwards, locking a database also protects what is held in memory:

- The decrypted contents of the database are removed from memory and kept only as encrypted data until you unlock it again
- Entry attachment contents are protected the same way, and the plain content is overwritten before it is released
- A locked database is not reachable by the browser extension — password autofill, passkey registration and passkey authentication only see databases that are unlocked
- A locked database cannot be saved. If it has unsaved changes, OneKeePass tells you so and asks you to unlock it first, or to close/quit without saving those changes

You can lock a database from the toolbar or from the **Database -> Lock Database** menu. It is also locked automatically after the session timeout set in **Application Settings -> Security**. Only clicks in the OneKeePass app restart this timeout; using the browser extension does not.

Up to release 0.28.0, the session timeout locked only the app's screen. The database contents stayed decrypted in memory, and the browser extension and SSH agent could still use them. If you use one of those releases, lock the database yourself when you step away.

## Does OneKeePass lock my databases when the computer goes to sleep?

Yes. From release 0.25.0 onwards, all open databases are locked when the machine is about to suspend or sleep, on macOS, Windows and Linux.

The Flatpak build from Flathub is the exception: its sandbox has no permission to watch for the system going to sleep, so lock your databases yourself before suspending.

This matters because a suspended machine may write its whole memory image to a hibernation or sleep file on disk. The locking is done before the system sleeps, so what lands in that file is encrypted data rather than your decrypted passwords. When you come back, the databases are showing the lock screen and you unlock them as usual.

## Can I unlock quickly with Windows Hello or TouchID?

Yes. When your computer supports it, OneKeePass can re-unlock an already open database with the system's own authentication instead of retyping the master password:

- **macOS** — TouchID / FaceID
- **Windows** — Windows Hello (PIN or biometric), from release 0.25.0 onwards

The key needed while a database is open is held by the platform's own secure store — the Keychain on macOS, Credential Manager on Windows, and the freedesktop Secret Service (GNOME Keyring, KWallet and similar) on Linux. It is never written to the database file or to the application preferences.

This only applies to a database that is already open in OneKeePass. Opening a database from disk always requires the master key.

## How are entries organized ?
Entries are organized so that you can view them as  Entry types or Categories or Group tree or Tagged entries. 

<details>
<summary>Types</summary>
<h1 align="center">
  <img src="../screenshots/Entry-Cat-Types.jpg" alt=""  />
  <br>
</h1>
</details>

<details>
<summary>Tags</summary>
<h1 align="center">
  <img src="../screenshots/Entry-Cat-Tags.jpg" alt=""  />
  <br>
</h1>
</details>

<details>
<summary>Categories</summary>
<h1 align="center">
  <img src="../screenshots/Entry-Cat-Categories.jpg" alt=""  />
  <br>
</h1>
</details>

<details>
<summary>Groups</summary>
<h1 align="center">
  <img src="../screenshots/Entry-Cat-Groups.jpg" alt=""  />
  <br>
</h1>
</details>


## What are the entry categories ?
It is just the flattened list of keepass groups instead of a tree/folder like structure


## What is an entry type?
Each entry type has certain set of fields. For example *Login* entry type include fields like username, password, url etc.
OneKeePass supports several built-in standard entry types: Login, Credit/Debit Card, Bank Account, Identity, Passport, Driver License, SSH Key and Wireless Router.
More standard entry types will be added. 


## Can I create custom entry type?
You can create a custom type with sections and fields. Such custom entry type can be used as template while creating new entries

<details>
<summary>See the image here</summary>
<h1 align="center">
  <img src="../screenshots/New-Custom-Entry-Type.jpg" alt=""  />
  <br>
</h1>

</details>

## What field types can a custom field have?

When you add a custom field to an entry, you can choose its data type: **Text**, **Boolean** or **Date**.

- A **Text** field is a normal value field (and can be marked as a protected/secret field).
- A **Boolean** field shows a switch that stores a true/false value.
- A **Date** field shows a date value and provides a date picker for selecting and editing the date.

These field types are also used by some of the built-in entry types (for example the date fields in *Passport* and *Driver License*).

<details>
<summary>See the field type selection here</summary>
<h1 align="center">
  <img src="../screenshots/Custom-Field-Type-Selection.jpg" alt=""  />
  <br>
</h1>
</details>

## Are file attachments supported?
Yes. You can attach any number of files to an entry. In the entry form screen, you can upload, view and delete. Any previously attahed file can be copied to a location outside the database.

It is recommended to use this feature only to store few/small files.
 
As these attached file contents are encrypted and stored within the database, attaching many/large files is considered to be out of the scope of a password manager. The database opening and saving then will be slow. It is better to use a specialized file encryption softwares - VeraCrypt,Cryptomator - to store many/large files

## How do to add one or more TOTPs (Timed One-Time Passwords) to an Entry?
Select an entry and click **Edit** button or add a new entry. When the entry form is in edit mode, you can click **Set up One-Time Password** to add a TOTP - [Fig 1](../screenshots/to-show-setupotp-additional-otp-link.jpg). A dialog box is opened - [Fig 2](../screenshots/setup-otp-dialog1.jpg). In the dialog box, you can enter the secret string or OTP url that you got from the website or application you are authenticating to. On entering valid values, the otp token will be generated 

You can add more than one TOTP fields for an Entry under the section **ADDITIONAL ONE-TIME PASSWORDS**. To add additional OTP fields, please click on the **+** as seen in [Fig 1](../screenshots/to-show-setupotp-additional-otp-link.jpg). In the opened dialog - see [Fig 3](../screenshots/Additional-otp-dialog1.jpg) and [Fig 4](../screenshots/Additional-otp-dialog2.jpg), please provide a field name and then secret string or otp url

If you want to update or to change an OTP field, the existing field needs to be deleted first and added with new values

<details>
<summary>You can see generated OTP values with progress indicators</summary>
<h1 align="center">
  <img src="../screenshots/Showing-Generated-Tokens-With-Time-Progress.jpg" alt=""  />
  <br>
</h1>
</details>

## Can the OneKeePass window get out of the way after I copy a password?

Yes. In **Application Settings -> General -> Window Behavior**, the **After copying to clipboard** setting chooses what happens to the window when you copy a field such as a username or password:

- **Do nothing** — the window stays where it is. This is the default
- **Minimize window** — from release 0.26.0 onwards
- **Send window to background** — from release 0.27.0 onwards. OneKeePass moves behind the window you were using before, so you can paste straight away without the window being minimized

Send window to background is not available on Linux with Wayland, which does not let an app switch to another app's window. Use Minimize window there instead.

## Is Auto-Type supported ?
Yes. For now few basic features are supported for macOS and soon supports for other platforms will be added. See [here](./AUTO-TYPE.md) for additional details

## How to do Automatic Database Opening ?

One or more databases can be opened automatically when you open a single database. For this, you need to create a special group called **AutoOpen** under the root group. 

Create entries using the entry template/type **Auto Database Open** in this group. 

Enter the file path in the 'URL' field and password in the 'Password' field.  If there is any key file is used, then the key file path is entered in the 'UserName' field 

The database file path should start with **kdbx://**

Some examples are:

```
kdbx://./MyPasswords.kdbx

kdbx://{DB_DIR}/MyPasswords.kdbx

kdbx://{DB_DIR}/child-databases/MyPasswords.kdbx

```

Key file path examples:

```
./MyKeyFile.keyx

{DB_DIR}/MyKeyFile.keyx

{DB_DIR}/all-my-keys/MyKeyFile.keyx

```

When this main database is opened, all child databases will be opened automatically


## How to do merging of two databases?

After opening a database, you can use the application menu "Database -> Merge Database..." 

Then choose any of a valid keepass database file to merge with the currently opened file

## Can I import passwords from other password managers?

Yes. OneKeePass imports passwords from CSV (Comma Separated Values) files, which is what nearly every password manager and browser can export. This is useful when migrating from another password manager or when importing passwords you have exported earlier.

**How to import a CSV file:**

1. Open or create a database where you want to import the passwords
2. Use the menu option **Database -> Import**
3. Select the CSV file you want to import
4. Check the column mapping shown for the file and correct anything that is wrong
5. OneKeePass creates the entries in your database. The import is not saved automatically — review the result and save the database

**Exports that are recognised automatically:**

From release 0.25.0 onwards, OneKeePass looks at the header row of the file and recognises the export format of these products:

- Bitwarden
- 1Password
- LastPass
- NordPass
- Proton Pass
- Dashlane
- Safari / iCloud Passwords
- Firefox
- Chrome / Edge

When the file is recognised, the **Exported from** field shows the detected product and the column mapping is filled in for you. You can still change any column before importing.

**Any other CSV file:**

If the export is not recognised, choose **Generic CSV** in the **Exported from** field and map each column yourself. The only requirement is that the first row of the file is a header row naming the columns.

**What gets imported:**

- Standard fields — title, username, password, URL and notes
- The group/folder structure of the export, where the file carries one
- Card and identity details, from the exports that carry them, into the matching OneKeePass entry types rather than being flattened into notes
- Any remaining columns you map, which are created as custom fields on the entry


## Does OneKeePass provide any Browser Extension?

Yes, a basic version is supported from OneKeePass 0.17.0 onwards. 

You can get the extension for [Firefox](https://addons.mozilla.org/en-US/firefox/addon/onekeepass-browser/) or [Chrome](https://chromewebstore.google.com/detail/onekeepass-browser/cmdmojmbfcpkloflnjkkdjcflaidangh)

Brave uses the same extension as Chrome. For Safari there is nothing to download, because the extension comes with the macOS app — see [How do I use OneKeePass in Safari?](#how-do-i-use-onekeepass-in-safari)

You also need to enable the browser extension use in OneKeePass's **Application Settings**

Application Settings -> Browser Integration -> Enable browser Integration -> Enable the browsers you use

<details>
<summary>See the settings screen here</summary>
<h1 align="center">
  <img src="../screenshots/Browser-Integration-Enable.jpg" alt=""  />
  <br>
</h1>
</details>

## How do I use OneKeePass in Safari?

From release 0.28.1 onwards, the OneKeePass macOS app includes an extension for **Safari 18.4 or later**. It works with both the Mac App Store version and the one from the [releases](https://github.com/OneKeePass/desktop/releases) page.

1. Open the OneKeePass app at least once, so that Safari finds the extension
2. In OneKeePass, enable **Safari** under **Application Settings -> Browser Integration**
3. In Safari, open **Safari -> Settings -> Extensions** and turn on **OneKeePass**
4. Allow the extension on all websites when Safari asks
5. Click the OneKeePass icon in Safari's toolbar, and approve the connection in the OneKeePass app

Keep only one copy of OneKeePass on your Mac. With both the Mac App Store version and the downloaded version installed, Safari finds the same extension twice and may use the wrong one or turn it off.

See the [extension's user guide](https://github.com/OneKeePass/onekeepass-browser/blob/main/docs/user-guide.md#using-onekeepass-in-safari) for how passkeys work in Safari and how to turn off Safari's own password menu.

## Why does the Mac App Store version ask for access to a folder when I enable a browser?

Firefox, Chrome and Brave find OneKeePass through a small file in a folder called `NativeMessagingHosts`. Firefox has its own, and Brave uses the one of Chrome. An app from the Mac App Store can write there only after you allow it. Click **Allow** in the OneKeePass message, then click **Open** in the folder window without choosing another folder.

From release 0.28.1 onwards, this also works when the browser has not created that folder yet. The window then opens in a parent folder, and OneKeePass creates the missing one after you click **Open**. It keeps access only to the browser's `NativeMessagingHosts` folder.

Safari does not need this step.

## The browser extension can't connect to OneKeePass on Linux (Flatpak/Snap browser)

On immutable / atomic Linux distributions such as **Bazzite, Fedora Silverblue/Kinoite, and SteamOS**, the browser is usually installed as a **Flatpak** (or, on some distros, a **Snap**) rather than as a native package. A sandboxed browser cannot connect to OneKeePass even though everything looks correctly enabled, because:

- Flatpak Firefox does **not** read the native messaging manifest from `~/.mozilla/native-messaging-hosts/`. It only looks inside its own sandbox, at `~/.var/app/org.mozilla.firefox/.mozilla/native-messaging-hosts/`.
- Even when the manifest is found, the sandbox cannot launch the host `onekeepass-proxy` binary, and the proxy cannot reach the OneKeePass socket, without extra Flatpak permissions.

This is a general limitation of native messaging with sandboxed browsers (it affects KeePassXC, Bitwarden, 1Password, etc. the same way), not something specific to OneKeePass.

**Recommended fix — use a non-sandboxed browser.** Install Firefox or Chrome as a native package (for example, layer it with `rpm-ostree install firefox`, or run it inside a `distrobox`/`toolbox` container). With a native browser, OneKeePass writes the manifest to the location the browser reads, and integration works without any extra steps.

**Advanced workaround — keep the Flatpak browser.** If you want to keep using the Flatpak browser, you have to bridge the sandbox manually:

1. Copy the manifest OneKeePass wrote into the browser's Flatpak path, e.g.
   `cp ~/.mozilla/native-messaging-hosts/org.onekeepass.onekeepass_browser.json ~/.var/app/org.mozilla.firefox/.mozilla/native-messaging-hosts/`
2. Grant the browser Flatpak permission to talk to the host:
   `flatpak override --user --talk-name=org.freedesktop.Flatpak org.mozilla.firefox`
3. Edit the `path` in the copied manifest to invoke the proxy through the host, e.g. wrap it with `flatpak-spawn --host /path/to/onekeepass-proxy`.

If OneKeePass itself is installed from Flathub, the manifest's `path` points at the OneKeePass Flatpak launcher instead of `onekeepass-proxy`. The steps above have not been tested with that combination.

The non-sandboxed browser is the simpler and more reliable option.

## How can I quickly reopen recently used databases?

OneKeePass maintains a list of recently opened databases. You can access this list from the **File -> Open Recent** menu option. This allows you to quickly reopen databases you frequently use without having to navigate to their file locations.

## Can I manage multiple databases at the same time?

Yes. You can open multiple databases, and each one appears in its own tab. You can easily switch between databases by clicking on the tabs. Tabs can be rearranged by dragging and dropping them to your preferred order.

## How can I clone an entry to another database?

When you have multiple databases open, you can clone an entry from one database to another. Right-click on an entry in the entry list and select **Clone to Database** from the context menu. Choose the destination database from the list, and the entry will be copied to that database. This is useful for sharing entries across databases without manually recreating them.

## How can I move entries between groups using drag and drop?

You can select one or more entries and drag them to a different group in the group tree. Simply click and hold on a selected entry (or multiple selected entries) and drag them over the target group. The target group will be highlighted to indicate where the entries will be moved.

## What happens if my database file is changed externally?

OneKeePass automatically detects when a database file is modified by another application or instance. When this happens, the changes are automatically merged into your current session. You'll be notified of any conflicts, and the changes are seamlessly integrated into your open database.

## How do I configure database backups?

You can configure backup settings using the **File Management** panel accessible from the application menu. Here you can:
- Enable or disable automatic backup file creation
- Specify the directory where backup files should be stored
- Set **Backup copies to keep** — how many backup copies are retained for each database. Once that many exist, the oldest is removed as a new one is written

Backups are created whenever you save changes to your database.

## Can OneKeePass save automatically after I make a change?

Yes. **Auto save after an edit** is available from release 0.25.0 onwards in the **File Management** panel of Application Settings. It is off by default.

When it is enabled, the database is saved as soon as you finish an edit — adding or changing an entry or a group, cloning an entry or group, uploading an attachment, changing a custom entry type, or changing the database settings.

Some changes are deliberately left out of auto save, so that closing a database without saving remains a way to undo them:

- CSV imports and database merges — bulk changes you are expected to review before committing
- Deletions, including moves to the recycle bin and emptying it
- Moving or reorganising groups and entries
- Cloning or moving an entry into another database

For those, the save indicator turns on as usual and you save when you are satisfied with the result.

## How do I merge two open databases?

If you have two similar databases open, you can merge them together. Use the application menu **Database -> Merge Database...** option. OneKeePass will combine entries and groups from both databases. This is particularly useful when you want to consolidate multiple password databases into one.

## Can I use OneKeePass to autofill passwords or use passkeys on websites?

Yes, password autofill, passkey registration and passkey authentication are supported. You need to install the OneKeePass-Browser extension in a supported browser ([Firefox](https://addons.mozilla.org/en-US/firefox/addon/onekeepass-browser/) or [Chrome](https://chromewebstore.google.com/detail/onekeepass-browser/cmdmojmbfcpkloflnjkkdjcflaidangh)) and enable browser integration in Application Settings. In Safari on macOS the extension comes with the app — see [How do I use OneKeePass in Safari?](#how-do-i-use-onekeepass-in-safari)

**Password Autofill:** The extension detects login forms and can fill your saved credentials from any open database.

**Passkey Registration:** When a website offers passkey creation, the extension handles the registration and stores the passkey in your database. You can choose which group and entry to store it in.

**Passkey Authentication:** When a website requests a passkey for sign-in, the extension finds matching passkeys in your open databases and lets you select one to authenticate.

Passkey entries are stored in standard KDBX4 format, compatible with other KeePass-based password managers.

The browser extension is supported in Firefox, Chrome, Brave, and Safari (macOS only, from release 0.28.1 onwards).

## How do I use custom icons for entries and groups?

You can assign custom icons to any entry or group. Icons can be added from a local image file or automatically fetched as a favicon from a website URL.

To manage all custom icons stored in the database, use **Database -> Manage Icons**. From there you can upload new icons, add icons by URL, and delete icons that are no longer needed.

To assign an icon to an entry, open the entry form in edit mode and select the icon field. To assign an icon to a group, open the group form and select the icon field.

Custom icons are stored inside the KDBX database file and are compatible with other KeePass-based applications.

## Can I store my database on a remote SFTP or WebDAV server?

Yes. OneKeePass supports creating and opening databases stored directly on SFTP and WebDAV servers without needing any intermediate sync tool.

**Opening a remote database:** Use **File -> Open Remote Database** and choose SFTP or WebDAV. Enter your server details to browse and open a database file.

**Creating a new remote database:** Use **File -> New Database** and choose to save to a remote location. After entering the new database settings, you can select a remote folder on your SFTP or WebDAV server.

**Remote connection entries:** You can store your SFTP or WebDAV connection credentials securely inside the database using the special entry types **SFTP Connection** and **WebDAV Connection**. When these entries exist, OneKeePass can use them directly to reconnect to the server, so you do not have to re-enter credentials each time.

## What are "SFTP Connection" and "WebDAV Connection" entry types?

These are built-in entry types for storing remote server connection credentials inside your database.

An **SFTP Connection** entry holds the host, port, username, and optionally a private key for an SSH/SFTP server.

A **WebDAV Connection** entry holds the server URL, username, and password for a WebDAV server.

Once these entries exist in your database, OneKeePass uses them automatically when you open or save a remote database on that server. You can create them through the remote connection dialog or by adding a new entry and selecting the appropriate entry type.

## Is there a portable version for Windows?

Yes. From release 0.24.0 onwards, a portable version is available as a zip file (e.g. `OneKeePass_x.y.z_Windows_x64_Portable.zip`) on the [releases](https://github.com/OneKeePass/desktop/releases) page. Extract the zip file to any folder — including a USB stick — and run `OneKeePass.exe` directly. No installation or admin rights are required, and the application stores its settings within its own folder

**Note:** The portable version requires the **Microsoft Edge WebView2 Runtime** to be present on the machine. Windows 11 and most up-to-date Windows 10 systems already have it. On a machine without it, the portable version will not start — see the next question for how to make the portable version fully self-contained

## How can I make the Windows portable version fully self-contained (no WebView2 installed)?

If you want the portable version to run on machines that may not have the WebView2 Runtime installed, you can carry a **Fixed Version** WebView2 runtime alongside OneKeePass:

1. Download the **Fixed Version** WebView2 runtime from [Microsoft's WebView2 distribution page](https://learn.microsoft.com/en-us/microsoft-edge/webview2/concepts/distribution#details-about-the-fixed-version-runtime-distribution-mode) and extract it to a folder next to OneKeePass (for example `Webview2`)

2. Create a batch file (for example `OneKeePass-Portable.bat`) next to `OneKeePass.exe` that points OneKeePass to that runtime folder and starts the application:

```
@ECHO OFF
SET "WEBVIEW2_BROWSER_EXECUTABLE_FOLDER=%~dp0Webview2"
RUNAS /TRUSTLEVEL:0x20000 "%~dp0OneKeePass.exe"
```

3. Use the batch file to launch OneKeePass. The `WEBVIEW2_BROWSER_EXECUTABLE_FOLDER` environment variable makes OneKeePass use the bundled runtime instead of looking for a system-installed one, and the `RUNAS /TRUSTLEVEL` line ensures the application runs non-elevated as recommended by Microsoft for the fixed-version runtime

With this setup, everything OneKeePass needs travels with the folder and nothing is installed on the host system

**Note:** A fixed-version runtime does not update itself. You should replace the `Webview2` folder with a newer version periodically to receive WebView2 security updates

## Is OneKeePass available on Flathub?

Yes. From release 0.26.0 onwards, OneKeePass is published on [Flathub](https://flathub.org/apps/com.onekeepass.OneKeePass) for x86_64 and ARM64 (aarch64) machines. Install it from your software center, or with:

`flatpak install flathub com.onekeepass.OneKeePass`

The Flatpak runs in a sandbox, so a few things work differently from the deb, rpm and AppImage packages:

- **Browser integration** works from release 0.27.0 onwards with Firefox, Chrome and Brave installed on the system, from your distribution or from the browser vendor. A browser that is itself installed as a Flatpak cannot be registered automatically — see [The browser extension can't connect to OneKeePass on Linux](#the-browser-extension-cant-connect-to-onekeepass-on-linux-flatpaksnap-browser)
- **The SSH agent** is not available. Use the deb, rpm or AppImage package if you need it
- **Locking on suspend** is not available, because the sandbox has no permission to watch for the system going to sleep
- **Updates** come from Flathub, through your software center or `flatpak update`. **Help -> Check for Updates** shows that the installation is updated by its package manager

## How do I install OneKeePass on NixOS?

There is no Nix package or flake for OneKeePass. NixOS users can use either of these instead:

**Flathub (recommended).** Enable Flatpak in your NixOS configuration, then install OneKeePass from Flathub as described in [Is OneKeePass available on Flathub?](#is-onekeepass-available-on-flathub)

```nix
services.flatpak.enable = true;
```

```
flatpak remote-add --if-not-exists flathub https://dl.flathub.org/repo/flathub.flatpakrepo
flatpak install flathub com.onekeepass.OneKeePass
```

**AppImage.** NixOS does not have the usual system library locations, so the AppImage from the [releases](https://github.com/OneKeePass/desktop/releases) page has to be started with `appimage-run`. Users have reported that it also needs `libgpg-error` and `libcom_err` (from `e2fsprogs`). These can be added in your NixOS configuration:

```nix
programs.appimage = {
  enable = true;
  binfmt = true;
  package = pkgs.appimage-run.override {
    extraPkgs = pkgs: [ pkgs.libgpg-error pkgs.e2fsprogs ];
  };
};
```

Then start it with `appimage-run OneKeePass_x.y.z_amd64.AppImage`. With `binfmt = true` you can also run the AppImage directly after making it executable.

Use the AppImage if you need a feature the Flatpak does not have, such as the SSH agent.

## How do I check for new versions of OneKeePass?

OneKeePass automatically checks for new releases at startup. If a new version is available, a notification appears. You can also check manually at any time using **Help -> Check for Updates**.

## Does the Brave browser work with the OneKeePass browser extension?

Yes. The OneKeePass-Browser extension supports Brave in addition to Firefox and Chrome. Install the Chrome-compatible extension in Brave, then enable it in OneKeePass **Application Settings -> Browser Integration**.

## What is the "SSH Key" entry type?

**SSH Key** is a built-in entry type for storing an SSH private key (and its passphrase) securely inside your database. The private key can be entered directly or loaded from an attachment, and both OpenSSH keys and PuTTY `.ppk` keys are supported. The passphrase is stored in the **Private Key Passphrase** field.

Once a key is stored in an SSH Key entry, it can be served to SSH clients through the OneKeePass SSH agent (see below).

<details>
<summary>See the SSH Key entry here</summary>
<h1 align="center">
  <img src="../screenshots/SSH-Key-Entry-Type.jpg" alt=""  />
  <br>
</h1>
</details>

## How do I use my SSH keys with the OneKeePass SSH agent?

OneKeePass includes an SSH agent service that can serve the keys stored in your **SSH Key** entries to SSH clients (for example `ssh` and `git`). Enable it from **Application Settings -> SSH Agent**.

The agent supports two modes:

- **Agent Mode** — OneKeePass runs its own SSH agent and exposes a socket (macOS/Linux) or a named pipe (Windows). Point your SSH client at it by adding `IdentityAgent <path>` to `~/.ssh/config`, or by exporting `SSH_AUTH_SOCK=<path>` for git SSH signing.
- **Client Mode** — OneKeePass adds your keys to your existing system SSH agent instead of running its own. On Windows, both **OpenSSH** (agent pipe) and **Pageant** transports are supported.

To serve a key, open an SSH Key entry and use **Add to SSH Agent**. You can configure how long keys remain loaded (the **Agent Lifetime**), and a key can be marked to **Require Confirmation**, so OneKeePass prompts you to allow or reject each signing request. Keys that OneKeePass added are removed automatically when the database is locked or the service is stopped.

<details>
<summary>See the SSH Agent settings here</summary>
<h1 align="center">
  <img src="../screenshots/SSH-Agent-Settings.jpg" alt=""  />
  <br>
</h1>
</details>







