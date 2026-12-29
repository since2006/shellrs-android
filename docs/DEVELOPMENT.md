# 开发说明

[返回 README](../README.zh-CN.md)

ShellRS 的 Android 手机版：SSH 主机管理、终端、SFTP 文件、云同步和 AI 助手。连接、主机库、同步、AI 助手的对话都在 Rust 核心里（[shell-rs](https://github.com/since2006/shell-rs) 的 `crates/shellrs-mobile`，经 UniFFI 生成 Kotlin 接口），和电脑版、iOS 版共用同一套逻辑和数据格式；终端模拟用 [Termux](https://github.com/termux/termux-app) 的 terminal-emulator 和 terminal-view（Apache-2.0，副本在 `terminal/`）。

最低 Android 8.0（API 26），applicationId `com.shellrs.android`（AndroidKeyStore 里的密钥跟它绑定，发布后不能改）。

## 构建

要有 Android SDK（compileSdk 37）和 NDK r28 以上、运行 Gradle 的 JDK 17 以上（Android Studio 自带的 JBR 也行），以及 shell-rs 那边的 Rust 工具链，外加：

```sh
cargo install cargo-ndk
rustup target add aarch64-linux-android x86_64-linux-android
```

1. 把 shell-rs 检出在本仓库旁边（`../shell-rs`），或用 `SHELLRS_DIR` 指过去。
2. 编核心：`scripts/build-core.sh`。它跑 shell-rs 的 `scripts/build-android.sh`，把 `jniLibs`（arm64-v8a、x86_64）和生成的 Kotlin 接口拷进 `core/src/main`，再拷一份本机的调试库到 `core/host`（JVM 单元测试用），这些都不进库。NDK 默认用 SDK 里最新的，另装的用 `ANDROID_NDK_HOME` 指过去。检出的提交和 `core/core-revision` 不同、或 crates 有没提交的改动时会提醒。最后跑 `scripts/licenses.py`，重写「开源许可」里 Gradle 管不到的那份清单 `app/src/main/assets/licenses.json`（进库）。
3. 用 Android Studio 打开，或命令行：

```sh
./gradlew :app:installPlayDebug          # 装到连着的设备或模拟器
./gradlew :app:assemblePlayRelease       # 上 Google Play 的，开 R8
./gradlew :app:assembleDirectRelease     # 官网和 GitHub 下载的，开 R8，自己更新
```

只编了 arm64-v8a 和 x86_64 两种 ABI：真机都是 64 位 ARM，模拟器按电脑选。

### 两个渠道

`distribution` 一个维度、两个 flavor，applicationId 和签名都一样，所以是同一个 App，两边互相覆盖安装、数据都在：

- `play`：上 Google Play。更新交给 Play 商店（Play 不许 App 用别的方式更新自己），没有下载、安装安装包的代码，也没有 `REQUEST_INSTALL_PACKAGES` 权限。
- `direct`：放在 shellrs.com 和 GitHub Releases 上。同电脑版那样自己更新：读 `https://dl.shellrs.com/update/android/v1/<渠道>.json`，签名由核心校验，用户点了才下载，交给系统的安装程序、用户确认后装上。见「约定」里的「自更新」。

渠道之间不同的代码只在 `app/src/play` 和 `app/src/direct` 里，`main` 只经 `AppUpdates` 接口用它（Play 版是 `null`）。

### 发布签名和版本号

发布密钥不进库。从环境变量 `SHELLRS_KEYSTORE`、`SHELLRS_KEYSTORE_PASSWORD`、`SHELLRS_KEY_ALIAS`、`SHELLRS_KEY_PASSWORD`（发布流程的 secrets）读，没有时读仓库根目录的 `keystore.properties`（`storeFile`、`storePassword`、`keyAlias`、`keyPassword`，已在 `.gitignore` 里）；两样都没有时 release 包用调试密钥签，只用来装上看 R8。两个渠道必须用同一把密钥签：Google Play 的应用签名（Play App Signing）上传这把密钥，而不是让 Play 生成一把，否则 Play 版和官网版签名不同，互相装不上，官网版也不认 Play 装的那份是自己。

版本号在仓库根目录的 `version.properties`（同电脑版的 `Cargo.toml`、iOS 的 xcconfig）：`versionName` 是这一版的语义化版本，和更新清单里的 `version` 一致，发布的 tag 是 `v<versionName>`；`versionCode` 从 1 开始，每发一版（beta 也算）加一，自更新和 Google Play 都只装比装着的大的。版本号带 `-` 的是 beta（只用 `x.y.z-beta.n` 这种）：官网版跟 beta 通道（`update/android/v1/beta.json`），beta 通道也收到每个不落后于它的正式版；不带的跟 stable 通道，同电脑版。测试时可以用 `-Pshellrs.versionName`、`-Pshellrs.versionCode` 盖过它们。

## 测试

```sh
./gradlew :terminal:testDebugUnitTest :app:testPlayDebugUnitTest :app:testDirectDebugUnitTest   # JVM 上跑，不用模拟器
./gradlew :app:connectedPlayDebugAndroidTest                                                     # 模拟器或真机上跑
```

JVM 单元测试经 `jna.library.path` 加载 `core/host` 里的本机核心：

- 终端模拟器：Termux 上游的测试，加上本仓库补的（`LineWrapTest`）；`TerminalSurface` 喂字节、读屏幕：双宽字符、断开说明、粘贴、改尺寸、OSC 52 只写剪贴板、不回答读取。
- 主机库和终端会话用真的 `Core`，数据在临时文件夹、钥匙串在内存（`MemoryKeychain`）：主机密码和代理密码只进钥匙串、数据文件夹里找不到；主机树和搜索、拖动排序、复制命名、分组嵌套和删除、跳板不能经过主机自己；连一个没人监听的本机端口，断开的原因是「连接被拒绝」那一句，Enter 重连、Space 关闭。
- 主机表单的测试连接（`ConnectionTestTest`，同 iOS）：连没人监听的端口说「连接被拒绝」那一句，不保存主机、不进最近连接，填的密码不进钥匙串；表单不对时照保存时的检查说。
- 凭据：密码和口令只进钥匙串；粘贴的私钥连同公钥保存，公钥当私钥贴进来不收；生成的密钥可以加口令，保留原密钥时也能改口令；删掉凭据后，用它的主机保留用户名、改问密码；搜索按名称、用户名、种类找。
- 文件：传输队列一次跑一批，停下的那批占着队首直到继续或移出，丢失会话的那批停下、下次重新交给引擎；每种状态的文字；远程路径、名称校验、名称排序（数字按大小、不分大小写）；下载按服务器上的完整路径放进主机的文件夹，「同一份」看位置、大小和时间（到秒）；没连上时说原因、队列留着；选来上传的文件先拷一份，一批上去，结束时连拷贝一起清掉；读不了的选择说原因、不留东西；已下载的文件文件夹在前、不列隐藏文件和下载中的 `.filepart`；失败的批次说原因，逐项结果里失败的在前；返回先退页面（详情、传输队列、已下载的文件）再退目录，离开详情就放弃没下完的预览。SFTP 的失败链在「自带原因」的那一节截止，服务器的原话只在多说了什么时显示（`DescribeSftpTest`）。
- 同步：两个 `Core` 经同步文件夹（`SyncLocation.Folder`，不连网）同步，等待时间调短：一台保存的另一台自己拿到（改动后停一会儿同步、回到前台同步）；同步密码错了说「同步密码不对。」；别的设备改了同步密码后等这台输入新密码，期间改动、回到前台、进后台都不同步，输入后改动再出去；被别的设备移出后等用户同意重新加入；关闭后数据留着、不再同步、钥匙串里没有同步的密钥；进后台前有改动才要求保活，一轮只要一次，这一轮结束就放开；保活的任务开始后自己不再要求保活，那一轮已经结束（失败了也算）就不再跑，只在系统停掉 App 后为它重新打开的进程里补跑一次（服务器连不上时不会一个接一个地跑下去）。配置码（`SetupCodeTest`，样例码是 shell-rs 的 `testdata/v1/setup-code.txt`，同 iOS，不上网）：不是配置码、没复制完整、来自更新版本的，在问密码之前就说出来，被聊天软件折行的照样认；密码不对打不开，对了就去连码里的位置、连不上时什么都不留；同步关着或位置是文件夹时没有配置码；画出来的二维码用 ZXing 读回来还是那段文本。同步的文案：密码和登录信息的校验、存储的原话，每种失败和待处理事项在两种语言里各有各的话（`DescribeSyncTest`）。
- 状态页的读数：命令、解析、速率和每次读什么都在核心（shell-rs 的 `crates/shellrs-monitor`，电脑版「系统监控」和 iOS 共用），测试也在那里（样例输出、各种登录 shell、本机 `sh` 在假 `/proc` 上真跑）；这里只在 `ServerTests` 里读一台真主机。状态页的主机（`StatusModelTest`）：按 publicId 存在本机，按主机列表的顺序，删掉的、Telnet 的不显示；没有页面开着不连；连没人监听的端口说「连接被拒绝」那一句，不进「最近连接」；详情页和进程页按计数读详情。状态页的画法（`StatusPartsTest`）：每个核的柱 100 核排成三行 34 根、手机宽度 128 核 4 行、核少时一行 24 宽，点到的是哪一根；卡片上的网速最多四个字符（999.5 B/s 进成 1 K/s）、总是一样宽，网速曲线的最高刻度是盖过最高值的整数，运行时长取最大的两个单位；「选择主机」按分组的完整路径分节（`HostTreeTest`）；选了主机后启动先到「状态」，翻过来的圆环下次启动还是翻着的（`AppModelTest`）。
- 系统图标和核心给的系统一一对应（`HostMarkTest`）：每个 `HostOs.key` 都有 `os_<key>` 图标，没有多余的。
- 宽布局（`WideLayoutTest`，同 iOS）：手机竖屏、横屏和半个平板是窄的，平板和展开的折叠屏是宽的；两种布局下关掉显示的终端都回到列表；宽布局终端页在点开一个之前是列表，收起后、换页回来还是列表，从别的页连接或点开会切回终端页；第一次量到宽就到终端页；从别的页变窄终端不盖上来；窄布局凭据在设置里，宽窄来回在设置里的凭据和侧栏的凭据页之间搬，同步页留在原处；文件按主机记着开没开，三栏放不下时侧栏先收成图标栏、再隐藏，手动展开侧栏收起文件；来回折叠五次终端、它的屏幕和文件都还是原来的。
- AI 助手的模型服务（`AssistantProvidersTest`）：真的核心对本机的假模型服务（`FakeModelService`，JDK 的 `HttpServer`，讲 OpenAI 的 Chat Completions，不连网）。Key 只进钥匙串的 `ai_key:<id>`、数据文件夹里找不到，编辑时不填 Key 原来的留着，删掉服务连 Key 一起删；表单的三种问题各有话；默认模型没设、服务或模型删了时退回第一个服务的第一个；预设填好接口类型和地址、输入的地址认出预设、用户自己起的名称不动；刷新模型对 OpenAI 的地址只加常用系列的最新一代，本地的全加，服务没有模型列表时是 404；测试连接用填的 Key，没填用保存的，Key 被拒说「API Key 被拒绝」。
- AI 助手的对话（`ChatModelTest`，同上，连接连到没人监听的端口：开会话不要求已登录）：流式回答成为消息，标题、用量、请求里的模型和回答用的语言；读终端读的是屏幕上的字；请求批准下命令显示卡片、拒绝后结果是已拒绝；帮我批准下只问危险的；停止；另一个终端打开旧对话，消息、用量、模型和单独设的批准方式都在，全局的批准方式不变；换模型后接着同一个对话、请求用新模型；Key 被拒时可以去改服务；没启用、没有模型服务时什么都不发；删除全部对话后正在显示的重新开始；结束会话后再发是新会话。终端的文字（`TerminalSurfaceTest`）：最后几行、折行接好、清屏后不接，全屏程序给当前画面；插入终端先 Ctrl+E Ctrl+U 再粘贴，多行命令只在程序开了括号粘贴时插，全屏程序时不插。文件和 AI 助手在宽布局的终端旁二选一、按主机记，AI 助手 360 宽，放不下时在终端下面的面板里，折叠五次对话还是那个（`WideLayoutTest`）。失败的说法两种语言各不相同（`DescribeAssistantTest`、`DescribeRouteTest`）。
- 侧栏功能：命令片段（`SnippetsModelTest`，真核心）按电脑版的顺序列出，每层分类在前、片段在后，没分类的在最后；折叠、搜索时只留有匹配的分类，计数只算匹配的；表单里分类带完整路径，不能移到自己里面；名称、命令为空，同一层重名、移进自己里面各有各的话；删除分类连同里面的片段，存储在别处改了重读后看得到。历史命令（`HistoryModelTest`）：「刚刚」、几分钟前、几小时前、30 天以内几天前，再早是日期，主机的钟快了也是「刚刚」；执行次数（英文「Ran once」）；搜索每个词都要有、不分大小写；多行命令列成一行。插入后执行（`TerminalSurfaceTest`）：先 Ctrl+E Ctrl+U，命令之后加回车，多行逐行执行，全屏程序时不执行。侧栏功能的顺序和开关（`AppModelTest`）：默认是电脑版的顺序、GPU/NPU 不显示，改了记在这台设备上，挪回原处就不再算改过，新版本的未知工具跳过，恢复默认。「工具」按钮（`WideLayoutTest`）开在这台主机上次的工具上，没有就开第一个；关掉的工具从所有终端旁边撤下、不再打开；放不下时（窄布局总是）在终端下面的面板里，侧栏还在；开着面板切换终端，面板和工具不变。上面的图标排（`ToolPartsTest`）：放得下时挤一挤全部看得到，再多就能滑动、边上露半个。tmux（`TmuxModelTest`）：终端不在 tmux 里时把命令打进终端，在的时候在旁边的通道里告诉它的客户端；名称的规则；读失败时留着原来的列表。系统服务（`ServicesModelTest`）：自定义服务在前，标签上的数字按搜索算，停止和重启先问、停 SSH 服务另有提醒，一次一条命令，做完重读。进程管理（`ProcessesModelTest`）：只在看着时读，第二次提前读好算 CPU，之后每 15 秒；排序、搜索、结束后再读。Docker（`DockerModelTest`）：各标签的数量，项目折叠后重读仍折叠；停止、重启、删除先问，启动不问；一次一条命令，被拒绝时说原因、详情留着；等不到结果时说可能仍在进行；没装、没有权限各有各的话。网络连接（`ConnectionsModelTest`）：按协议、状态筛选，搜索也认中文的状态名；一个端口由几个进程占着时说几个。GPU/NPU（`GpuModelTest`）：只在看着时读；工具卡住、读取失败或没装就停下，等刷新；一个设备时展开、多个时折叠；结束进程；显存、功耗的写法。命令和解析的测试在 shell-rs 的 `crates/shellrs-monitor`。
- 中英两份文案的键、复数和占位符一致（`StringsTest`）。
- 广告（`AdsModelTest`，规则同 iOS 的 `AdsModelTests`，Google 的 SDK 换成假的）：没有广告服务时什么都不做；同意书没答应时不启动 SDK、不加载，回到前台再问，启动后不再问；原生广告显示一小时后换一条、旧的释放，横幅一直留着由 SDK 自己刷新；加载失败的位置 60 秒内不再试，超过一小时的广告失败后不再显示；没有那种格式的广告单元就不加载；手机上终端盖住标签页时不显示；debug 包的广告单元都是 Google 测试发布商的。
- 自更新（`src/testDirect`，只在 `direct` 里跑；清单用测试自己的 minisign 密钥签，放在 `resources/update`）：有新版本时提示、从第二个地址下载、交给安装程序；只信可信密钥签的清单，签名后改过的、内置密钥没签过的都不用；大小或 SHA-256 不对的安装包不装、不留半截；包名不对、签名不含装着的那把、版本号不更大的不装，换过密钥（新包的签名历史里有旧的）照装；没有安装权限时等用户去系统设置里允许；在系统确认框里取消后再试不重新下载；说了「以后」的版本不再提示，设置里还在；回到前台每 6 小时最多看一次，分批发布的随机数抽一次记住；要求最低版本的发到官网；上次下好的安装包下次启动还在，旧的和半截的清掉（`UpdaterTest`）。HTTP 用本机的服务器：带 User-Agent、按百分比报进度、在调用方的线程上、404 是失败（`HttpFeedTest`）。
- 开源许可（`OpenSourceTest`）：`licenses.json` 和 AboutLibraries 插件给这个变体生成的清单合起来，有 Termux、russh、tokio、UniFFI、jni、JNA、AndroidX、Simple Icons、JetBrains Mono、Lucide，没有 shell-rs 自己的 crate、BOM、verifier 的 AAR（它作为 crate 列出）和 Google 的广告 SDK（不是开源的），每一项都有许可证和全文；JNA 的 POM 列了 LGPL 和 Apache，取 Apache-2.0；按名称或许可证搜。

`ServerTests` 连真的 SSH 服务器，只在给了服务器时跑：信任主机密钥、密码问答、命令输出出现在终端屏幕上、检查连接、断开后 Enter 重连；连上和再进入终端时要键盘，显示着的、断开的不要，两种布局都查；密钥凭据登录（服务器要信任 `Support.kt` 里的测试密钥 `TEST_KEY`，和 iOS 的是同一把）；给了目标机时经 SSH 跳板连它，再给了 SOCKS5 代理时经代理连它；SFTP 开在终端自己的连接上：浏览、新建、上传、下载、同名时问、预览（同一份直接显示，不同的问保留还是覆盖）、重命名、删除，终端断开后文件跟着断、重连后回来；96 MiB 的上传停在半路后继续，终端断开打断的那批在终端回来后自己续传、不再问，下载回来逐字节比对，误开的预览在半路放弃、不留东西；主机表单的测试连接问主机密钥、用填的密码登进去并量出延迟，什么都不保存；状态页读这台 Alpine：第二次读数有 CPU，有内存、网卡、负载、进程，没有 systemd 就没有服务，BusyBox 的 `df` 没有 `-l` 时退回 `df -kP`；终端旁边的 tmux（新建、切换、重命名、退出、结束；没装就说没装）、系统服务（有 systemd 时读 `cron.service` 的状态和日志，停了再启动；没有就说不支持）、进程管理（找到一个 `sleep`、结束它）、系统监控、网络连接（找到 22 端口的监听，有 `ss` 时有进程）、Docker 和 GPU/NPU（先是没装，再放上假的 `docker` 和 `nvidia-smi`，测完删掉：停一个要 12 秒的容器不算超时），Alpine 和带 systemd 的 Debian 都要跑一遍（见下）；AI 助手在终端的连接上（模型是 `FakeModelService`，按脚本调用工具）：命令在旁边的通道里、按要的目录执行，stdout、stderr、退出码交给模型，终端里看不到；帮我批准下删除要问，选了「不再问相似命令」后下一条 `rm` 不问；经 SFTP 读文件；停止中止正在跑的 `sleep 30`；终端断开再连上后会话重开，接着同一个对话。用 Docker 起一台跳板和一台只在 Docker 网络里的目标机，再经跳板开一个 SOCKS5 代理（密码 `shellrs-test`）：

```sh
docker network create shellrs-android-test
SETUP='apk add --no-cache openssh htop vim tmux >/dev/null && ssh-keygen -A >/dev/null &&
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
./gradlew :app:testPlayDebugUnitTest
```

带 systemd 的 Debian，用来测系统服务：

```sh
docker build -t shellrs-systemd - <<'EOF'
FROM debian:stable-slim
RUN apt-get update && apt-get install -y systemd systemd-sysv openssh-server tmux cron sudo iproute2 && \
  echo root:shellrs-test | chpasswd && \
  sed -i "s/^#\?PermitRootLogin.*/PermitRootLogin yes/" /etc/ssh/sshd_config && systemctl enable ssh cron
CMD ["/sbin/init"]
EOF
docker run -d --rm --privileged --name shellrs-android-systemd -p 127.0.0.1:2224:22 shellrs-systemd
SHELLRS_TEST_SSH=127.0.0.1:2224 SHELLRS_TEST_SSH_PASSWORD=shellrs-test \
./gradlew :app:testPlayDebugUnitTest --rerun --tests '*ServerTests.theToolsReadTheHostBesideTheShell'
```

（换了核心或服务器要加 `--rerun`：Gradle 不知道它们变了。Gradle 把 `SHELLRS_TEST_` 开头的变量交给测试；用户名用 `SHELLRS_TEST_SSH_USER`，默认 root；目标机和代理不给就跳过那两个测试。代理在跳板上解析 `target`。）手动试时，模拟器里的 `10.0.2.2:2222` 就是电脑上的 `127.0.0.1:2222`；镜像里装了 htop 和 vim，用来看终端显示。

仪器测试：

- 钥匙串（`AppKeychain`）用设备上真的 AndroidKeyStore，密钥别名和文件都是测试自己的：存、改、删，删不存在的不报错，账户之间互不干扰，下次启动读得回来，文件里没有明文，挪到别的账户名下读不出来；
- 启动冒烟：App 打开、新建一台主机、列表里出现，结束时删掉这台。
- 开源许可：装好的 App 里读得到两份清单（assets 里的 `licenses.json`、插件生成的 raw 资源）和标准全文（`BundledLicensesTest`）。

手动查过的（模拟器连 Docker）：

- 文件页的排序和隐藏文件、文件详情、文本和图片预览、预览返回后详情还在、20 MB 以上先问、下载进度和停止按钮、未知类型提示分享、从系统选择器上传、传输队列、已下载的文件，以及系统「文件」App 里的 ShellRS。
- 云同步，用 Docker 里的 WebDAV（模拟器里的地址是 `http://10.0.2.2:8080/ShellRS`，用户 `shellrs`，密码 `shellrs-test`）：表单校验、测试连接、创建同步（生成随机密码）；另一台设备（JVM 上的核心）加入同一个文件夹后，手机拿到它加的主机、列出它；被它移出后，回到前台时弹提示、设置标签有圆点，「处理…」直接打开同步页问是否重新加入；重新登录的表单、长按设备移除、关闭同步并删除这台设备的同步文件。进后台前那一轮：没有终端连着时由 WorkManager 的加急任务撑着，服务器卡住（`docker pause`）期间任务一直在跑，这一轮结束才返回。
- https：测试连接到公网的 `https://example.com/…`，服务器回 405，证书经 Android 的 TrustManager 校验通过。真正的 https WebDAV 服务（比如 Nextcloud）还要找一个验证一次。
- 系统栏：手势导航和三键导航下，标签栏的颜色铺到屏幕底边、没有另一条底色；浅色外观下终端页的状态栏和导航按钮是浅色图标；App 开着时切换深浅色，图标跟着变。MIUI（小米）全面屏手势下手势条那里不再是白的，要在真机上看。
- 终端的软键盘（Gboard 17.2，装英文和拼音，在别处用着拼音）：连上、从列表、标题、询问里进入时直接弹出，从英文开始，切到拼音后再进入还是拼音（来回切换是用同样提示的探针 App 量的）；收起后再选它自己、从桌面回来都不弹；工具面板开着时从标题切换不弹，面板拉满时打的字不进终端；手机和平板布局来回换、平板上换页再回来，弹着的还弹着、收着的还收着；确认主机密钥后弹出；断开的不弹；接上外接键盘（`adb shell uinput` 造的）不弹、直接能打字。国内的输入法（搜狗、百度、微信等）还没试过。
- 终端光标的闪烁（`TerminalKeys.blink`）：终端接收按键时亮 500 ms、灭 500 ms，打字时一直亮；焦点在侧栏的输入框里、弹出菜单时停在亮的状态；切换终端、断开重连、从后台回来后接着闪；程序用 DECSCUSR 要不闪的（2、4、6）就不闪。
- 工具面板（`ToolPanel`）的拖动：从半开、拉满往下划和轻扫，按位置加松手速度停在关闭、半开或拉满，不停在半路；动画途中再抓住、关掉后马上再打开；里面开着键盘时往下拉一点弹回拉满，拉到底关闭。拖动时高度要当场改（`PanelHeight`）：Compose 松手的回调立刻执行，排队改的最后一下会在它后面，取消收起的动画。`adb shell input swipe` 试不出这个，要用 `adb shell uinput` 造触摸屏，在电脑上隔 8 ms 发一个点，最后一个点和松手一起发。
- 主机已有终端时的询问：进入已打开的、新开、取消，开了两个时逐个列出；平板上在「主机」页选了进入，切到「终端」页显示那一个。
- 长按菜单（`Ui.kt` 的 `HoldBox`、`HoldMenu`，列表里长按的都用它，不直接用 `DropdownMenu`：那样总贴着行的左边）：在手指按的地方弹出，靠右边、底边时往回收、往上翻；左滑删除和点一下照常。看过主机、终端、状态三处。
- 「设置 › 侧栏功能」的排序：长按一行或直接拖右侧的手柄，拖到边缘时列表跟着滚动，普通滑动仍是滚动，开关照常，重启后顺序还在。TalkBack 用行上的「上移」「下移」操作，还没用 TalkBack 试过。
- 设置里没有「开源许可」（同 iOS 1.0，页面和清单留着）；桌面和系统「文件」App 里的图标。
- 广告（debug 包是 Google 的测试广告，可以点）：手机上「主机」在最近连接之后是横幅（没有最近连接时在最上面，搜索、排序时没有），「终端」在终端之后、没有终端时在「没有打开的终端」下面是原生广告；平板上「主机」、「状态」网格第一台主机之后、没开终端时的开始页是原生广告。测试原生广告时 SDK 弹出「AdMob native ad validator」，结果是 No implementation issues found；AdChoices 标记在卡片的内边距里，不被圆角裁掉。编 debug 包时加 `-Pshellrs.umpDebugEea=true`、清掉 App 数据，启动时弹出欧洲经济区的同意书。release 包（R8）里广告照样加载；清单里没有 `AD_ID` 和 `ACCESS_ADSERVICES_AD_ID`。
- AI 助手，模型用 `scripts/fake-model.py`（电脑上跑，模拟器里的地址是 `http://10.0.2.2:11435/v1`，接口类型选 OpenAI；它按问话里的词调用工具，见脚本开头）：设置页、新建模型服务、刷新模型、测试连接、默认模型、完全访问权限和删除全部前的确认；手机上在终端下面的面板里、平板上在终端右边三栏；读终端、后台执行、危险命令的确认卡片、插入终端、停止（服务器上的进程也没了）、历史对话打开和删除、Markdown、代码块复制、点链接先问；问「long」得到几屏长的回答：写完停在末尾，写的时候往上翻了就停在原处、写完也不跳，关掉再开、从历史打开都在末尾；在 AI 助手里打字时终端下面不出附加键，点终端后键盘回到终端；release 包（R8）里同样能用。真的模型服务（Claude、DeepSeek 这类 OpenAI 兼容的、电脑上的 Ollama `http://10.0.2.2:11434/v1`）还要各走一遍：手机上的 https 证书经 Android 的 TrustManager 校验。
- release 包（R8）：连终端、SFTP 简介、开源许可、云同步页、https 测试连接都正常；mapping 里 `SyncWorker`（WorkManager 按类名反射）、JNA、`com.shellrs.core`、verifier 的类名都保留了。
- 自更新，用电脑上的服务器（见下）：0.1.0 启动时弹出发现 0.2.0 的提示（不列更新说明，「查看更新内容」打开官网的更新日志，同电脑版：中文界面 `/zh/changelog/android`，其他 `/changelog/android`），「以后」后不再弹、设置标签有圆点、设置里「检查更新」那一行还在；点了下载、显示进度，校验后要求在系统设置里允许安装，允许后回来直接交给安装程序；在系统确认框里取消说「安装已取消。」，再点不重新下载；确认后装上 0.2.0，它说已是最新、下载的安装包清掉。Play Protect 没见过的 App 会先弹「建议扫描应用」：扫描应用、不扫描直接安装（Android 17 起有）或不装；不装也说「安装已取消」，提示再点一次、选扫描或直接安装；用 `-Pshellrs.intentInstaller=true` 编的 0.1.0 走小米的那条路：允许安装后回来打开系统的安装程序，取消后显示「已下载 0.2.0，轻点安装」，再点重新打开、不重新下载，确认后装上 0.2.0；2026-11-29 在模拟器上从线上的 1.0.0-beta.1 更新到 1.0.0-beta.2 走通（发现新版、说明、下载、允许安装、返回后直接弹确认框、Play Protect、装好后重开）；测试时可以在模拟器上关掉它（`adb shell settings put global package_verifier_enable 0`，用完 `settings delete` 恢复）。`direct` 的 release 包连到 `dl.shellrs.com`，`play` 的 release 包没有「检查更新」、没有安装权限，两个渠道互相覆盖安装数据都在。

自更新的手动测试：模拟器经 `10.0.2.2` 连电脑上的服务器，debug 包可以把清单地址和信任的公钥换成自己的（release 包不行），`directDebug` 允许明文 HTTP。测试密钥用 `minisign -G -W -p test.pub -s test.key` 生成（`-W`：不设密码）：

```sh
KEY=$(tail -1 test.pub)
URL=http://10.0.2.2:8000/update/android/v1/stable.json
./gradlew :app:assembleDirectDebug -Pshellrs.updateUrl=$URL -Pshellrs.updateTestKey=$KEY \
  -Pshellrs.versionName=0.2.0 -Pshellrs.versionCode=2
mkdir -p www/releases/android/0.2.0 www/update/android/v1
cp app/build/outputs/apk/direct/debug/app-direct-debug.apk www/releases/android/0.2.0/ShellRS-0.2.0-android.apk
MINISIGN_KEY_FILE=test.key SHELLRS_ANDROID_BASE=http://10.0.2.2:8000/releases/android/0.2.0 \
  scripts/make-update-manifest.sh 0.2.0 stable notes.md \
  www/releases/android/0.2.0/ShellRS-0.2.0-android.apk www/update/android/v1/stable.json
./gradlew :app:installDirectDebug -Pshellrs.updateUrl=$URL -Pshellrs.updateTestKey=$KEY \
  -Pshellrs.versionName=0.1.0 -Pshellrs.versionCode=1
python3 -m http.server 8000 --bind 127.0.0.1 --directory www
```

```sh
docker run -d --rm --name shellrs-android-webdav -p 127.0.0.1:8080:8080 rclone/rclone:1.71 \
  serve webdav /data --addr :8080 --user shellrs --pass shellrs-test
```

AGP 跑完仪器测试会卸载 App，模拟器上存的主机跟着没了；要留着就加 `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true`。

## 目录

- `app/src/main/java/com/shellrs/android/app`：`ShellRSApplication`（唯一的 `Core`、启动、回到前台和网络变了时检查连接、进后台时同步）、`AppModel`（主机、同步、打开的终端、终端字号）、`AppKeychain`、`ConnectionService`（前台服务和它的通知）、`MainActivity` 和 `RootScreen`（按窗口宽窄选布局：窄的是底部标签 `TabBar`、盖在上面的终端页、同步的提示框，宽的是 `Sidebar` 侧栏菜单（或它的图标栏）和旁边的页面，判断在 `AppLayout`）、设置页（凭据、云同步、终端字号、关于、开源许可）、表单里共用的控件（`Ui.kt`）、`Words`（模型里取文案）。
- `…/design`：自己的界面样式。`Tokens.kt`（颜色、字号、尺寸）和 `Lucide.kt`（图标）由 shell-rs 的 `design/mobile/generate.py` 生成，不手改；其余是手写的组件（标题栏、按钮、卡片、菜单、确认框…）。规则见「约定」里的「界面样式」。
- `…/hosts`：`HostsModel`（主机、分组、凭据的快照和改动）、主机树（`HostTree`：分组在前、主机在后，搜索、拖放落点、分组路径）、主机页（`HostListScreen`：列表和搜索；`HostRows`：树摊平成的行 `TreeRow`、行和长按菜单；`HostDetail`：宽窗口的主机详情）、主机表单（认证、跳板、代理、分组，SSH 主机的测试连接 `ConnectionTest` 和「在状态页面中显示」）、分组表单、主机标记（`HostMark`：系统图标加品牌色，认不出系统时用名称首字）。
- `…/credentials`：凭据列表（在「设置」里，不占标签；搜索、滑动删除、长按菜单）和凭据表单（密码；私钥保留、粘贴、从文件读或生成 Ed25519 / RSA；公钥复制和分享）。
- `…/terminal`：`TerminalSession`（连接、问答、终端的事件，开在它连接上的文件、AI 助手和其他侧栏功能，在旁边的通道里执行命令 `exec`）、`TerminalSurface`（Termux 的屏幕和它的回调，插入或执行命令）、终端页（`TerminalScreen`，两种布局共用、始终深色：标题栏 `TerminalBar`、终端、断开后的一条、附加键 `KeyBar`、工具面板）、问答（`PromptDialog`）、宽布局的终端页（`TerminalWorkspace`：列表或在原处显示的终端，侧栏功能在旁边；放不下时在终端下面的面板里）、打开的终端列表（`SessionsScreen`，两种布局共用，下面是最近连接；长按断开或重新连接、关闭）。横屏手机弹键盘时标题栏收起，不然终端没有高度、丢掉焦点。
- `…/tools`：侧栏功能共用的零件（`ToolParts`：每个工具的图标和名称、工具图标排 `ToolStrip`、工具页的标题栏 `ToolBar`）、`ToolPanel`（终端下面拉出来的面板：半开、拉满、拖动，在里面打字时拉满）、`ToolPage`（哪个工具显示哪一页）、`ToolState`（没连接、没装、不支持、读取失败怎么显示 `ToolContent`，往下一层的页面 `ToolStack`，列表和卡片页，刷新和搜索，只在看着时读 `WhileConnected`）、`ToolRows`（一行 `ToolRow`、事实卡片、日志、先问再做 `Asked`）。工具是 `AppModel` 的 `SideTool`，顺序和开关在「设置 › 侧栏功能」，只存在这台设备上。
- `…/snippets`：命令片段（同电脑版右侧栏，和电脑版存在同一个库里、一起同步）。`SnippetsModel`（片段和分类的副本，存储一变就重读；列表、搜索、折叠，表单里分类的路径）、`SnippetsPane`（列表、搜索、长按菜单、片段和分类的表单、删除前确认）。
- `…/history`：历史命令（同电脑版右侧栏，读法在 shell-rs 的 `crates/shellrs-monitor`）。`HistoryModel`（在终端连接旁边的通道里读主机的历史文件、记住选的文件、搜索、什么时候执行过的说法）、`HistoryPane`（文件选择、搜索、列表、长按菜单）。
- `…/tmux`、`…/docker`、`…/services`、`…/processes`、`…/connections`、`…/gpu`：tmux、Docker、系统服务、进程管理、网络连接、GPU/NPU（同电脑版右侧栏，命令和解析在 shell-rs 的 `crates/shellrs-monitor`，失败的原因由 `describe/DescribeTools` 说成话）。各有一个模型（在终端连接旁边的通道里读和执行）和一个页面；进程的表格和状态页的进程页是同一套，结束进程（`EndProcess`）GPU/NPU 也用。Docker 的启停和删除用 `execWithin`，最多等 30 秒加每个容器 10 秒（`dockerPatienceSeconds`）：停一个容器就可能要 10 秒，读取仍是 10 秒；到时还没结果就说可能仍在进行，不说失败。GPU/NPU 每 2 秒读一次，读取失败或 `nvidia-smi` 卡住就停下，点刷新再读；默认不显示，在「设置 › 侧栏功能」里打开。系统监控是 `…/status` 的 `TerminalMonitor` 和 `MonitorPane`：不另外登录，内容是卡片上的三个圆环（不能翻）加状态页详情的那几张卡片（`Readings`，经 `HostReadings` 取读数）。
- `…/files`：`FilesModel`（SFTP 会话、浏览和改动、传输的先后、续传）、`TransferQueue`（批次和它们的状态）、`RemotePath`（远程路径、名称校验、排序）、`LocalFiles`（已下载的文件、上传前的拷贝）、文件页（`FilesScreen` 按 `FilesPage` 换页，都在面板里原处打开：目录、文件详情、传输队列、已下载的文件、预览；传输问答也在这里；`TransferRow` 是钉在目录底部的那条、队列和详情共用的一行）、`Opening`（交给别的 App 打开、分享，`FileProvider` 只给 `Downloads/`）、`DownloadsProvider`（系统「文件」App 里的 ShellRS，可读可删）。
- `…/sync`：`SyncModel`（什么时候同步、等用户处理的事、建立和加入等操作）、`SyncWorker`（进后台前那一轮的保活）、云同步页、WebDAV / S3 的登录表单、同步密码（创建、加入、更换）、配置码（`SyncCodeShow` 显示、`SyncCodeScan` 扫码或粘贴后加入，`CodeScanner` 是唯一碰相机的地方，`QrCode` 用 ZXing 生成和识别）。
- `…/status`：状态页。`StatusModel`（选了哪些主机、什么时候连）和每台主机的 `HostMonitor`（`watchHost` 的连接、每 3 秒照核心的 `StatusReader` 读一次，读什么、速率和最近 3 分钟的曲线由它算，每次连接一个新的）、`StatusReading`（页面从读数里多取的：运行时长、有流量的网卡、核数）；列表和卡片（`StatusScreen`：圆环、翻面、网速和负载，选择主机）、详情页（`HostStatusScreen`）、进程页（`ProcessesPage`）、画图的零件（`StatusParts`：圆环、细条、每个核的柱、曲线，颜色由核心的高低档 `Severity` 定）和数字格式（`StatusFormat`）。详情、进程、选择主机都在列表的位置上打开，一页盖一页，记在 `AppModel.statusPath`。
- `…/about`：开源许可（`OpenSource`：两份清单合成一份、搜索；许可证页，设置里已不列）。
- `…/ads`：广告。`AdsModel`（位置、格式、什么时候加载，不碰 Android）、`GoogleAdsService`（唯一用 Google SDK 的地方：同意书、横幅、原生广告）、`AdViews`（广告卡片、原生广告的布局、`LoadsAd`）。
- `…/assistant`：AI 助手。`AssistantModel`（模型服务和这台设备的选择：启用、默认模型、批准方式）、设置页（`AssistantSettingsScreen`）、模型服务表单（`ProviderEditor`，状态和预设、刷新模型的逻辑在 `ProviderForm`）、每个终端一份的对话（`ChatModel`：会话、事件、工具调用）和它的页面（`AssistantPane`：标题和历史对话；`ConversationView`：消息、工具调用和批准卡片；`AnswerText`：Markdown；`Composer`：输入框、批准方式和模型）。
- `…/describe`：核心的错误和失败翻成文案（SFTP 的在 `DescribeSftp.kt`，同步的在 `DescribeSync.kt`，AI 助手的在 `DescribeAssistant.kt`），删除前说的连带，大小、时长、权限的格式。
- `app/src/main/res/drawable/os_<key>.xml`：系统图标，从电脑版的 `assets/icons/os` 转成 VectorDrawable，按核心的 `HostOs.key` 命名（Simple Icons，CC0）；核心加了系统就照样补一个。SVG 里圆弧的两个标志位可以和后面的数字连写（`a1 1 0 01-.99`），Android 读这种写法会错、画出来走样，所以有这种写法的都先展开成曲线（用 shell-rs 的 `design/mobile/generate.py` 里的 `words(path(d))`），加新图标也照做。
- `app/src/main/res/values`：中文文案（源语言，也是兜底），`values-en` 是英文。
- App 图标：`res/mipmap-anydpi/ic_launcher.xml`（自适应图标），前景和单色版在 `res/drawable/ic_launcher_*.xml`，底色在 `res/values/ic_launcher.xml`，都由 `scripts/app_icon.py` 生成，不手改。
- `app/src/play`、`app/src/direct`：两个渠道各自的 `Distribution`（`main` 经 `AppUpdates` 用它）。`direct` 里还有 `…/update`：`Updater`（什么时候看、下载、校验、交给安装程序，不碰 Android）、`HttpFeed`（清单和安装包的 HTTP）、`DirectUpdates`（接上 Android：系统的安装程序 `PackageInstaller`、它的结果 `InstallReceiver`、本机的设置，设置里那一行和更新提示）；它的 `AndroidManifest.xml` 加了安装权限和接收器。`app/src/directDebug`：只给 debug 包放开明文 HTTP，测试用电脑上的服务器。`app/src/testDirect`：自更新的测试和签好的样例清单。
- `app/src/main/assets`：开源许可的清单 `licenses.json`（`scripts/licenses.py` 生成，不手改）和标准全文 `license-texts/`（crate 没带许可证文件时、Gradle 依赖的许可证都用它）。
- `core`：核心的 Android library，生成的接口和 `jniLibs` 由 `scripts/build-core.sh` 放进来；`core-revision` 记着对应的 shell-rs 提交。
- `terminal`：Termux 两个模块的副本，改了什么见 `terminal/UPSTREAM.md`。
- `scripts`：`build-core.sh`（编核心）、`licenses.py`（开源许可的清单）、`app_icon.py`（App 图标）、`make-update-manifest.sh`（官网版的更新清单，签名同电脑版）、`fake-model.py`（手动试 AI 助手用的假模型服务）。

## 约定

- **界面样式**：两端用同一套自己的样式，规范和源头在 shell-rs 的 `design/mobile`（先读那里的 README）。颜色、字号、间距只取 `Theme.colors`、`Type`、`Space` 等，不写死数值；图标只用 `Lucide`；要改数值改 `tokens.json`，再跑 `python3 ../shell-rs/design/mobile/generate.py`（`--check` 只检查生成的文件是不是最新）。看得见的自己画，返回手势、文字输入、分享、选文件、权限框用系统的。还在用的 Material 组件（文字、左右滑、下拉刷新、长按提示）颜色由 `ShellRSTheme` 映射成设计的颜色，不跟随壁纸。表单（`FormPage`）的内容放在 `OpenForm` 的子类里，由 model 的 `FormSlot` 保存，不放在页面里：换标签、转屏、折叠都还在，离开时有改动才问；每一项什么时候报错由 `FormChecks` 管。新加的表单照着做，新类要有测试（`FormsTest`）。
- **主机页**：窄窗口点一行就连接；宽窗口点一行看详情（放得下时在列表右边，放不下时先把列表从 380 收窄到最少 320，还不够才在列表的位置、带返回，`AppLayout.listBesideDetail`），行尾的按钮才连接。左滑删除（先问），右滑编辑，长按是全部操作。第四层以下的分组不再缩进，名字前面写上一级。
- **核心不产出文案。** 失败是一串类型化的环节，`Describe` 逐节翻译、用「: 」连起来，措辞照电脑版的 `locales/*.yml`；`when` 写全、不写 `else`，核心加了变体这里就编不过，要补上文案。
- **文案**：中文在 `values/`、英文在 `values-en/`，两边的键、复数、占位符要一致（`StringsTest` 会查）；用词照 shell-rs 的 `CLAUDE.md` 用词表，iOS 已有的说法照搬。代码注释用英文（同 shell-rs 和 iOS），文档用中文。`localeFilters` 除了 `en` 还留着库的 `zh-rCN`：APK 里没有一个中文的语言配置时，Android 把不带限定符的 `values/` 当成英文，语言列表是「中文、英文」的用户就会看到英文（Material 自带的中文也一起被滤掉）。
- **秘密只进钥匙串**：密码、口令经核心写进 `AppKeychain`（AndroidKeyStore 里的 AES-GCM 密钥，不要求解锁，后台同步也读得到），数据库里没有秘密。App 不进备份（`allowBackup=false`，设备迁移也排除）：密钥带不走，换设备靠 ShellRS 自己的同步。生成的 `SecretChange.Set`、`PromptReply.Answers`、`S3Login`、`CheckedLogin` 这类带秘密的数据类，`toString()` 会打出明文，一律不进日志；App 自己的 `PasswordStep` 带着登录信息，所以不写成 data class。
- **模型不碰 Android**：`AppModel`、`HostsModel`、`TerminalSession` 只用 Compose 的状态，不 import `android.*`，JVM 测试能拿真核心跑；钥匙串、通知、生命周期从外面接进来。
- **事件只拉不推**：每个核心对象一个协程，循环 `nextEvent()` 到 `null`，在主线程更新模型。
- **写操作放在 App 的 scope 里**，不挂在某个页面上：取消协程停不下核心里已经在跑的钥匙串写入，页面关了也要等它写完、报出结果。
- **有终端连着时开前台服务**（`specialUse`），通知里显示几个终端已连接、有没有在传输，带「全部断开」；最后一个断开就停。传输都跑在终端的连接上，终端在服务就在，所以不另加 `dataSync` 类型（它在 Android 15 起每天限 6 小时，到点会被系统停掉）。第一次连接时申请通知权限，不给也照常连。上 Google Play 时要在 Play Console 写明 `specialUse` 的用途。
- **什么时候同步**（照核心 README，同电脑版和 iOS）：启动和回到前台（一分钟内只一次）、改了要同步的东西后停 5 秒（`status().hasChanges` 为真才排）、进后台前有改动就同步一轮；不定时轮询。进后台那一轮：有终端连着时前台服务在，进程不会被冻结，直接在进程里跑；没有就排一个 WorkManager 的加急任务（`SyncWorker`）撑到这一轮结束，最多约 3 分钟（Android 12 以下加急任务以前台服务跑，会短暂显示一条「正在同步…」的通知）；系统已经停掉 App 时，任务会重新打开核心，把该跑的那一轮跑完。任务调的是 `holdStarted()`，不是 `goingToBackground()`：后者会再要求保活，排进下一个任务，这一轮失败、改动还在时就一个接一个跑下去。出错只写在云同步页；要用户处理的（别处改了同步密码、被重置、被移出、一次删很多、登录被拒）弹一次提示、设置标签上有圆点，处理完之前不自动同步。位置只有 WebDAV 和 S3，WebDAV 密码、S3 Secret Key 和同步的密钥只进钥匙串（账户名同电脑版）；https 的证书由 Android 的 TrustManager 校验（`Tls.setUp` 加 `rustls-platform-verifier` 的 AAR）。
- **宽布局**（同 iOS 的后台管理式布局）：按窗口的可用宽度判断，不看设备型号：放得下 220 的侧栏加 400 的终端、且高度至少 480 时用宽布局（高度这条是安卓的取舍：手机横屏和大多数 iPhone 横屏一样留在标签布局），否则是手机的标签布局；折叠、展开、分屏、调窗口大小时在两者之间切换。两种外壳是同一棵树，页面在里面的位置不变，所以终端、文件、没填完的表单都留着。侧栏是菜单（状态、主机、终端、凭据、设置，可以收成 64 的图标栏，点图标栏上的 Logo 展开；同步要处理的事在侧栏底部的横幅，不弹提示）；凭据在宽布局里是侧栏的一页、设置里不再列，变窄时转到设置里的凭据列表，变宽再回来。「终端」页没有标签条：点一行在原处显示终端，左上角收起回到列表，列表下面是最近连接，启动时默认在这一页。工具开在终端旁边（320 宽，AI 助手 360），三栏放不下时侧栏临时收成图标栏，还放不下就隐藏，两栏都放不下时从终端下面拉出来，同手机。状态页的卡片网格每张至少 320 宽，详情放得下两张时分两栏。侧栏和标签栏都是自己画的，规则在 shell-rs 的 `design/mobile/layout.md`；标签栏只在四个页面的首页显示，再点一次当前标签回到顶部。
- **主机已有终端时先问**（同 iOS）：点主机、状态卡片和主机详情的「打开终端」都走 `AppModel.openTerminal`，这台主机在终端列表里已有终端（断开的也算）时先问是进入它还是新开一个，有好几个时逐个列出、标明状态（`OpenTerminalDialog`，盖在整个窗口上）；进入断开的只是显示它，不自动重连。Telnet 主机照旧说不支持，不问。
- **状态页只在有人看时连**（同 iOS）：列表、详情、进程、选择主机各算一个页面，最后一个关掉后连接再留 30 秒，进后台马上断开；连接用核心的 `watchHost`，不进「最近连接」、不重新探测系统；网络断的 15 秒后重连，要用户回答的（主机密钥、密码）在卡片上等。读数在主机上只跑一条 `sh -c '…'`，只读不写；磁盘和失败的服务每 30 秒读一次，详情（TCP、进程、服务）只在详情页或进程页开着时读。这些连接不算进前台服务：没人在看的连接不该耗电、耗流量，也不该挂一条通知。
- **配置码**（同电脑版和 iOS，格式在 shell-rs 的 `crates/shellrs-sync/FORMAT.md`）：开着同步的设备显示一段文本和它的二维码（白底黑码，深色模式下也是，纠错 M），里面是同步位置和登录密钥，用同步密码加密；另一台设备扫码或粘贴后只输同步密码。解开和加入都在核心里（`joinWithSetupCode`），App 只用 `isSyncSetupCode` 认出扫到的是不是配置码（别的二维码不理会）、用 `checkSyncSetupCode` 在问密码前说出问题。配置码等于登录信息：不进日志、不写成 data class，复制时标成敏感内容（Android 13 起剪贴板预览里不露出来）。扫码用 CameraX 加 ZXing，不用 Google 的扫码器或 ML Kit（依赖 Google 服务，许可证也不是开源的）；相机权限进扫码页时才要，拒绝了可以去系统设置里开，粘贴照常可用，没有相机的设备也能装（`uses-feature` 不是必需）。
- **两个渠道只差在更新上**：同一个 applicationId、同一把签名密钥，功能一样；不同的只有 `play` 和 `direct` 两个源码目录。Play 版不提示更新、不带任何下载安装包的代码和权限（Play 的政策：不许用 Play 以外的方式更新自己，`REQUEST_INSTALL_PACKAGES` 不能用来自更新），也不依赖 Play 的应用内更新库。
- **自更新**（`direct`，照电脑版的更新器）：清单的格式和签名同电脑版（shell-rs 的 `src/update`、`packaging/make-manifest.sh`）：`{manifest, signature}` 信封，minisign 签名，同样两把可信公钥；平台键 `android`，签名的可信注释是 `shellrs-android-manifest <渠道> <版本>`，防止把电脑版或别的渠道的清单拿来用。校验在核心里（`checkAndroidUpdate`，`crates/shellrs-mobile/src/update.rs`）：签名、注释、`schema`、比装着的新、分批发布（每台设备抽一次随机数记在本机）、`minimum_version`。App 再查下载的安装包：大小和 SHA-256 同清单，包名相同、签名历史里有装着的那把、`versionCode` 更大，才交给 `PackageInstaller`，系统还会再问用户一次。小米的手机（`Build.MANUFACTURER` 是 Xiaomi：MIUI、HyperOS，红米、POCO 也是）不用安装会话：它们会直接中止别的 App 提交的会话、什么都不显示（`STATUS_FAILURE_ABORTED`，App 里立刻是「安装已取消」），要用户关掉开发者选项里的「MIUI 优化」才行；所以在小米上用 `ACTION_VIEW` 打开下载的 APK（`UpdateFileProvider`，只开放 `cache/Updates/`），交给 MIUI 自己的安装程序。这样系统不回报结果：状态停在「已下载，轻点安装」，取消了再点一次就重新打开，装好时 App 被替换。debug 包加 `-Pshellrs.intentInstaller=true` 在别的设备上试这条路。启动和回到前台时看，6 小时最多一次；只在用户点了「更新」后下载，不在后台用流量；终端连着时提示里说更新会断开它们，终端页盖着时不弹。装不了的（`minimum_version` 比装着的高）只打开固定的 `https://shellrs.com/download`，不打开清单给的地址。下载在 `cacheDir/Updates`，启动时清掉不比装着的新的。Play Protect 没见过的 APK 会先建议扫描。Google 的 Android 开发者验证 2026-09-30 起在巴西、印尼、新加坡、泰国生效、之后推广到其他地区：经认证的设备上只装验证过的开发者的 App，Play 以外发布的要在 Android Developer Console 完成验证、登记这个 App，官网版发布前要办好。
- **AI 助手**（同电脑版，计划见 shell-rs 的 `docs/ai-assistant.md`；核心是 `crates/shellrs-assistant`，经 `shellrs-mobile` 用）：「启用 AI 助手」出厂关着，关着时按钮照样在、页面只说去设置。模型服务（接口类型、地址、模型）和 API Key 跟着同步，Key 只进钥匙串（`ai_key:<PublicId>`）；启用、默认模型、批准方式是这台设备自己的，批准方式的值同电脑版（`ask` / `approve_for_me` / `full_access`），出厂「帮我批准」，切到「完全访问权限」前确认。对话存在数据文件夹的 `assistant.db`，不同步。手机上只有「后台执行」（终端连接上另开一个通道，核心还没有「在终端中执行」），没有执行方式的设置。它是终端的工具之一：宽布局放在终端右边（360 宽），一次显示一个工具、按主机记；放不下时和手机上在终端下面的面板里。每个终端一份对话，第一条消息时开会话，挂在终端当时的连接上；换模型、终端重连后会话结束，下一条在同一个对话上重开（只接着存过的对话：一轮没存就结束的，下一条是新对话）。`read_terminal` 由 App 读 Termux 的屏幕回答（最后 N 行，折行接好；全屏程序给当前画面）。「插入终端」同电脑版：先 Ctrl+E Ctrl+U 清掉这一行再粘贴，全屏程序时不插，多行命令只在程序开了括号粘贴时插（不然每行都会被执行）。回答的 Markdown 用 mikepenz 的 multiplatform-markdown-renderer，不带它的图片模块，所以不加载任何图片；点链接先显示地址再打开。对话跟着最新的走，用户自己往上拖了就停在原处，回到底部再跟；写完的回答在第一次排版前就解析好 Markdown（不然先是空的再长出来，列表会停在问题那里），流式的文字和它写完后的回答是列表里同一项（`ChatModel.key`），往上翻着看时回答写完也不跳。键盘在 AI 助手里时，终端下面不显示终端的附加键（只在终端有焦点时显示）。
- **系统栏**：不要系统为导航按钮加的对比条（`isNavigationBarContrastEnforced = false`）：MIUI 在全面屏手势下会在标签栏下面画一条白的。手势条和按钮下面由各页面自己的颜色铺满（标签栏、表单的底色、终端的黑底）。状态栏和导航栏的图标跟着下面的颜色：深色外观或手机上开着终端时是浅色图标；窗口在外观改变时不重建，所以每次都重新设（`RootScreen` 的 `BarIcons`）。
- **回到前台、网络变了时检查每个终端的连接**（`checkAlive`）：在后台时被系统关掉的马上显示断开条；没回应的不主动断开，只是不显示延迟。
- **终端各自记着打开时的主机**（同电脑版）：编辑、删除主机不碰已打开的终端；重新连接时按保存的主机再连。断开的终端按 Enter 重连、按 Space 关闭，也有按钮。连着的终端只有「断开连接」，断开的同时从列表里去掉；自己断掉的（掉线、远端退出）留在列表里，菜单是「重新连接」和「关闭」。
- **文件开在终端的连接上**（同 iOS）：终端断开时 SFTP 会话放下、停在半路的那批记着，终端重连后自己续传。下载放在 `filesDir/Downloads/<主机文件夹>/<服务器上的完整路径>`，两台主机、两个文件夹里的同名文件不会相撞；点文件先在原处打开详情，不直接下载。文本（UTF-8、不超过 1 MiB）和图片在 App 里看，别的交给系统里能打开它的 App，类型认不出或没有 App 就提示分享；超过 20 MB 的预览先问。选来上传的文件先拷进 `cacheDir/Uploads`，那批结束或移出时删掉，启动时清掉上次留下的。
- 终端回滚 2000 行，黑底；程序经 OSC 52 只能写剪贴板、不能读；双指缩放改的是设置里的终端字号。外接键盘直接打进终端。
- **谁把软键盘叫出来**（同 iOS）：连上时，和用户进入一个连着的终端时（`AppModel.show`：列表、主机详情、「进入已打开的终端」、从标题切换），`TerminalSession.wantsKeyboard` 记下要键盘，终端页到了最前面（确认框、菜单都关了）再弹出；工具面板占着键盘的地方时、断开的终端、接着外接键盘时不弹，点一下终端照样弹。收起过的不再弹；只是界面重建（换布局、宽窗口换页再回来、回到 App）时照离开时的样子。离开终端时键盘跟着收起，不留在列表上。
- **终端的键盘从英文开始**：Android 只能给输入法提示（`TerminalView` 的 `EditorInfo.hintLocales`），理不理由输入法定。提示始终是英文，用户切换过的由输入法自己记：Gboard 按「App 加提示的内容」记着用户在这种提示下手动切换到的语言，下次照那次的来。提示本身不影响别处的输入框，用户手动切换才会。所以和 iOS 不同，切换过的语言是所有终端共用的，不是每个终端各记各的。试过由 App 记住每个终端上次的语言、换着提示：和 Gboard 自己记的打架，没切换过的终端也会变成拼音。`IME_FLAG_FORCE_ASCII` 和密码类型不用：Gboard 在终端的 `TYPE_NULL` 上不理它们，别的输入法可能因此打不了中文。
- **广告**（同 iOS，见 iOS 仓库的 `docs/ADS.md`）：两个渠道都有广告，「去除广告」内购以后在 Play 版上做（走 Google Play 结算，官网版用不了），在那之前广告下面没有「去除广告」。每处一条广告，单独占一节：手机上「主机」是横幅（标准 320×50，不把主机挤下去），宽窗口的「主机」、「终端」页（终端之后，没有终端时在下面）、宽窗口「状态」网格第一台主机之后（拿到广告才占这一格，没有广告时不留空格）、宽窗口没开终端时的开始页是原生广告；宽窗口的侧栏、手机上的「状态」、终端、文件、表单和设置里都不放。手机上终端盖在标签页上时，标签页上的广告不显示，免得看不见也算展示。原生广告的布局照 iOS：左边 120×120 的图片或视频，右边「广告」标记和广告主、标题、正文、行动按钮；AdChoices 标记由 SDK 放在广告视图的右上角，所以内边距放在广告视图外面，第一行给它留出位置。`AdsModel` 照 iOS 的：先走 Google 的 UMP（每次启动问一次，法律要求时弹同意书），`canRequestAds` 为真才启动 SDK；广告位出现时加载，原生广告最多显示一小时（Google 的要求），横幅由 SDK 按广告单元的设置刷新，失败后 60 秒内不再试；回到前台再问一次同意。不读广告 ID：清单里去掉 SDK 带来的 `AD_ID` 和 Privacy Sandbox 的 `ACCESS_ADSERVICES_AD_ID`（归因和 Topics 留着，相当于 iOS 的 SKAdNetwork），iOS 也不弹跟踪授权。设置里没有「广告隐私设置」（同 iOS；按 Google 的欧盟用户同意政策，法律要求的地区应能在 App 里改选择，这是有意不放，模型里重新打开同意书的 `showPrivacyOptions` 留着）。仓库里只有 Google 的测试 ID（`app/build.gradle.kts` 的 `GoogleTestAds`），debug 包永远是测试广告；release 包的真实 ID 由发布流程从 secrets 给（`-Pshellrs.admobAppId`、`-Pshellrs.bannerAdUnit`、`-Pshellrs.nativeAdUnit`），理由同 iOS：别人从仓库编出来的包碰不到这个 AdMob 账户。`-Pshellrs.noAds=true` 编出没有广告的包（fork、截图用）：不弹同意书、不启动 SDK。Google 的广告 SDK、UMP 和它们带来的 Play 服务不是开源的（Android SDK License），不进开源许可清单。
- **开源许可**（设置里已不列，同 iOS 1.0；页面和清单留着）：Gradle 依赖由 AboutLibraries 插件在构建时列出（`offlineMode`，构建时不联网；BOM 不列）；Rust crate、Termux 的副本、Simple Icons、JetBrains Mono 和 Lucide 由 `scripts/licenses.py` 列进 `licenses.json`，规则同 iOS：shellrs-mobile 在 arm64-v8a 和 x86_64 上的普通依赖，不含过程宏和 shell-rs 自己的 crate；可以选的（`MIT OR Apache-2.0`）列选用的那个，MIT 优先，没带许可证文件的取有标准全文的那个（MIT 的原文要写版权人，没有通用全文）。POM 列了几个许可证的照 Maven 的说法是任选其一，取法同上。离线时插件只给许可证的名字，全文取 `assets/license-texts`；加的 Gradle 依赖用了那里没有的许可证，`OpenSourceTest` 会挂，补上全文。升级依赖后重跑 `scripts/build-core.sh`，`licenses.json` 跟着改动一起提交。
- **图标**：自适应图标，底色是标志的底色，前景是标志的三笔（提示符、光标、RS），离中心最远处 30dp，在各家遮罩都保留的 66dp 圆里、圆形遮罩下也留着边；单色版给 Android 13 起的主题图标。标志改了重跑 `scripts/app_icon.py`（读 shell-rs 的 `assets/logo/shellrs.svg`）。
- **发布官网版**（`.github/workflows/release.yml`，照电脑版的发布流程）：改 `version.properties`（`versionName`，`versionCode` 加一），在 `CHANGELOG.md`（英文）和 `CHANGELOG.zh.md`（中文）同时写好给用户看的 `## [<versionName>]` 一节，提交后推送 tag `v<versionName>`（beta 是 `vx.y.z-beta.n`）。流程依次：核对 tag 和 `versionName` 一致、`versionCode` 比上一个发布的 tag 时大、检查两份日志中本版内容都非空且只出现一次，取英文版这一节作为 GitHub Release 和更新清单的说明；按 `core/core-revision` 检出 shell-rs、编核心，用发布密钥编 `assembleDirectRelease` 和 Play 版的 `bundlePlayRelease`，APK 或 AAB 的签名不是发布密钥（证书 SHA-256 写在 workflow 里）就停下；在 `release` 环境里人工批准后，用 minisign 签 APK、写 `SHA256SUMS`，传到 R2（`dl.shellrs.com/releases/android/<版本>/`），建 GitHub Release，**最后**才替换更新清单 `update/android/v1/<通道>.json`（`scripts/make-update-manifest.sh`）并清 CDN 缓存。清单里 APK 有两个下载地址：先 R2，下载失败时 App 接着试 GitHub Release（仓库是公开的，下载不用登录）。清单换了，用户就会来下载；发错的版本撤不回来，只能发新的。批准之前可以先从这次运行的 artifact 下载 APK 装上试。在 Actions 里手动运行（`gh workflow run release.yml`）只编当前提交、不发布，APK 也在 artifact 里。
  一次性准备（已做好）：环境 `release` 同电脑版，审批人是 since2006，只有 `v*` 的 tag 能用；仓库是公开的，GitHub 的环境审批在私有仓库要 Enterprise。仓库级 secrets 是发布密钥：`ANDROID_KEYSTORE`（keystore 文件的 base64）、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS`、`ANDROID_KEY_PASSWORD`（4096 位 RSA，别名 `since2006`，证书 SHA-256 `83:96:E0:B5:…:8E:E4`；Google Play 只收 2048 位以上的应用签名密钥），和 AdMob 的 `ADMOB_APP_ID`、`ADMOB_BANNER_AD_UNIT_ID`、`ADMOB_NATIVE_AD_UNIT_ID`（AdMob 里安卓应用 `com.shellrs.android` 的，和 iOS 的不是同一套；用 secret 是为了公开的日志里显示 `***`）。推送 tag 时三个都要设好、格式对、不是 Google 的测试 ID，否则编包前就停下；编完核对清单里的 App ID 和代码里的广告单元就是给的那几个。手动运行没设时用测试 ID，只给警告。环境 `release` 的 secrets 同电脑版：`MINISIGN_SECRET_KEY`、`MINISIGN_PASSWORD`（电脑版签更新清单的那把，App 信任的是同样两把公钥）、`R2_ACCOUNT_ID`、`R2_BUCKET`、`CF_ZONE_ID`（Cloudflare 后台能看到）、`R2_ACCESS_KEY_ID`、`R2_SECRET_ACCESS_KEY`（只能读写这个桶的 R2 令牌）、`CF_API_TOKEN`（只能清 shellrs.com 缓存的令牌）。GitHub 的 secrets 读不回来，电脑版仓库里那份也拿不出来：令牌在 Cloudflare 新建，minisign 私钥用离线备份。
  装着自己编的 debug 包的设备，第一次装官网版要先卸载：签名不同，装不上（卸载会删掉这台设备上的数据，开着云同步的会再同步回来）。**Google Play** 在同一个流程里：批准时 `publish` 和 `play` 两个任务一起批（各在 `release` 环境里，互不牵连，Play 拒收不影响官网版）。`play` 用 `scripts/play-upload.py`（只用 Python 标准库和 openssl，服务账号密钥不经过第三方 Action）把 AAB 传到 Play：beta 到 `PLAY_BETA_TRACK`（workflow 开头，现在是 `internal` 内部测试，改成 `alpha` 是封闭测试），正式版到 `production`，都是全量；R8 的 `mapping.txt` 一起传，Play 的崩溃报告能还原类名。更新说明取两份 CHANGELOG 这一节，转成纯文本，最多 500 字（超了截到句子结尾加「…」），只给商店详情里有的语言（en-* 用英文，zh-* 用中文）。应用还没在 Play 上发布过时，Play 只收草稿，脚本改成草稿上传并提示去 Play Console 发布；有的改动 Play 不让从 API 直接送审，也改成只提交并提示去 Play Console 送审。
  Play 的一次性准备（已做好）：Play 应用签名用的是我们自己的发布密钥（2026-12-01 用 Play Console 给的 PEPK 工具把 `since2006-release-key-2026.keystore` 加密上传，替换了 Google 10 月 31 日生成的那把），所以 Play 版和官网版签名相同，可以互相覆盖安装。服务账号：Google Cloud 里启用 Google Play Android Developer API、建服务账号、下载 JSON 密钥，在 Play Console「用户和权限」里邀请它的邮箱、给这个应用发布到测试轨道和正式版的权限；JSON 存在环境 `release` 的 `PLAY_SERVICE_ACCOUNT_JSON`。API 只能往已有的应用上传：应用一个包都没传过时，第一个 AAB 要在 Play Console 里手动传（用这次运行 artifact 里的 `play`）。
- **README 的截图**（`docs/screenshots/` 中文、`docs/screenshots/en/` 英文，手机 1080×2400、平板 2560×1600、密度 288）：在模拟器上拍，`-Pshellrs.noAds=true` 的包、浅色、状态栏用演示模式（9:41）。服务器是 `scripts/screenshot-server.py`（用法见文件开头）：十二台假主机，状态页读数会动，终端和文件是一个 Ubuntu 容器里的 `/srv/apps/api`（`scripts/screenshot-project.sh` 建，git 历史、日志都是固定的）；主机都经它的 SOCKS5 代理（`10.0.2.2:2300`）按名字连（`api.example`、`db.example`…），列表里显示的是名字，不是 `10.0.2.2:2301`。AI 助手的截图用它的模型服务（`http://10.0.2.2:2399/v1`，类型 OpenAI）：不管问什么，都跑两条 grep 查日志、回答支付回调的事，问题是中文就答中文。中文截图的主机名、分组名照 iOS 用中文。`adb shell input text` 打不了中文：主机名、分组名直接改数据文件夹里的 `shellrs.db`（普通 SQLite），要输入的中文用模拟器的 gRPC 接口（`EmulatorController/setClipboard`，端口和 token 在 `~/Library/Caches/TemporaryItems/avd/running/pid_*.ini`）放进模拟器的剪贴板再粘贴；Mac 的剪贴板要模拟器窗口到前台才会同步过去。
- 核心接口缺东西就改 shell-rs 的 `crates/shellrs-mobile`（单独提交、照那边的规矩测），再更新 `core/core-revision`、重跑 `scripts/build-core.sh`。
