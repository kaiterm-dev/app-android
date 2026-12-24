# Changelog

## Unreleased

- **2026-12-24**:
  - License the app under the GNU General Public License version 3, and show it in About.
- **2026-12-22**:
  - Keep the local shell, running runbooks and the AI chat when the device is rotated, a keyboard is attached or the system switches between light and dark.
  - Close an SSH connection that finishes connecting after its tab, tunnel or file browser was already closed.
  - Record a downloaded cloud revision only after the settings are stored on the device, so a failed save can no longer lead to older settings replacing newer ones in the cloud.
  - Ask for the code shown in the browser to finish a passkey sign-in, so a passkey link sent to someone else cannot be used to sign in as them.
  - Update Activity Compose to 1.13.1 and OpenSSL to 3.5.10.
  - Stop saving the word null as the password, passphrase or private key of a connection whose field was left blank.
  - Report an action or runbook step that uses a missing secret as failed instead of closing the app.
  - Keep AI and runbook output capture working in long sessions, and send typed input to the server in order.
  - Wait for running transfers to stop before a file connection is closed or reconnected, and keep an existing remote file when an upload fails before it starts.
  - Close the file connection when leaving the file browser with the system back gesture.
  - Keep the database CA certificate empty when none is set, and keep long database results from ending the session.
  - Remove a failed or disconnected terminal when it is dismissed, so its notification goes away.
  - Stay on the Actions screen when saving fails, and finish uploading a saved change after leaving Settings.
  - Hide credentials inside URLs, Basic authorization headers and prefixed variable names from AI providers.

- **2026-12-10**:
  - Stop a multi-step action when one of its middle steps fails, and wait for its last command before reporting it finished.

- **2026-11-29**:
  - Show a plus after the first host when a connection has multiple hosts.

- **2026-11-25**:
  - Display terminal connection-close times as YYYY-MM-DD HH:mm:ss.

- **2026-11-10**:
  - Finish each swipe-typed terminal word before the next one, preserving its spacing instead of joining words together.

- **2026-10-30**:
  - Keep a hidden terminal status probe from adding an extra shell prompt.

- **2026-10-28**:
  - Keep output from post-connection actions visible while hiding KaiTerm's command wrapper and status marker.

- **2026-10-25**:
  - Avoid cloud sync conflicts caused by settings defaults added after the last sync.
  - Keep commands KaiTerm types for you (actions, AI assistant) out of the shell history on bash and zsh; the first one of a session may stay recorded on zsh.
  - Add a "Hide KaiTerm commands from shell history" terminal setting, on by default.
  - Replace the per-AI "Suppress commands from Bash history" setting with it.

- **2026-10-23**:
  - Document Android installation, development builds, tests, release APKs, and available features.
  - Keep Android screenshot protection enabled in normal and release builds while allowing the dedicated screenshot build to capture the app.

- **2026-10-20**:
  - Hide keyboard shortcut bindings from Android settings.
  - Show only the first host in the connection list when a connection has several comma-separated hosts, as an IP address in full or a name without its domain.
  - Make all connection, automation, tunnel, Runbook, host failover, and AI features available for every Android user.
  - Check for a newer KaiTerm release at launch and offer to download it, or skip that release.
  - Show the terminal tab bar only for clusters, so a single terminal opens without tabs and no longer lists other open terminals.
  - Use correct singular and plural wording in counts and messages.
  - Give every signed-in account access to encrypted cloud sync, including its passphrase and configuration download/upload controls.

- **2026-10-19**:
  - Keep mobile warning acknowledgements and remembered startup-action choices on this device so they cannot trigger cloud sync conflicts.
  - Serialize cloud sync checks and saves so Android cannot race its own sync operations.

- **2026-10-13**:
  - Ask for the local network permission on Android 17 and later so SSH, SFTP and FTP connections to hosts on your local network no longer time out.

- **2026-10-10**:
  - Show the Run card when an AI model writes its proposed command as JSON text instead of a tool call, as some Cloudflare Workers AI models do.
  - Add NVIDIA (Nemotron and other NVIDIA-hosted models) and Groq as AI providers.
  - Add Cloudflare Workers AI as an AI provider; it needs your Cloudflare account ID alongside the API token.

