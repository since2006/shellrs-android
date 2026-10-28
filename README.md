# ShellRS for Android

ShellRS 的 Android 手机版：SSH 主机管理和终端。连接、主机库、同步都在 Rust 核心里（[shell-rs](https://github.com/since2006/shell-rs) 的 `crates/shellrs-mobile`，经 UniFFI 生成 Kotlin 接口），和电脑版、iOS 版共用同一套逻辑和数据格式；终端模拟用 [Termux](https://github.com/termux/termux-app) 的 terminal-emulator 和 terminal-view（Apache-2.0，副本在 `terminal/`）。

最低 Android 8.0（API 26），applicationId `com.shellrs.android`（AndroidKeyStore 里的密钥跟它绑定，发布后不能改）。

## 构建

要有 Android SDK（compileSdk 37）和 NDK r28 以上、运行 Gradle 的 JDK 17 以上（Android Studio 自带的 JBR 也行），以及 shell-rs 那边的 Rust 工具链，外加：

```sh
cargo install cargo-ndk
rustup target add aarch64-linux-android x86_64-linux-android
```

1. 把 shell-rs 检出在本仓库旁边（`../shell-rs`），或用 `SHELLRS_DIR` 指过去。
2. 编核心：`scripts/build-core.sh`。它跑 shell-rs 的 `scripts/build-android.sh`，把 `jniLibs`（arm64-v8a、x86_64）和生成的 Kotlin 接口拷进 `core/src/main`，再拷一份本机的调试库到 `core/host`（JVM 单元测试用），这些都不进库。NDK 默认用 SDK 里最新的，另装的用 `ANDROID_NDK_HOME` 指过去。检出的提交和 `core/core-revision` 不同、或 crates 有没提交的改动时会提醒。
3. 用 Android Studio 打开，或命令行：

```sh
./gradlew :app:installDebug      # 装到连着的设备或模拟器
./gradlew :app:assembleRelease   # 开 R8；还没有发布签名，先用调试密钥签
```

只编了 arm64-v8a 和 x86_64 两种 ABI：真机都是 64 位 ARM，模拟器按电脑选。

## 测试

```sh
./gradlew :terminal:testDebugUnitTest :app:testDebugUnitTest   # JVM 上跑，不用模拟器
./gradlew :app:connectedDebugAndroidTest                       # 模拟器或真机上跑
```

JVM 单元测试经 `jna.library.path` 加载 `core/host` 里的本机核心：

- 终端模拟器：Termux 上游的测试，加上本仓库补的（`LineWrapTest`）；`TerminalSurface` 喂字节、读屏幕：双宽字符、断开说明、粘贴、改尺寸、OSC 52 只写剪贴板、不回答读取。
- 主机库和终端会话用真的 `Core`，数据在临时文件夹、钥匙串在内存（`MemoryKeychain`）：主机密码和代理密码只进钥匙串、数据文件夹里找不到；主机树和搜索、拖动排序、复制命名、分组嵌套和删除、跳板不能经过主机自己；连一个没人监听的本机端口，断开的原因是「连接被拒绝」那一句，Enter 重连、Space 关闭。
- 凭据：密码和口令只进钥匙串；粘贴的私钥连同公钥保存，公钥当私钥贴进来不收；生成的密钥可以加口令，保留原密钥时也能改口令；删掉凭据后，用它的主机保留用户名、改问密码；搜索按名称、用户名、种类找。
- 系统图标和核心给的系统一一对应（`HostMarkTest`）：每个 `HostOs.key` 都有 `os_<key>` 图标，没有多余的。
- 中英两份文案的键、复数和占位符一致（`StringsTest`）。

`ServerTests` 连真的 SSH 服务器，只在给了服务器时跑：信任主机密钥、密码问答、命令输出出现在终端屏幕上、检查连接、断开后 Enter 重连；密钥凭据登录（服务器要信任 `Support.kt` 里的测试密钥 `TEST_KEY`，和 iOS 的是同一把）；给了目标机时经 SSH 跳板连它，再给了 SOCKS5 代理时经代理连它。用 Docker 起一台跳板和一台只在 Docker 网络里的目标机，再经跳板开一个 SOCKS5 代理（密码 `shellrs-test`）：

```sh
docker network create shellrs-android-test
SETUP='apk add --no-cache openssh htop vim >/dev/null && ssh-keygen -A >/dev/null &&
  echo root:shellrs-test | chpasswd &&
  sed -i "s/^#\?PermitRootLogin.*/PermitRootLogin yes/; s/^#\?AllowTcpForwarding.*/AllowTcpForwarding yes/" /etc/ssh/sshd_config &&
  mkdir -p /root/.ssh &&
  echo "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIFt1RMfeVGPOwxKiOBQ5XPK+s20chu7Z2S1c7Pj3B8F1 shellrs-test" > /root/.ssh/authorized_keys &&
  exec /usr/sbin/sshd -D -e'
docker run -d --rm --name shellrs-android-sshd --network shellrs-android-test -p 127.0.0.1:2222:22 alpine:3 sh -c "$SETUP"
docker run -d --rm --name shellrs-android-target --network shellrs-android-test --network-alias target alpine:3 sh -c "$SETUP"
ssh -f -N -D 127.0.0.1:1080 -p 2222 root@127.0.0.1

SHELLRS_TEST_SSH=127.0.0.1:2222 \
SHELLRS_TEST_SSH_PASSWORD=shellrs-test \
SHELLRS_TEST_SSH_TARGET=target:22 \
SHELLRS_TEST_SOCKS=127.0.0.1:1080 \
./gradlew :app:testDebugUnitTest
```

（Gradle 把 `SHELLRS_TEST_` 开头的变量交给测试；用户名用 `SHELLRS_TEST_SSH_USER`，默认 root；目标机和代理不给就跳过那两个测试。代理在跳板上解析 `target`。）手动试时，模拟器里的 `10.0.2.2:2222` 就是电脑上的 `127.0.0.1:2222`；镜像里装了 htop 和 vim，用来看终端显示。

仪器测试：

- 钥匙串（`AppKeychain`）用设备上真的 AndroidKeyStore，密钥别名和文件都是测试自己的：存、改、删，删不存在的不报错，账户之间互不干扰，下次启动读得回来，文件里没有明文，挪到别的账户名下读不出来；
- 启动冒烟：App 打开、新建一台主机、列表里出现，结束时删掉这台。

AGP 跑完仪器测试会卸载 App，模拟器上存的主机跟着没了；要留着就加 `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true`。

## 目录

- `app/src/main/java/com/shellrs/android/app`：`ShellRSApplication`（唯一的 `Core`、启动、回到前台和网络变了时检查连接）、`AppModel`（主机、打开的终端、终端字号）、`AppKeychain`、`ConnectionService`（前台服务和它的通知）、`MainActivity` 和 `RootScreen`（底部标签、盖在上面的终端页）、设置页、表单里共用的控件（`Ui.kt`）、`Words`（模型里取文案）。
- `…/hosts`：`HostsModel`（主机、分组、凭据的快照和改动）、主机树（`HostTree`：分组在前、主机在后，搜索、拖放落点、分组路径）、主机列表、主机表单（认证、跳板、代理、分组）、分组表单、主机标记（`HostMark`：系统图标加品牌色，认不出系统时用名称首字）。
- `…/credentials`：凭据列表（搜索、滑动删除、长按菜单）和凭据表单（密码；私钥保留、粘贴、从文件读或生成 Ed25519 / RSA；公钥复制和分享）。
- `…/terminal`：`TerminalSession`（连接、问答、终端的事件）、`TerminalSurface`（Termux 的屏幕和它的回调）、终端页、附加键（`ExtraKeys`）、问答、打开的终端列表。
- `…/describe`：核心的错误和失败翻成文案（SFTP 的在 `DescribeSftp.kt`），删除前说的连带，大小、时长、权限的格式。
- `app/src/main/res/drawable/os_<key>.xml`：系统图标，从电脑版的 `assets/icons/os` 转成 VectorDrawable，按核心的 `HostOs.key` 命名（Simple Icons，CC0）；核心加了系统就照样补一个。
- `app/src/main/res/values`：中文文案（源语言，也是兜底），`values-en` 是英文。
- `core`：核心的 Android library，生成的接口和 `jniLibs` 由 `scripts/build-core.sh` 放进来；`core-revision` 记着对应的 shell-rs 提交。
- `terminal`：Termux 两个模块的副本，改了什么见 `terminal/UPSTREAM.md`。
- `scripts`：`build-core.sh`（编核心）。

## 约定

- **核心不产出文案。** 失败是一串类型化的环节，`Describe` 逐节翻译、用「: 」连起来，措辞照电脑版的 `locales/*.yml`；`when` 写全、不写 `else`，核心加了变体这里就编不过，要补上文案。
- **文案**：中文在 `values/`、英文在 `values-en/`，两边的键、复数、占位符要一致（`StringsTest` 会查）；用词照 shell-rs 的 `CLAUDE.md` 用词表，iOS 已有的说法照搬。代码注释用英文（同 shell-rs 和 iOS），文档用中文。
- **秘密只进钥匙串**：密码、口令经核心写进 `AppKeychain`（AndroidKeyStore 里的 AES-GCM 密钥，不要求解锁，后台同步也读得到），数据库里没有秘密。App 不进备份（`allowBackup=false`，设备迁移也排除）：密钥带不走，换设备靠 ShellRS 自己的同步。生成的 `SecretChange.Set`、`PromptReply.Answers` 这类带秘密的数据类，`toString()` 会打出明文，一律不进日志。
- **模型不碰 Android**：`AppModel`、`HostsModel`、`TerminalSession` 只用 Compose 的状态，不 import `android.*`，JVM 测试能拿真核心跑；钥匙串、通知、生命周期从外面接进来。
- **事件只拉不推**：每个核心对象一个协程，循环 `nextEvent()` 到 `null`，在主线程更新模型。
- **写操作放在 App 的 scope 里**，不挂在某个页面上：取消协程停不下核心里已经在跑的钥匙串写入，页面关了也要等它写完、报出结果。
- **有终端连着时开前台服务**（`specialUse`），通知里显示几个终端已连接，带「全部断开」；最后一个断开就停。第一次连接时申请通知权限，不给也照常连。上 Google Play 时要在 Play Console 写明 `specialUse` 的用途。
- **回到前台、网络变了时检查每个终端的连接**（`checkAlive`）：在后台时被系统关掉的马上显示断开条；没回应的不主动断开，只是不显示延迟。
- **终端各自记着打开时的主机**（同电脑版）：编辑、删除主机不碰已打开的终端；重新连接时按保存的主机再连。断开的终端按 Enter 重连、按 Space 关闭，也有按钮。
- 终端回滚 2000 行，黑底；程序经 OSC 52 只能写剪贴板、不能读；双指缩放改的是设置里的终端字号。外接键盘直接打进终端，软键盘点终端才出来，回到 App 时保持离开时的样子。
- 核心接口缺东西就改 shell-rs 的 `crates/shellrs-mobile`（单独提交、照那边的规矩测），再更新 `core/core-revision`、重跑 `scripts/build-core.sh`。
