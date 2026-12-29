# terminal：Termux 终端模拟器的副本

`src/main/java/com/termux/terminal` 和测试来自 [termux-app](https://github.com/termux/termux-app) 的 `terminal-emulator`，`src/main/java/com/termux/view` 和 `src/main/res` 来自它的 `terminal-view`，版本是 tag `v0.118.3`（提交 `5b657c6adf4304e5198951ce815fe0205dcac29c`）。这两个模块按 Apache License 2.0 发布（termux-app 的 `LICENSE.md` 把它们列为 GPLv3 的例外，代码源自 Android-Terminal-Emulator），全文在 `LICENSE`。

两个模块合成一个 Android library，命名空间 `com.termux.view`（`terminal-view` 的资源用它的 `R`）。

选这个 tag：之后的 master 加了 Sixel 和位图，模拟器开始依赖 `android.graphics`，单元测试就不能在普通 JVM 上跑了。

## 改了什么

改过的文件开头都有一段 `Modified by ShellRS` 的说明（Apache-2.0 第 4(b) 条）。

- **删掉** `JNI.java` 和 `src/main/jni/`：那是在伪终端里起本地 shell 用的，ShellRS 没有本地终端。
- **`TerminalSession.java` 重写**：上游的 final 类自己起进程、开读写线程。这里换成远程会话，对 `TerminalView` 保持它用到的公开方法（`write`、`writeCodePoint`、`updateSize`、`getEmulator`、剪贴板回调）：
  - 构造时传入 `Remote`，打字和尺寸变化交给它（App 转给核心的 `Terminal.write` / `resize`）；
  - 远程输出经 `feed(bytes, count)` 交给模拟器，再通知 client 刷新；
  - 模拟器一开始就建好（80 × 24），视图给出尺寸时再 resize，所以视图还没上屏时到的输出不丢。
- **`TerminalEmulator.java`**：OSC 52 改用 `java.util.Base64`（先去掉空白再用严格解码器，和 `android.util.Base64` 一样跳过换行、拒绝其他非 Base64 字符；MIME 解码器会把查询剪贴板的 `?` 解成空串、清空剪贴板），模拟器因此不依赖 Android，App 的 JVM 测试能直接喂字节、读屏幕。
  另加公开的 `isBracketedPasteMode()`：AI 助手把命令插入终端时，程序没开括号粘贴就不插多行命令（不然每行都会被执行）。
  程序用 DECSCUSR（`CSI 2/4/6 SP q`）要不闪的光标时就不闪；上游只取形状，照样闪。
- **`TerminalBuffer.java`、`TerminalRow.java`**：行被清掉后不再记着「自动折行」。上游的 `blockSet` 擦到行尾（`clear`、ED、EL）、`TerminalRow.clear` 把滚上去的行拿回来当空白行时，都不重置 `mLineWrap`。之后打在这一行的内容会在改尺寸重排、复制文字时和下一行接成一行；例如 `clear` 之前这一行是折过行的长行，旋转屏幕后两行就连在一起了。现在擦到行尾时清掉标记（同 xterm 的向右擦除），`clear` 也一并清掉。
- **`OperatingSystemControlTest.java`**：同样改用 `java.util.Base64`，上游因此停用的剪贴板用例打开了，并断言写进了剪贴板。
- **`TerminalRenderer.java`**：关掉字体的连字（`liga`、`calt`）。App 用的 JetBrains Mono 会把 `->`、`!=` 连成一个图形，终端里要一格一个字符。
- **`TerminalView.java`**：`onCreateInputConnection` 提示输入法从英文开始（`EditorInfo.hintLocales`）。
- **新增 `LineWrapTest.java`**：上面折行标记的三种情况。
- **新增 `CursorBlinkTest.java`**：光标什么时候闪、什么时候一直亮着。

其余文件和上游逐字节相同。升级上游时，拿新 tag 的这两个模块覆盖过来，再照上面几条重做。
