# Changelog

[简体中文](CHANGELOG.zh.md)

One section per version, titled `## [version]`, optionally followed by a date. Each section is written in English here and in Chinese in [CHANGELOG.zh.md](CHANGELOG.zh.md), in the same change; the release workflow (`.github/workflows/release.yml`) wants both. It takes this file’s section, as it is, for the GitHub release and the update manifest. The website’s Android changelog (`/changelog/android`) shows this file in English and Japanese and CHANGELOG.zh.md in Chinese; the app’s What’s new opens it, as the desktop’s does its own. Written in Markdown, for users.

## [1.2.0]

ShellRS now has a look of its own, the same on phones and tablets.

### Improved

- A new interface throughout, light and dark; its colors no longer follow the wallpaper.
- On phones, the tools beside the terminal (Files, the AI assistant, Docker and more) come up from below it; drag up to fill the screen. When commands wait for your approval, Tools shows how many.
- On tablets, the sidebar folds to a strip of icons, and a host’s details open beside the list, to be edited right there.
- File details, transfers, processes, containers and other pages open in place; going back returns you to where you were.
- In Files, tapping a file shows its details first, to preview or download it from there.
- In Status, tapping a ring flips them all. Charts always show the last 3 minutes.
- In forms, what is wrong is said right under the field, and leaving with unsaved changes asks first.
- The keyboard comes up as a terminal connects, and as you go to one already open, without a tap on the screen first.
- The keyboard is in English in terminals. Switch to another language there, and it stays. This takes a keyboard that supports it, such as Gboard.
- The cursor in terminals blinks, as on your computer, and stays lit while you type.

### Fixed

- The icons of Debian and some other systems are no longer distorted.
- On a phone held sideways, opening the keyboard no longer squeezes the terminal out of view.
- Leaving a terminal puts the keyboard away with it, instead of leaving it over the list and the tab bar.
- After swiping to delete, Cancel no longer asks again.
- The layout follows at once when the system’s display size changes.

## [1.1.0]

The first stable release of ShellRS for Android.

### Added

- More tools beside the terminal, as on your computer: snippets, command history, tmux, Docker, services, processes, connections, a system monitor and GPU/NPU. On a phone, open them from Tools at the top of the terminal; on a tablet, from the sidebar to its right.
- Settings › Sidebar tools shows or hides them. Hold and drag one to change the order. GPU/NPU is off until you turn it on.
- Tapping a host that already has a terminal open asks whether to go to it or open a new one.
- Two options set for a host in the desktop app now work here too, once synced: “Encoding”, for SFTP file names in GBK, Big5, Shift_JIS or EUC-JP, and “Allow old algorithms”, for old servers.

### Improved

- Holding an item in a list opens its menu at your finger, no longer always at the left.
- Disconnect and Close in a terminal’s menu are now one: Disconnect ends the connection and takes the terminal off the list. A terminal whose connection dropped stays there, to reconnect or close.

### Fixed

- In Terminals, a host’s icon changes to its system’s logo as soon as it first connects, without restarting the app.
- Saved passwords now work on bastion hosts that accept them only through keyboard-interactive login.
- Huawei VRP and other network devices whose host key signature was rejected now connect.
- On tablets, Status no longer leaves a gap after the first host when there is no ad to show.

## [1.0.0-beta.3]

### Fixed

- On Xiaomi phones (MIUI, HyperOS), updating the copy from shellrs.com stopped at once at “The installation was cancelled”, with nothing shown: the update now opens in the system’s installer. From 1.0.0-beta.2 or earlier on a Xiaomi phone, install this version by hand once, from shellrs.com.

### Improved

- The notice of a new version no longer lists what changed: What’s new opens the Android changelog on shellrs.com. When an installation is cancelled, the app says how to install it again, without downloading it again.

## [1.0.0-beta.2]

### Added

- Ads keep ShellRS free, as on iPhone: a banner under Recent in Hosts and an ad card in Terminals; on tablets, ad cards in Hosts, in Status and on the start page. Never over a terminal, its files, the forms or the settings. Where the law asks for it (the EEA, the UK and others), Google asks for your consent first. The ads never use your advertising ID.

## [1.0.0-beta.1]

The first beta of ShellRS for Android, built on the same core as ShellRS on your computer and on iPhone.

### Added

- Hosts: groups, search, recent connections, and a test connection in the host form. SSH with a password, a key or keyboard-interactive login, through a jump host or a SOCKS5 or HTTP proxy; Telnet.
- Terminals: several at once, kept connected in the background, with a row of extra keys (Esc, Ctrl, Tab, arrows) above the keyboard. A dropped terminal reconnects with Enter.
- Files over SFTP on the terminal’s connection: browse, upload, download, rename and delete, and view text and images. Transfers stopped by a dropped connection go on when the terminal is back.
- Status: CPU, memory, disks, network, load, processes and services of your hosts.
- Cloud sync with ShellRS on your other devices, over WebDAV or S3. A device joins by scanning or pasting the setup code another one shows.
- AI assistant beside the terminal: ask about the host, and it reads the terminal, runs commands on a channel of its own and reads files, asking first as you choose. Markdown answers, conversation history, and a choice of model services (OpenAI, Anthropic and compatible ones, or one on your own network).
- Tablets and foldables: a sidebar, with the terminal’s files or the AI assistant beside it.
- This copy from shellrs.com updates itself: it checks dl.shellrs.com, and installs a new version once you agree.
