# KaiTerm for Android

**[Download KaiTerm](https://github.com/kaiterm-dev/KaiTerm/releases/latest)** from the release repository.

KaiTerm is a mobile connection manager for SSH, SFTP, FTP, and MySQL/MariaDB. The Android app uses Jetpack Compose for its interface, Termux for terminal rendering, and KaiTerm's built-in libssh2 client for SSH and SFTP. It supports Android 9 (API 28) and later.

SFTP and FTP open in a file-transfer view. FTP uses TLS when the server offers it.

## Install

Download the universal APK from [kaiterm.dev](https://kaiterm.dev/#download) or [GitHub releases](https://github.com/kaiterm-dev/KaiTerm/releases). Android will ask you to allow installs from the browser or file manager used to open the APK.

On first launch, KaiTerm opens its home screen. Add a connection from New connection, then select it to connect. Settings and saved connections remain on the device. Sign in under Account & Data to use encrypted cloud sync, or use local backup, restore, and CSV import instead.

## Build

[BUILD.md](https://github.com/kaiterm-dev/app-android/blob/master/BUILD.md) explains how to run, package, and test the app from source.

Debug and release builds keep Android screen-capture protection on. Pass `-Pkaiterm.screenshotBuild=true` to a debug build to turn it off.

## Features

### Connections and workspace

- Organize SSH, SFTP, FTP, and MySQL/MariaDB connections in searchable folders. Create saved clusters and reopen recent connections.
- Open local shells, remote SSH sessions, and database sessions. Use terminal selection, system clipboard integration, hardware keyboards, and the mobile terminal key bar.
- Use MySQL and MariaDB sessions with multiline input, history, cursor editing, `\G`, `delimiter`, `use`, `status`, warnings, and Ctrl+C interruption. `source` opens a document picker and `tee` selects an output log.
- Verify SSH host keys and FTPS certificates. Configure proxy jumps, reusable secrets, keepalives, host failover, port probing, and connection-specific settings.
- Browse, upload, download, rename, delete, and change permissions on SFTP and FTP files.

### Actions and automation

- Save local, SSH, and SQL Actions in folders. Use template variables and run actions from a connection or terminal.
- Run Actions before and after connecting.
- Run Fleet Runbooks against selected connections or folders and review each host's result.
- Run local and SOCKS SSH tunnels while the app is open.
- Use connection-scoped AI assistance with supported providers and review commands before running them.
- Hide commands typed by KaiTerm for Actions and AI from bash and zsh history by default. Change this in Terminal settings; the first command in a zsh session may still be recorded.

### Account and data

Sign in under Account & Data to sync your settings between devices. Local backup, restore, and CSV import work without an account.

## Security and privacy

- SSH, SFTP, FTP (FTPS), and MySQL over SSH check the server's host key or certificate. The host key checking setting is `ask`, `accept-new`, `strict`, or `off`.
- Secrets and the sync session are encrypted with a key kept in the Android Keystore. Cloud sync encrypts settings on the device before upload.
- The terminal screen is hidden from screenshots and the recent-apps view.

## License

KaiTerm for Android is free software under the [GNU General Public License version 3](https://github.com/kaiterm-dev/app-android/blob/master/LICENSE). Included components keep their own licenses, listed in the [third-party notices](https://github.com/kaiterm-dev/app-android/blob/master/THIRD-PARTY-NOTICES.md). The [KaiTerm name and logo](https://github.com/kaiterm-dev/app-desktop/blob/master/TRADEMARKS.md) are reserved.

Bug reports are welcome. See [Contributing](https://github.com/kaiterm-dev/app-desktop/blob/master/CONTRIBUTING.md) before opening an issue or reporting a vulnerability. The [changelog](CHANGELOG.md) lists what changed.

## Support

Questions and bug reports: [support@kaiterm.dev](mailto:support@kaiterm.dev).