- **2026-10-08**:
  - Paste into the terminal from the long-press selection menu or Ctrl+Shift+V.
  - Use bracketed paste when the host asks for it.
  - Copy and paste from the SSH selection menu without crashing.
  - Press Back to clear a text selection before leaving the terminal.
  - Hide terminal contents from screenshots and the recent apps list.
  - Dismiss the Cloud Sync Conflict dialog to decide later; it returns the next time the app resumes.
  - Keep the connection editor draft when the screen rotates.
  - Let Back, volume and media keys work normally while the terminal is focused.
  - Stop showing the on-screen keyboard on every tap when a hardware keyboard is attached.
  - Keep a space you type after a path slash while still dropping a swipe suggestion's trailing space.
  - Ask for notification permission on Android 13 and later so the active terminals notification can appear.
  - Keep New cluster and connection editor entries, tabs and errors when the screen rotates.
  - Enlarge the terminal toolbar and transfer queue buttons to the standard touch size.
  - Announce "Show actions" for the long-press menus on connection, terminal, recent and file rows.

- **2026-10-05**:
  - Run Fleet Runbooks host by host with the desktop's engine (connect, run the action, close, then the next host after the stagger delay), showing the same Connection and action groups, and the Standard runbook limit and unresolved-host messages.
  - Run local (-L) and SOCKS (-D) tunnels from Settings > Tunnels while the app is open, with host key checks, a Start/Stop button and the endpoint shown; remote (-R) tunnels still run only on the desktop.
  - Show the desktop's Fleet Runbook messages (no hosts, host did not connect, earlier action failed) and status roll-up, from the shared library.
  - Use the shared library for host key verification, connection validation, command variables, runbook output cleanup and Standard limits, matching the desktop app's messages; remove unused code. Tunnels are saved so they sync but run in the desktop app.
  - Remove the Bitwarden and Keeper secret types and their provider fields.
  - FTP connections use explicit TLS (FTPS) when the server offers it, pinning the certificate fingerprint on first use, with an FTP "TLS (FTPS)" setting (use when offered, required, off).
  - SSH port forwards accept multiple connections.
  - Ask to trust a proxy-jump host's key before authenticating to it, like the destination's, and reject a changed one.
  - Honour the host key checking setting (ask, accept-new, strict, off) and show a replace prompt when a saved key changes, instead of refusing without a way forward; FTPS certificates are now pinned like SSH host keys instead of being accepted blindly, and an unencrypted FTP connection shows a warning.
  - Remove the X11 forwarding and unique SOCKS proxy settings, which have no effect on Android.
  - Run saved actions, startup actions and runbook steps through the shared action engine: each command waits for the prompt, checks its exit status, answers password prompts and stops at the first failure, with no leading space added to saved commands.
  - Use the shared AI chat session and the shared sync engine: AI output is redacted before it is sent, a refused sign-in refresh clears the saved session like the desktop app, a conflict reports whether the cloud or both sides changed, and a download no longer merges unsent settings into the cloud copy.
  - Send SSH keepalives (30 seconds by default, configurable) so idle sessions survive NAT, and use the synced keepalive, cipher, MAC, key exchange, address family and FTP TLS settings.
  - Let startup actions and runbook commands run as long as they need; they no longer fail after 30 seconds.
  - Refuse to download cloud settings with no secrets or commands, or to overwrite existing ones with such a document; keep this device's local-only settings across sync.
  - Apply the default settings to settings you haven't changed (for example the probe timeout), check secrets for unique slugs and PEM certificates when saving, redact AI context and saved memories, and allow anonymous FTP.

- **2026-10-03**:
  - Limit Standard workspaces to two saved tunnels and two Fleet Runbooks and one host per connection.
  - Keep only the first host when Standard restores a backup with multi-host connections.
  - Reject CSV imports that would exceed Standard workspace limits.
  - Require Pro for AI mode, startup automation, advanced proxy controls, and host probing.
  - Require an active Pro entitlement before saving a sync passphrase or using encrypted cloud sync.
  - Use matching chevron arrows for the terminal navigation keys.
  - Copy selected terminal text to the system clipboard.
  - Allow swipe typing in the terminal software keyboard.
  - Toggle swipe typing and keyboard suggestions from the first key in the SSH and database terminal key bar.
  - Keep uncommitted swipe text out of the terminal and preserve suggestion spacing and deletion.
  - Avoid inserting a suggestion's trailing space after a path slash.
  - Enable long-press text selection in the SSH terminal.

