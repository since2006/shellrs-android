<p align="center">
  <img src="docs/logo.svg" width="96" alt="ShellRS">
</p>

<h1 align="center">ShellRS for Android</h1>

<p align="center">
  免费开源的安卓手机、平板和折叠屏 SSH 客户端：主机管理、终端、SFTP 文件、服务器实时状态、终端旁的 AI 助手，以及和电脑上的 ShellRS 端到端加密同步。
</p>

<p align="center">
  <a href="#许可证"><img src="https://img.shields.io/badge/license-MIT-blue" alt="License: MIT"></a>
  <img src="https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84?logo=android&logoColor=white" alt="Platform: Android 8.0+">
  <img src="https://img.shields.io/badge/kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin, Jetpack Compose">
  <img src="https://img.shields.io/badge/core-Rust-orange" alt="Core: Rust">
  <a href="https://github.com/sponsors/since2006"><img src="https://img.shields.io/badge/Sponsor-EA4AAA?logo=githubsponsors&logoColor=white" alt="Sponsor on GitHub"></a>
  <a href="https://linux.do"><img src="https://img.shields.io/badge/LINUX-DO-FFB003.svg?logo=data:image/svg%2bxml;base64,DQo8c3ZnIHhtbG5zPSJodHRwOi8vd3d3LnczLm9yZy8yMDAwL3N2ZyIgd2lkdGg9IjEwMCIgaGVpZ2h0PSIxMDAiPjxwYXRoIGQ9Ik00Ni44Mi0uMDU1aDYuMjVxMjMuOTY5IDIuMDYyIDM4IDIxLjQyNmM1LjI1OCA3LjY3NiA4LjIxNSAxNi4xNTYgOC44NzUgMjUuNDV2Ni4yNXEtMi4wNjQgMjMuOTY4LTIxLjQzIDM4LTExLjUxMiA3Ljg4NS0yNS40NDUgOC44NzRoLTYuMjVxLTIzLjk3LTIuMDY0LTM4LjAwNC0yMS40M1EuOTcxIDY3LjA1Ni0uMDU0IDUzLjE4di02LjQ3M0MxLjM2MiAzMC43ODEgOC41MDMgMTguMTQ4IDIxLjM3IDguODE3IDI5LjA0NyAzLjU2MiAzNy41MjcuNjA0IDQ2LjgyMS0uMDU2IiBzdHlsZT0ic3Ryb2tlOm5vbmU7ZmlsbC1ydWxlOmV2ZW5vZGQ7ZmlsbDojZWNlY2VjO2ZpbGwtb3BhY2l0eToxIi8+PHBhdGggZD0iTTQ3LjI2NiAyLjk1N3EyMi41My0uNjUgMzcuNzc3IDE1LjczOGE0OS43IDQ5LjcgMCAwIDEgNi44NjcgMTAuMTU3cS00MS45NjQuMjIyLTgzLjkzIDAgOS43NS0xOC42MTYgMzAuMDI0LTI0LjM4N2E2MSA2MSAwIDAgMSA5LjI2Mi0xLjUwOCIgc3R5bGU9InN0cm9rZTpub25lO2ZpbGwtcnVsZTpldmVub2RkO2ZpbGw6IzE5MTkxOTtmaWxsLW9wYWNpdHk6MSIvPjxwYXRoIGQ9Ik03Ljk4IDcwLjkyNmMyNy45NzctLjAzNSA1NS45NTQgMCA4My45My4xMTNRODMuNDI2IDg3LjQ3MyA2Ni4xMyA5NC4wODZxLTE4LjgxIDYuNTQ0LTM2LjgzMi0xLjg5OC0xNC4yMDMtNy4wOS0yMS4zMTctMjEuMjYyIiBzdHlsZT0ic3Ryb2tlOm5vbmU7ZmlsbC1ydWxlOmV2ZW5vZGQ7ZmlsbDojZjlhZjAwO2ZpbGwtb3BhY2l0eToxIi8+PC9zdmc+" alt="LINUX DO"></a>
</p>

<p align="center"><a href="README.md">English</a> | <b>简体中文</b></p>

<p align="center">
  <img src="docs/screenshots/tablet-status.png" alt="安卓平板上的 ShellRS：左侧是侧栏菜单，右侧是「状态」页，十二台服务器排成网格，每台有 CPU、内存、磁盘圆环和网速、负载">
