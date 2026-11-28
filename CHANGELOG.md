# Changelog

[简体中文](CHANGELOG.zh.md)

One section per version, titled `## [version]`, optionally followed by a date. Each section is written in English here and in Chinese in [CHANGELOG.zh.md](CHANGELOG.zh.md), in the same change; the release workflow (`.github/workflows/release.yml`) wants both. It takes this file’s section, as it is, for the GitHub release and the update manifest. The website’s Android changelog (`/changelog/android`) shows this file in English and Japanese and CHANGELOG.zh.md in Chinese; the app’s What’s new opens it, as the desktop’s does its own. Written in Markdown, for users.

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