- **2026-10-02**:
  - Pause between cluster connections with the "Connections and commands stagger" setting.
  - Recognise `>` and `%` (and a bare `$`, `#`, `>` or `%`) as shell prompts and any line mentioning a password or passphrase followed by a colon as a password prompt in post-connection and remote actions.
  - Rename the "Connection stagger" setting to "Connections and commands stagger" and also use it as the pause between commands of an action.

- **2026-09-19**:
  - Keep pinned actions out of the mobile Fleetbook connection list.

- **2026-09-18**:
  - Stop saved actions at the first failed command, including startup and runbook actions.
  - Continue runbooks on remaining hosts after a host or action fails.
  - Group runbook results into collapsed Connection and action panels.
  - Use consistent passed, skipped, and failed colors in runbook results.
  - Expand individual hosts to show command output and failure details.
  - Keep captured action output visible after failures, timeouts, and cancellation.
  - Hide internal printf probes from terminal and runbook output.
  - Keep one shell prompt without extra blank lines after post-SSH password actions.
  - Keep automated password input invisible, matching manual password entry.
  - Wait for the shell prompt before starting the next remote action command.
  - Stop active runbooks from the runbook panel.
  - Keep results under the runbook that produced them.

- **2026-09-17**:
  - Show complete IP addresses and concise first-label hostnames in connection lists.

- **2026-09-16**:
  - Open Account & Data from the home sync control when sync reports an error.

- **2026-09-11**:
  - Connect to MySQL and MariaDB directly or through a saved SSH connection.
  - Configure verified TLS, trust-all TLS, CA certificate secrets, and connection timeouts.
  - Run SQL in terminal tabs and clusters with history, cursor editing, vertical results, custom delimiters, warnings, and query interruption.
  - Read SQL source files and save output logs through Android's document picker.
  - Keep pasted SQL queries ordered while earlier queries run.
  - Manage separate SSH and SQL actions and run pinned actions from Fleetbook.
  - Filter editor dropdowns by typing and customize the MySQL connection color.
  - Retain terminal scrollback on reconnect when enabled in Terminal settings.
  - Ignore unrelated keys at disconnected prompts and send periodic SSH and database keepalives.
  - Replace automatic reconnect with consistent Wait for key and Close immediately disconnect choices.
  - Hide fragmented and colorized command echoes before they enter the terminal or its transcript.

- **2026-09-04**:
  - Add `{host_rslv}` for actions that need the selected host as a resolved IP address.

- **2026-08-26**:
  - Add Text, Hidden, and password-prompt-only modes to each remote Action Library command.
  - Show a safe placeholder when an Action Library password is sent.

- **2026-08-25**:
  - Reload the latest saved connection settings before retrying a failed or disconnected terminal.
  - Return scrolled terminal output to the prompt when typing if Scroll on keystroke is enabled.
  - Download connections and plaintext credentials as an importable CSV file.

- **2026-08-20**:
  - Add an organized Action Library with folders, command details, and context-menu visibility controls.
  - Let Fleet Runbooks select saved remote actions for each fleet workflow.
  - Keep Runbooks before Tunnels in the Automation settings section.

- **2026-08-12**:
  - Match Electron's closed-terminal prompt and let Esc close a terminated terminal while keeping the floating close button available.
  - Require matching password and confirmation fields before exporting a backup.
  - Replace the C-c terminal key with one-shot Ctrl and Alt modifiers and group the direction keys as arrows.
  - Let startup actions be run and remembered until their selected action configuration changes.
  - Ask again about unsupported SSH options whenever the effective unsupported configuration changes.
  - Keep cluster terminal tabs below the Android status bar.
  - Replicate terminal keyboard and custom-key input across every live connection in a cluster.
  - Ask once per cluster before running startup actions across all of its connections.
  - Blend the cluster tab strip into the terminal panel and summarize failed cluster connections in one retry-or-close dialog.
  - Space cluster tabs apart, replicate selected terminal Actions, and close the full cluster from its floating close button.
  - Record opened clusters as recent items without recording their member connections.
  - Let clusters remain open in the background and restore their complete terminal workspace from Open terminals.
  - Exclude deleted connections and clusters from Recent.
  - Keep connection and cluster leave dialogs on the same predictable two-row action layout.
  - Support normal software-keyboard text input in SSH terminals.
  - Keep the terminal key toolbar immediately above the software keyboard.
  - Replace screen navigation zoom effects with an almost-instant fade.
  - Open clusters as tabbed terminal workspaces on phones and automatically show two terminals for split clusters when at least 700 dp of width is available.
  - Let terminal workspaces switch between tabs and a two-pane layout on wide screens while retaining every session when the window becomes narrow.
  - Add Local and Remote tabs to the SFTP/FTP screen, with a folder picker for browsing and transferring files anywhere on the device.
  - Support creating folders, and downloading, uploading, and deleting files with a long press, on both the local and remote side.
  - Show transfer progress in a queue panel and safely cancel active or queued uploads and downloads.
  - Add a "Connect and remember" option to the unsupported mobile SSH options prompt, alongside Connect and Cancel, so the same connection stops warning on future opens.
  - Move the terminal's floating close button to the bottom of its button stack, matching the SFTP/FTP screen's toolbar order.
  - Move Show connection type and Show connection host to the Appearance panel, after the Accent color setting, instead of the Connections panel.
  - Move Theme after Color mode in the Appearance panel.