</p>

## 简介

ShellRS for Android 是跨平台 SSH 客户端 [ShellRS](https://github.com/since2006/shell-rs) 的安卓版。连接、主机库、同步和 AI 助手都在和电脑版相同的 Rust 核心里（shell-rs 的 `crates/shellrs-mobile`，经 UniFFI 生成 Kotlin 接口），和电脑版、iPhone 版共用同一套逻辑和数据格式。界面用 Jetpack Compose，终端模拟用 [Termux](https://github.com/termux/termux-app) 的 terminal-emulator 和 terminal-view。

主机、分组和凭据保存在本地的 SQLite 数据库里。密码、私钥口令和私钥用 Android 密钥库（Keystore）里的密钥加密保存，数据库里没有任何秘密。开启同步后，它们经你自己选的存储端到端加密地同步到其他设备。

全部功能免费，App 里有少量广告。

每个版本的变化见[安卓版更新日志](https://shellrs.com/zh/changelog/android)。

## 功能

**主机管理**

- 分组可以任意嵌套，支持搜索和排序，最近连接的主机列在最上面。
- 连接时自动识别远程系统，用对应的图标和颜色显示（各 Linux 发行版、BSD、macOS、Windows）。
- 登录方式：密码、已保存的凭据（密码或私钥）、键盘交互式问答，或不用密码。
- 可以直连，也可以经 SSH 跳板机、HTTP 或 SOCKS5 代理连接，终端、SFTP 和状态页都走同一条路线。
- 「测试连接」用表单里填的内容登录一次，不保存主机，失败时说明原因。
- Telnet 主机和用代理命令的主机也能在这里保存、同步，目前只有电脑版能连接它们。

**服务器状态**

- 在主机里打开「在状态页面中显示」，就能实时看到它的 CPU、内存、磁盘、网络和负载。手机上每台服务器一张卡片，平板上卡片排成网格。
- 点卡片看详情：CPU、内存和交换区、各网卡和 TCP 连接、磁盘、失败的 systemd 服务，以及按 CPU 或内存排序的进程。
- 服务器上什么都不用装：经 SSH 跑一条只读的 shell 命令。只支持 Linux 主机。只在你看状态页时才连接，App 进入后台就断开。

**终端**

- 完整的终端模拟：vim、htop 等全屏程序都能正常使用。
- 可以同时开多个终端，在「终端」页切换，每个都显示实时延迟；进入后台也保持连接，通知里可以一键全部断开。
- 键盘上方一排手机键盘没有的键：esc、ctrl、tab、`~ | / -`、方向键和 F1 到 F10。
- 连接断开时显示原因：按 Enter 重连、按 Space 关闭，也可以点按钮。
- 字号 10 到 28 可调。

**文件（SFTP）**

- 直接用终端自己的连接打开，不用再登录一次，跳板机后面的主机也方便。
- 浏览、新建文件夹、重命名、删除。点文件看详情：大小、修改时间、权限和所有者。
- 用系统的文件选择器选文件上传。下载的文件按主机和服务器上的完整路径存放，在系统的「文件」App 里也能看到（在 ShellRS 下）。
- 文本和图片在 App 里直接看，其他文件交给能打开它的 App。
- 传输按批次排队。连接断开而中断的那一批，终端重连后自动接着传。

**终端旁的工具**

- 电脑版侧栏里的工具：命令片段、历史命令、tmux、Docker、系统服务、进程管理、网络连接、系统监控和 GPU/NPU（NVIDIA 和华为昇腾）。手机上点终端顶部的「工具」，从终端下面拉起来，平板上在终端右侧的侧栏里。
- 在「设置 › 侧栏功能」里选择显示哪些、按什么顺序排列。

**AI 助手**

- 在终端旁边：手机上从终端下面拉起来，平板上在终端右边。问这台主机的事，它能读终端，在同一个连接上另开通道执行命令，经 SFTP 读文件。
- 先问不问由你选：每条命令都问、只问危险的，或者都不问。命令也可以插入终端，由你自己执行。
- 回答用 Markdown 显示，代码可以复制。对话保存在本机，每个对话可以单独选模型和批准方式。
- 用你自己的模型服务：OpenAI、Anthropic，或兼容它们的服务（DeepSeek、你网络里的 Ollama 等）。模型服务会同步到你的其他设备，API Key 存在钥匙串里。
- 默认关闭，在「设置 › AI 助手」里打开。

**云同步**

- 和 macOS、Windows、Linux 上的 ShellRS，iPhone、iPad 以及你的其他安卓设备端到端加密同步，经你自己的 WebDAV 服务器（Nextcloud、群晖 NAS 等）或 S3 存储桶（AWS S3、Cloudflare R2、MinIO、阿里云 OSS、腾讯云 COS 等）。
- 数据离开设备前就已加密，服务器上只有密文，只有知道同步密码的设备能解开。
- 用配置码加入：扫描另一台设备显示的二维码（或粘贴配置码），再输入同步密码即可。

**平板与折叠屏**

- 宽窗口左边是侧栏菜单（状态、主机、终端、凭据、设置），右边是选中的页面，侧栏可以收成一排图标；主机详情在主机列表旁边，直接在那里编辑。窄一些的窗口用标签栏。
- 终端旁边可以放它的文件或 AI 助手。
- 折叠、展开和调整窗口大小时，会话、当前页面和没填完的表单都保留。

**安全与隐私**

- 秘密用 Android 密钥库里的密钥加密，只存在本机。App 不进系统备份和设备迁移，秘密只经 ShellRS 自己的加密同步在设备间传递。
- 不跟踪：从不读取广告 ID。法律要求的地区（欧洲经济区、英国等）会先弹出 Google 的同意书。
- ShellRS 不发送任何使用统计。

**免费与广告**

- 全部功能免费，靠广告支持开发：手机上「主机」页有一条横幅；「终端」页，以及宽窗口的开始页、「主机」和「状态」页，各有一条原生广告。终端、文件、表单和设置里都没有广告。
- 从本仓库编出的包只会显示 Google 的测试广告；加 `-Pshellrs.noAds=true` 编出没有广告的包。

**更新**

- 从官网和 GitHub 下载的版本会自己更新：它检查 dl.shellrs.com，签名过的更新清单由核心校验，你同意后安装新版本。Google Play 版由 Google Play 负责更新。

## 截图

<p align="center">
  <img src="docs/screenshots/phone-hosts.png" width="30%" alt="手机「主机」页：最近连接，下面是「生产环境」分组和其中的主机">&nbsp;
  <img src="docs/screenshots/phone-status.png" width="30%" alt="手机「状态」页：每台服务器一张卡片，有 CPU、内存、磁盘圆环和网速、负载">&nbsp;
  <img src="docs/screenshots/phone-terminal.png" width="30%" alt="手机终端：彩色的 git log、部署检查和目录列表，下面是附加键和键盘"><br>
  <em>手机：分组的主机、实时的服务器状态、带附加键的终端</em>
</p>

<p align="center">
  <img src="docs/screenshots/tablet-assistant.png" alt="平板：左边是终端，右边是 AI 助手，它在主机上跑了两条 grep 查日志，用 Markdown 回答支付回调还失不失败，附一条可以复制的命令"><br>
  <em>平板：AI 助手在终端旁边，在主机上执行命令来回答</em>
</p>

<p align="center">
  <img src="docs/screenshots/tablet-terminal.png" alt="平板：侧栏菜单选中「终端」，终端里是 git log、部署检查和 compose.yaml，旁边是同一台主机的 SFTP 文件"><br>
  <em>平板：终端在侧栏菜单旁边，文件在终端旁边</em>
</p>

## 下载

从 [Google Play](https://play.google.com/store/apps/details?id=com.shellrs.android) 安装 ShellRS，或从 [GitHub Releases](https://github.com/since2006/shellrs-android/releases) 下载 APK。直接安装的 APK 会自行检查更新。两个版本均需要 Android 8.0 或更高版本的 64 位设备。

macOS、Windows 和 Linux 版在 [shellrs.com/download](https://shellrs.com/zh/download) 下载，[iOS 版](https://github.com/since2006/shellrs-ios)支持 iPhone 和 iPad。

## 快速上手

1. 在「主机」页点 +，填写地址、端口、用户和登录方式。密码会存进钥匙串。
2. 点一台主机打开终端。第一次连接时要确认主机密钥。
3. 在终端里点文件夹按钮，经 SFTP 浏览这台主机的文件；点星光按钮，问 AI 助手。
4. 想在状态页看一台服务器，编辑主机，打开「在状态页面中显示」。
5. 电脑上已经在用 ShellRS？在电脑上的「设置 › 云同步」里点「显示配置码…」，然后在这里打开「设置 › 云同步 › 配置码」，扫描配置码并输入同步密码。

## 从源码构建

需要 Android SDK（compileSdk 37）和 NDK r28 以上、运行 Gradle 的 JDK 17 以上（Android Studio 自带的 JBR 也行），以及 [rustup](https://rustup.rs)。

```sh
git clone https://github.com/since2006/shell-rs.git
git clone https://github.com/since2006/shellrs-android.git
cargo install cargo-ndk
(cd shell-rs && rustup target add aarch64-linux-android x86_64-linux-android)
cd shellrs-android
scripts/build-core.sh
./gradlew :app:installDirectDebug
```

`scripts/build-core.sh` 用 `../shell-rs`（或 `SHELLRS_DIR` 指定的目录）编出 Rust 核心放进 `core/`，检出的提交和 `core/core-revision` 不一致时会提醒。有两个渠道：`direct` 是官网和 GitHub 下载的版本，会自己更新；`play` 是 Google Play 版。

运行单元测试（在 JVM 上用真的核心）：

```sh
./gradlew :terminal:testDebugUnitTest :app:testPlayDebugUnitTest :app:testDirectDebugUnitTest
```

连真实 SSH 服务器的测试、发布流程和代码约定见[开发说明](docs/DEVELOPMENT.md)。

## 文档

- [开发说明](docs/DEVELOPMENT.md)：构建、测试、发布、代码在哪里以及约定
- 电脑版的[用户手册](https://github.com/since2006/shell-rs/blob/main/docs/manual.zh.md)详细介绍了云同步和配置码

## 安卓版暂时没有的功能

和电脑版相比，安卓版暂时还没有：

- 端口转发
- Telnet 连接和代理命令
- 电脑版侧栏里的 Kubernetes
- 终端里的 ZMODEM（`rz` / `sz`）
- 让 AI 助手的命令在终端里执行（目前在单独的通道里执行）
- 付费去除广告

## 参与贡献

欢迎在 [GitHub](https://github.com/since2006/shellrs-android/issues) 提交 Issue 和 Pull Request。代码约定见[开发说明](docs/DEVELOPMENT.md)。提交前请确认上面的测试全部通过。核心需要的改动先提交到 [shell-rs](https://github.com/since2006/shell-rs) 的 `crates/shellrs-mobile`。

## 支持 ShellRS

如果 ShellRS 对你有帮助，欢迎通过 [GitHub Sponsors 赞助开发](https://github.com/sponsors/since2006)。你的支持将帮助项目持续维护、修复问题和开发新功能。感谢你支持 ShellRS！

## 致谢

- [Termux](https://github.com/termux/termux-app) 的 terminal-emulator 和 terminal-view：终端模拟（Apache-2.0）
- [russh](https://github.com/Eugeny/russh) 和 [russh-sftp](https://github.com/AspectUnk/russh-sftp)（经 shell-rs 核心）：SSH 与 SFTP 协议
- [UniFFI](https://github.com/mozilla/uniffi-rs)：Rust 核心的 Kotlin 接口
- [multiplatform-markdown-renderer](https://github.com/mikepenz/multiplatform-markdown-renderer)：显示 AI 助手的回答
- [ZXing](https://github.com/zxing/zxing) 和 CameraX：扫描配置码
- [Simple Icons](https://simpleicons.org)：主机上的系统图标（CC0）

## 许可证

ShellRS for Android 以 [MIT 许可证](LICENSE)发布，App 链接的 shell-rs 核心 crate（`shellrs-mobile`、`shellrs-ssh`、`shellrs-hosts`、`shellrs-sync`、`shellrs-assistant`）同样是 MIT。[`terminal/`](terminal) 里的 Termux 终端副本仍按 Apache License 2.0 发布（[`terminal/LICENSE`](terminal/LICENSE)）。其他第三方开源组件列在 [`app/src/main/assets/licenses.json`](app/src/main/assets/licenses.json)，Gradle 依赖由 AboutLibraries 插件在构建时列出。Google Mobile Ads 和 User Messaging Platform SDK 按 Google 的条款使用，不在 MIT 许可之内。
