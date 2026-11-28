# Changelog

One section per version, titled `## [version]`, optionally followed by a date, in English and in Markdown, for users. The release workflow (`.github/workflows/release.yml`) takes the section with the tag’s version, as it is, for the update notice in the copy from shellrs.com and for the GitHub release.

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