- **2026-08-06**:
  - Require OK or Cancel before opening connections or runbooks that contain unsupported mobile SSH options.
  - Match Recent connection rows to Fleetbook protocol labels, icons, and configured colors.
  - Present SFTP and FTP directory entries as compact single-line listings.
  - Run the development emulator with the larger Pixel 9 Pro display dimensions used for mobile layout comparison.
  - Start the development build through its launcher activity instead of relying on Monkey event injection.
  - Make Upload Local always replace the cloud document, including when only the sync passphrase is being replaced.
  - Prevent simultaneous background and manual sync requests from disconnecting the device during session refresh.
  - Keep saved account details and the sync passphrase available after sync errors.
  - Apply portable SSH additional options and notify when unavailable options are ignored without blocking the connection.
  - Include one-shot, redacted terminal selections with AI messages and show the included character count.
  - Let approved AI commands run without a completion timeout and provide repeatable Ctrl+C abort controls until the shell returns.
  - Support active FTP directory transfers on IPv4 and IPv6 while keeping passive mode as the default when both modes are enabled.
  - Probe comma-separated hosts in parallel and connect to the first reachable host by configured priority for SSH, SFTP, FTP, and proxy jumps.
  - Add a global setting to show or hide hosts in Fleetbook, Recent, and Open terminals, capped at 15 characters when visible.
  - Run startup and context-menu actions as self-contained commands, stop at interactive prompts, capture hidden exit statuses, and identify the failed action and command.
  - Require a recorded common revision before automatic sync can download or upload existing cloud settings, leaving unrelated histories for explicit Download Cloud or Upload Local resolution.
  - Keep saved sync state through temporary account-server refresh failures.
  - Replace the cramped AI terminal split with a chat-first full-screen view that switches to a terminal-only view on demand.
  - Preserve the active AI conversation while switching views and place the return-to-chat icon in the floating terminal dock.
  - Keep AI chat scrolled to each newly added message, command proposal, or memory proposal.
  - Hide terminal capture controls, keep command output in the terminal instead of chat, and stop repeating approved commands.
  - Run approved AI commands without interactive input or pagers so they cannot become trapped in Less, More, or confirmation prompts.
  - Show remote discovery progress, block message entry until it finishes, and place Send inside the AI message field.
  - Use invisible terminal status probes for actions and runbooks.
  - Discover the remote environment automatically for AI sessions while keeping the discovery command and output hidden.
  - Offer to background non-persistent terminals from the floating close button while closing persistent or already terminated terminals directly.
  - Detect a clean remote shell exit and show the Enter-to-reconnect closed-terminal workflow.
  - Stop advertising unsupported SSH agent forwarding on Android, avoiding unusable remote auth-agent sockets while retaining the synced setting for desktop clients.
  - Add None, screen, and tmux connection persistence modes with a separate named remote session for every terminal.
  - Reattach persistent sessions after SSH reconnects and terminate only the matching remote session when its terminal is explicitly closed.
  - Disconnect and remove local tmux or screen terminals when they are backgrounded, leaving persistence to the remote session.
  - Place connection persistence below Proxy jump and isolate each tmux terminal on its own server socket.
  - Start tmux and screen as direct SSH remote commands instead of typing them into an interactive login shell.
  - Add optional action folders, group terminal actions by folder, and rename right-click action settings to context menu.

- **2026-08-03**:
  - Point Account & Data sync at the new api.kaiterm.dev endpoint.
  - Keep Save, Download Cloud, and Upload Local visible beside one sync passphrase field; Save stores the passphrase and attempts a normal sync, while manual upload and download become available only after saving and always use the stored passphrase.
  - Attach Save to the sync passphrase field, update the home sync indicator immediately, and keep encryption and cloud checks responsive behind a clear loading screen.
  - Preserve the saved sync passphrase when an expired account session is cleared during app startup.
  - Share live sync state between Account & Data and the home screen so saving a passphrase or downloading cloud settings updates the main sync indicator immediately.
  - Apply downloaded cloud settings without recreating the activity or returning to a frozen loading screen, omit failed and closed connections from Open terminals, and allow an open connection to be closed from its long-press menu.
  - Remove the unused commonTest source set.
  - Keep terminated terminals open for Enter-to-reconnect and make the floating X close them directly without a background prompt.

- **2026-07-30**:
  - Remove the deprecated alternate mobile terminal transport and its settings, runtime stubs, imports, and build module.

- **2026-07-30**:
  - Refuse to run on devices reporting an unlocked bootloader, showing a clear explanation instead.
  - Move Account & Data, Connection, Cluster, and Settings error messages to the top of their screens so they are visible without scrolling.
  - Allow Ollama configurations to be edited and synced on mobile while clearly marking them as unavailable for mobile AI sessions.
  - Align automatic sync to five-minute polling and immediately prompt to download or upload when a revision conflict is detected.
  - Label retained passwords, private keys, passphrases, and AI API keys as saved without redundant blank-field instructions.
  - Keep exported backup settings readable while requiring a password and encrypting every password, private key, passphrase, and API key field.
  - Allow Android system backups only when client-side encryption is available.
  - Place Runbooks, Settings, and status-aware Sync now controls together in one inline home-page action row, with unconfigured sync opening Account & Data.
  - Place New connection and New cluster between Fleetbook and the home-page action row.

- **2026-07-29**:
  - Update mobile runbooks to use the global connection stagger and one ordered staged output list.
  - Show mobile runbook passed, skipped, and failed counters with stage-time skipped marking.
  - Capture per-host command output with separate hidden exit-code status probes.
  - Send mobile runbook commands with a leading space to suppress shell history on compatible systems.
  - Render mobile runbook output with desktop-matched ANSI SGR color rendering, shell-prompt trimming, and result colors.
  - Remove redundant right-side status labels from mobile runbook output.
  - Encrypt restored backup secrets, connection credentials, and AI keys with an app-generated Android Keystore key.
  - Retain Bitwarden and Keeper identities on mobile for later support.
  - Resolve desktop-compatible SSH-agent identities through libssh2 agent authentication when an agent socket is available.
  - Open mobile SSH sessions through the shared Kotlin Multiplatform libssh2 core with saved credentials and effective SSH options.
  - Support internal libssh2 proxy jumps with saved jump-host credentials, direct-tcpip bridging, desktop-resolved proxy hosts, and clear diagnostics.
  - Add a searchable folder/name/host ordered proxy-jump picker.
  - Map supported OpenSSH additional options, host-key settings, known-hosts settings, and agent-forwarding flags to libssh2.
  - Preserve escaped-newline OpenSSH private key envelopes for libssh2 import.
  - Remember trusted host fingerprints by host and port.
  - Browse SFTP directories on the authenticated libssh2 session with the same trust, credential, option, and proxy-jump handling as SSH.
  - Browse FTP directories with saved login credentials.
  - Keep home screen content opaque while returning from terminal routes.
  - Render remote terminals through a direct Termux TerminalEmulator bridge with no local placeholder process.
  - Show a desktop-style remote-exit banner with Enter-to-reconnect and movable compact floating close controls.
  - Give SFTP and FTP movable compact floating refresh and close controls.
  - Ignore late writes and resizes after a remote shell exits.
  - Add a compact terminal accessory row with navigation keys, Ctrl-C, Home, and End.
  - Add secret-safe ADB diagnostics for connection resolution, TCP preflight, libssh2 setup, authentication, terminal startup, and transfer sessions.
  - Convert between local and portable secret formats only at backup and sync boundaries.
  - Let local restore complete without requiring a Pro account or sync passphrase.
  - Check for cloud changes on open, resume, network return, and every few minutes.
  - Download newer cloud settings when the device is clean.
  - Upload changed settings after saves and skip unchanged uploads.
  - Report mobile cloud-sync conflicts before overwriting another device.
  - Align mobile sync passphrase actions with desktop labels, grouping, and explicit upload behavior.
  - Complete local restores even if the user leaves the screen.
  - Verify restored documents and report restored connection and cluster counts.
  - Refresh Fleetbook and settings immediately after restore, download, CSV import, or any local document save.
  - Show Fleetbook workspace counts without a duplicate footer counter.
  - Add compact create actions, a larger Fleetbook entry, and a home Runbooks entry.
  - Distinguish mobile Runbooks, Fleetbook, protocol, and settings icons across navigation menus.
  - Add a read-only mobile runbook runner for saved remote fleet workflows.
  - Prompt before skipping desktop-only local runbook steps on mobile.
  - Open one hidden reusable runbook SSH session per target before running remote steps.
  - Run mobile runbook steps through the shared remote-action executor without terminal startup actions.
  - Pre-build compact desktop-style collapsible Connection and action stages with every host row.
  - Preserve skipped hosts in following mobile runbook stages.
  - Stop the mobile runbook on connection or step failure when fail-on-single-error is enabled.
  - Show per-host mobile runbook output in nested expanded rows and close sessions after execution.
  - Keep runbook sessions out of Open terminals.
  - Add quick recent-connection launch and long-press connection actions in Fleetbook and recents.
  - Add a top-bar local terminal shortcut on the home screen instead of a static empty message.
  - Apply the saved accent color to the mobile theme, Fleetbook card, Fleetbook rows, settings entry, local-terminal shortcut, controls, chips, and focused inputs.
  - Keep local feature creation unrestricted by Pro limits during viability testing.
  - Align settings controls and automation editing with desktop through editable secrets and all eight secret types.
  - Add multi-select action platforms, collapsed-by-default automation panels, and selectable ordered startup actions.
  - Label desktop-only before-connection actions and run mobile after-connection execution through the saved startup action policy.
  - Add one filterable combined runbook host and folder selector that shows folder names beside hosts.
  - Add refreshable AI model dropdowns with Ollama marked desktop-only on mobile.
  - Add a compact Open with AI configuration chooser for saved OpenAI, Grok, or Gemini configurations.
  - Add a draggable resizable top-terminal and bottom-AI split view without a panel close button.
  - Require approval for mobile AI command proposals.
  - Return captured command output to the mobile AI conversation.
  - Support optional leading-space command execution when AI history suppression is enabled.
  - Add mobile AI command abort via Ctrl-C.
  - Support approved connection memories on mobile.
  - Let mobile remote actions continue when the terminal is waiting at password, passphrase, or yes/no prompts without sending exit-code probes into them.
  - Suppress hidden mobile remote-action and AI status probes from compatible shell history.
  - Move mobile sync repository logic, account API, crypto helpers, backup transfer, stable hashing, secure sync store, settings schema/default document, CSV import parsing, workspace change signaling, sync UI state, remote-action planning, variable expansion, and prompt detection into the shared Kotlin Multiplatform module.
  - Align mobile Account & Data wording with desktop, remove the retained cloud document details card, and clear stale saved sign-ins when refresh tokens are expired or revoked.
  - Keep the mobile Account & Data email field read-only after a verification code is sent, with only code entry and a cancel action until the user verifies or restarts the email step.
  - Split the Android app into `app-android` and load shared mobile Kotlin Multiplatform and native transport libraries from the sibling `app-shared-mobile` project.

- **2026-07-26**:
  - Add KaiTerm account sign-in by email code, passkey, or recovery code.
  - Add Electron-compatible encrypted sync with conflict-safe mobile field merging and a desktop-compatible default document created on first launch.
  - Add encrypted or plaintext backup export and restore.
  - Add CSV connection import and template download.
  - Add complete desktop-compatible connection and cluster editors with phone-sized sections plus connection and folder selection.
  - Add a searchable, folder-aware Fleetbook with live connections and clusters, SSH opening, create, edit, clone, and delete actions.
  - Automatically persist mobile preferences.
  - Add functional Appearance, Terminal, Connections, Secrets, SSH, SFTP, FTP, Actions, Tunnels, Runbooks, AI, Variables, and About panels aligned with desktop settings.
  - Include desktop font and theme resources, visual color pickers, compact automation dropdowns, project metadata, and bundled license notices.
  - Use full-row phone touch targets.
  - Keep KaiTerm branding consistent across the launcher, system splash, loading screen, and mobile header.
