# ♟️ Kletka — 跨平台国际象棋分析工具

[![Latest Release](https://img.shields.io/github/v/release/AndreyKhrypach/Kletka?label=Latest%20Release&color=success&style=flat-square)](https://github.com/AndreyKhrypach/Kletka/releases/latest)
[![许可证：GPL v3](https://img.shields.io/badge/许可证-GPLv3-blue.svg?style=flat-square)](https://www.gnu.org/licenses/gpl-3.0)
[![平台](https://img.shields.io/badge/平台-Windows%20%7C%20Linux%20%7C%20macOS-lightgrey?style=flat-square)]()

## 🌐 **官方网站:** [https://andreykhrypach.github.io/Kletka/](https://andreykhrypach.github.io/Kletka/)

**阅读语言：**
[🇬🇧 English](README.md) |
[🇷🇺 Русский](README.ru.md) |
[🇨🇳 中文](README.zh.md)

---

**Kletka** 是一款跨平台国际象棋分析工具，支持 PGN 文件、变着、注释和 Stockfish 引擎。它具有现代可定制的界面，适用于 Windows、Linux 和 macOS。

## 📝 更新日志

详细更改历史请参阅 [CHANGELOG.md](CHANGELOG.md)。

---

## 🚀 功能特点

- 📁 打开、编辑和保存 PGN 文件
- 🧩 完整支持变着和注释
- 📚 **Polyglot 开局库** — 加载、浏览和 **编辑** 开局变着
- 📤 **将变例树导出为 Polyglot 开局库** — 保存个人棋路
- 🏗️ **从 PGN 文件创建 Polyglot 开局库** — 从成千上万的对局构建统计开局库
- 🚀 **多对局加载到 Polyglot 开局库** — 在 PGN 浏览器中选择对局，按 Enter — 开局库即时创建并加载（最多 10,000 个对局）
- 🧹 **批量清除 PGN 中的注释** — 流式处理大型文件（~1 GB 约 2.5 分钟），不加载到内存
- ⚙️ **JVM 动态内存分配** — 应用自动适应可用 RAM（4/8/16/32 GB）
- 🌳 **将 Polyglot 开局库导出为变着树** — 将 `.bin` 开局库转换为可完整导航的 PGN 树（已在 220,000+ 节点上验证）
- 📊 **PGN 浏览器中的「走法」列** — 表格现在显示 `ECO`，然后是 `走法`，取代原来的开局名称列
- 🔎 **按走法步数筛选对局** — 对局筛选新增 `走法` 字段
- 🗂️ **局面和对局使用独立文件夹** — 可在设置中配置；保存对话框会打开对应的文件夹
- 🏷️ **保存局面时保留元数据** — 棋手、赛事、日期和结果等标签会写入导出的 PGN（Ctrl+Shift+E）
- 🧭 **重建变着树** — 在着法记录中通过鼠标右键上下文菜单
- ♟️ **分析时引擎显示兵升变**
- 🈶 **CJK 字体提示** — 中文界面需要 Noto CJK（见 *文件编码与字体*）
- 🔍 使用 **Stockfish** (UCI 引擎) 进行局面分析
- 🎨 可定制的棋盘主题
- 📋 **复制局面** 为 FEN + ASCII 格式 (Ctrl+Shift+P)
- 💾 **将局面保存为 PGN** — 从对局中提取局面到题目文件（Ctrl+Shift+E）
- 🐛 **报告问题** — 通过 GitHub 的内置反馈表单（帮助菜单）
- 📦 **Debian、Ubuntu、Fedora、RHEL、openSUSE 软件包** — 一键安装
- 🌍 多语言支持：英语、俄语、中文
- 🖥️ 跨平台：Windows、Linux、macOS

---

## 📺 视频教程

我们在 YouTube 频道上的分步指南：

**Windows：**
- [Kletka 教程：Windows 安装](https://www.youtube.com/watch?v=OSaSA-Qm0GY)
- [Kletka 教程：Windows — 设置 Stockfish](https://www.youtube.com/watch?v=TWhIM4zsmIY)
- [Kletka 教程：如何使用 Polyglot 开局库](https://www.youtube.com/watch?v=QAz95CSiDy0)

**Linux：**
- [Kletka 教程：在 Linux 上安装](https://www.youtube.com/watch?v=NXeR6J0_rXA)
- [Kletka 教程：在 Linux 上设置 Stockfish](https://www.youtube.com/watch?v=m-qWoTGNIXg)

**macOS:**
- [Kletka 教程: 在 macOS 上安装](https://www.youtube.com/watch?v=JBtitIr7mF8)
- [Kletka 教程: 在 macOS 上设置 Stockfish](https://www.youtube.com/watch?v=v29AsFNnBEc)

---

## 💬 社区

- 🇷🇺 [Представляю Клетка — шахматный анализатор (Lichess blog)](https://lichess.org/@/KhrypachAndrey/blog/-/Qz4tM8oE)
- 🇬🇧 [Introducing Kletka — chess analyzer (Lichess blog)](https://lichess.org/@/KhrypachAndrey/blog/introduce-kletka-chess-analyzer/p73trA8b)

---

## 📚 开局库 (Polyglot)

Kletka 支持 **Polyglot 开局库** (`.bin` 文件)，让您可以交互式地探索和学习国际象棋开局 — 也可以创建您**自己的**棋路。

### 如何使用开局库：

1. 进入 **书籍 → 加载书籍**
2. 选择 Polyglot 书籍文件 (`.bin`)
3. 使用键盘浏览变着：
   - **↑ / ↓** — 在变着之间移动
   - **→ / Enter** — 选择变着
   - **←** — 返回上一位置

### 如何编辑开局库：

Kletka 允许您直接将走法添加到已加载的开局库中：

- 在棋盘上走一步 — 它会自动添加到开局库
- 按 **Alt+Z** — 撤销最后添加的走法
- **书籍 → 保存书籍** (Ctrl+Shift+S) — 将更改应用到 `.bin` 文件
- **书籍 → 卸载书籍** (Ctrl+Shift+C) — 卸载开局库
- 在 **BOOK** 模式下，黑方走法使用省略号显示：`1… e5`，而不是 `1. e5`。

### 将变例树导出为 Polyglot 开局库：

您可以将当前分析树导出为 Polyglot 开局库：

1. 分析或摆好一个带变着的局面
2. 进入 **书籍 → 导出为 Polyglot 开局库...**
3. 选择文件夹和文件名 — 开局库以 `.bin` 格式创建

树中的所有走法（主线 + 所有变着）都会进入开局库。转置和重复自动去重。

生成的开局库可以重新加载到 Kletka，也可以在 Stockfish、Leela、ChessBase、Scid、Arena 等兼容软件中使用。

### 从 PGN 文件创建 Polyglot 开局库：

从大型 PGN 数据库（例如 900,000 个对局）构建 **统计开局库**：

1. 进入 **书籍 → 从 PGN 创建开局库...**
2. 选择源 `.pgn` 文件和目标 `.bin` 文件
3. 应用程序解析每个对局（仅主线），为每一步累积胜/和/负统计信息，并写入 Polyglot 开局库。

这与 **“将变例树导出为 Polyglot”**（从单个分析对局创建个人棋路）不同。PGN 到开局库的功能从成千上万个真实对局构建 **统计开局库**。生成的开局库兼容 Stockfish、Leela、ChessBase、Scid 和 Arena。

### 多对局加载到 Polyglot 开局库：

无需中间对话框，快速从所选对局构建开局库：

1. 打开 PGN 浏览器（Ctrl+B）
2. 选择所需对局（最多 10,000 个）— 使用 Shift/Ctrl 或 Ctrl+A 全选
3. 按 **Enter**

系统在后台即时在临时文件夹中创建 Polyglot 开局库，并立即加载到 **BOOK** 模式。您可立即看到所有走法和开局变着 — 无需「另存为」对话框，无需额外点击。

创建开局库时会检查**三次重复**：对局在和棋点被截断，之后的走法不包含在内。

如果已加载的开局库有未保存的更改，将显示 **保存 / 不保存 / 取消** 对话框（临时开局库总是显示提示）。

### 将 Polyglot 开局库导出为变着树：

**必须先加载 Polyglot 开局库**。Kletka 在此对话框中不会请求 `.bin` 文件 — 它转换当前已打开的开局库。

1. 加载开局库：**书籍 → 加载书籍** 并选择 `.bin` 文件
2. 进入 **书籍 → 将书籍另存为 PGN...**
3. 选择目标文件夹和文件名

转换在后台线程执行并显示进度指示器。完成后 Kletka 只提示文件已保存 — 仅此而已。**PGN 文件不会自动打开：** 程序仍停留在 BOOK 模式并使用同一个已加载的开局库，直到您自己打开保存的文件（**文件 → 打开**）。生成的 `.pgn` 会以普通变着树的形式在着法记录模式中打开。

转换参数：分支宽度 10，每行上限 60 个半回合，每个根变着的节点预算 200,000，检测转置。220,000 节点的开局库可转换为普通树，而 `bin → pgn → bin` 往返转换不丢失任何数据。

### PGN 复制按钮：

着法记录下方有两个按钮，可将整个变着树复制为 PGN 文本 — 便于快速转发、发送给他人或粘贴到文档中：

- **复制 PGN** — 纯文本 PGN（棋子用字母：`Nf3`、`Qxd5`）
- **复制 PGN (Unicode)** — 相同 PGN，但用 Unicode 棋子符号代替字母（`♘f3`、`♕xd5`），适用于目标文本更适合图形记谱的场合

两个按钮对任何已打开的树都有效 — 无论是已分析的对局，还是您刚从 Polyglot 开局库保存的树。

#### 大型树的着法记录

- 超过 **5,000 个节点** 时，着法记录切换为惰性（「窗口式」）模式：打印从根到当前走法的路径，以及该路径每个节点上备选变着的预览。
- **▼ 还有 20** 向前扩展窗口；5,000 节点以内的对局仍和以前一样完整渲染。
- 变着列表带树形缩进（`├─` / `└─`）和指向父走法的垂直引导线；`▸` 展开变着尾部（最多 8 步），点击走法可导航，`(+N)` 打开变着选择对话框。
- 即使选择了根部的备选分支，主线仍以粗体高亮。
- 着法记录自动跟随当前走法滚动，视口留出 20% 的余量。
- **在着法记录上右键 → 重建变着树** — 根据当前 PGN 重新构建树。
- 深层嵌套：变着窗口一次显示一层 — 更深的支线通过导航到达。

**限制：** 对于超过 5,000 节点的树，PGN 不会在每次更改时从树重建。在此类树中所做的注释只有通过显式**保存**才会写入文件。在 BOOK 模式下注释被禁用。

### 书籍的系统要求

Kletka 的开局书功能需要以下环境：

- **Java 17 LTS**（推荐使用 Liberica Full JDK）
- JVM 参数（通过启动器运行时自动应用）：

```
--add-opens java.base/sun.nio.ch=ALL-UNNAMED
--add-opens java.base/sun.misc=ALL-UNNAMED
```

**注意：** 如果您从命令行运行 Kletka，请使用：

```bash
java --add-opens java.base/sun.nio.ch=ALL-UNNAMED --add-opens java.base/sun.misc=ALL-UNNAMED -jar Kletka-1.9.0.jar
```

这些参数对于使用内存映射文件进行快速 Polyglot 开局库操作是必需的。

**内存：** Kletka 使用 JVM 动态内存分配 — `-XX:MaxRAMPercentage=70.0` 和 `-XX:InitialRAMPercentage=20.0`，而不是固定的 `-Xmx`。应用自动适应可用 RAM，无需任何配置。从大型 PGN 文件创建 Polyglot 开局库时，可能会显示内存不足警告 — 根据文件中的对局数量进行估算。

**要求：** 对于超过 500,000 个对局的数据库，建议 **≥ 8 GB RAM**。

**测试配置 (1.9.0)：** 本次发布在 16 GB RAM 的机器上（Windows 与 Debian Linux）进行了测试。在内存更少的系统上，应用仍使用动态堆分配（`MaxRAMPercentage=70`），但此类配置未纳入本次发布的测试范围 — 处理大型 PGN 文件时可能会出现内存不足警告或性能下降。

### 技术细节：内存映射文件

Kletka 使用 **内存映射文件** (`MappedByteBuffer`) 实现极快的 Polyglot 开局库操作，即使在 HDD 上也是如此。

**重要提示：** 只要存在引用，内存映射字节缓冲区就**不会**被 JVM 垃圾回收器释放。为了让您在 Kletka 运行时能够**删除、移动或替换**开局库文件，应用程序会显式调用：

```
sun.misc.Unsafe.invokeCleaner(mappedByteBuffer);
```

这会立即释放操作系统级别的文件锁定。

**这对您意味着什么：**
- ✅ 卸载开局库后可以安全地**删除**和**移动** `.bin` 文件
- ✅ 可以将开局库文件**替换**为新文件
- ✅ 在 Windows 上不会再出现"文件被另一个进程占用"的错误

### Linux：Wayland 焦点修复

在 Debian Trixie / Ubuntu 24.04+ / Fedora 41+ 上使用 Wayland 时，对话框可能无法获得焦点（键盘可以工作，但鼠标无法工作）。
这是已知的 JavaFX 17 bug，跟踪于 [JDK-8353643](https://bugs.openjdk.org/browse/JDK-8353643)。

我们在 Kletka 中修复了它：

- 将 ListView 替换为 VBox + Button（ListView 虚拟化与 Wayland 冲突）。

- 使用 Modality.NONE + 场景根节点上的 setMouseTransparent(true) 绕过 GNOME 的焦点窃取防护（Focus Stealing Prevention）。

- 移除了对 -Djdk.gtk.version=2 标志的依赖（现在支持纯 GTK 3 + Wayland）。

结果：对话框现在在 Wayland 上的工作方式与 Windows/macOS 完全相同 — 不再需要按 Tab 的临时解决方案。

这是已知的 JavaFX + Wayland bug，跟踪于 [JDK-8353643](https://bugs.openjdk.org/browse/JDK-8353643)。

---

### 推荐书籍：

为获得最佳效果，我们推荐使用 **`uho-pohl.bin`** 开局库，其中包含大量高质量的开局变着。

### 如何获取 Polyglot 书籍：

您可以从官方 Polyglot 书籍仓库下载免费的开局库：
🔗 **[Polyglot Books Repository](https://github.com/ChrisWhittington/polyglot-books)**

其他热门来源：
- [UHO-Pohl openings](https://www.chessdb.com/) — 高质量开局数据库
- [ChessTempo's Polyglot books](https://www.chesstempo.com/)
- 使用 Polyglot 格式创建自己的书籍

---

## ⚡ 性能

- **PGN 索引** — 900,000 个对局约 50 秒（加速 21 倍）。
- **批量处理** — 删除/插入 100,000 个对局明显更快（2 倍）。
- **加载复杂对局** — 变着命名算法加速 5–6 倍。
- **批量清除注释** — 流式处理 ~1 GB PGN（900,000 个对局）约 2.5 分钟，不加载到内存。
- **JVM 动态内存** — 使用 `-XX:MaxRAMPercentage=70.0` 替代固定的 `-Xmx4g`：应用适应可用 RAM（4/8/16/32 GB）。

---

## 🔄 自动更新检查

启动时，Kletka 向 GitHub API 发送一个 HTTPS 请求以检查新版本。如果有可用更新，顶部菜单会出现 🔄 图标。点击后打开发布页面。

- 匿名：只发送 User-Agent（Kletka-UpdateChecker）和 IP 地址（与任何 HTTPS 请求一样）。

- 不收集任何个人数据。

- 也可以手动检查：帮助 → 检查更新。

---

## 📋 复制局面 (FEN + ASCII)

您可以将当前局面以方便的格式复制到剪贴板 — **FEN** 加上 **ASCII 图表**：

- 菜单：**编辑 → 复制局面**
- 快捷键：**Ctrl+Shift+P**

这适用于：

- 在聊天、论坛或 issue 跟踪器中分享局面
- 与 AI 助手一起分析局面
- 在文本文件中记录局面

输出包含第一行的 FEN 和下方的 ASCII 图表，包裹在 Markdown 代码块中以便粘贴。

---

## 🐛 macOS 上的已知问题

### 拖放：棋子被"抓角"

**症状：**
- 棋子视觉上被抓角，而不是中心。
- 要完成走子，需要将鼠标拖到目标格子的角落。
- 放下后，光标可能会消失，直到鼠标进入菜单区域。

**原因：**
JavaFX 已知 bug **JDK-8333919** — 在 macOS 上忽略 `dragViewOffsetX/Y`。

**修复：**
已在 **JavaFX 23** 中修复（需要 **JDK 21+**）。
Kletka 当前使用 **Java 17** + **JavaFX 17**。

**解决方法：**
- 使用 **click-to-move**（点击棋子 → 点击目标格）代替拖放。
- 或者等待 Kletka 迁移到 **JDK 25** + **JavaFX 25**（计划在未来版本中）。

**状态：**
将在迁移到 JDK 25 + JavaFX 25 时修复（计划在未来版本中）。

---

## 🖥️ 截图

### 快速预览

<table>
  <tr>
    <td><img src="screenshots/zh/Main_zh.png" width="400" alt="主界面"></td>
    <td><img src="screenshots/zh/Browser_zh.png" width="400" alt="PGN 浏览器"></td>
  </tr>
  <tr>
    <td><em>主界面</em></td>
    <td><em>PGN 浏览器</em></td>
  </tr>
  <tr>
    <td><img src="screenshots/zh/book_open_zh.png" width="400" alt="打开 Polyglot 开局库"></td>
    <td><img src="screenshots/zh/book_loaded_zh.png" width="400" alt="已加载的 Polyglot 开局库"></td>
  </tr>
  <tr>
    <td><em>打开 Polyglot 开局库</em></td>
    <td><em>已加载的 Polyglot 开局库</em></td>
  </tr>
</table>

---

## 🖥️ 完整尺寸

<img src="screenshots/zh/Main_zh.png" alt="主界面">

<img src="screenshots/zh/Browser_zh.png" alt="PGN 浏览器">

<img src="screenshots/zh/book_open_zh.png" alt="打开 Polyglot 开局库">

<img src="screenshots/zh/book_loaded_zh.png" alt="已加载的 Polyglot 开局库">

---

## ⚙️ 设置与配置文件位置

### 局面和对局的文件夹

**设置**中有两个独立的目标文件夹：

- **局面文件夹** — *将局面保存为 PGN* 的默认文件夹（Ctrl+Shift+E）
- **对局文件夹** — 保存和导出对局的默认文件夹

保存对话框会打开与内容类型匹配的文件夹，因此局面和对局不再混在同一个目录中。

### 配置文件位置

| 操作系统 | 路径 | 大小写 |
|---|---|---|
| Windows | `%APPDATA%\Kletka\config.properties` | `Kletka` |
| Linux | `~/.config/kletka/config.properties` | `kletka`，小写 |
| macOS | `~/Library/Application Support/Kletka/config.properties` | `Kletka` |

在 Linux 上目录以小写字母创建 — 这与代码一致且是有意为之（重命名会导致现有用户丢失设置）。

### 语言切换

界面语言在**应用重启后**生效。运行时（动态）语言切换已被有意移除；受支持的流程是在设置中更改语言后重启 Kletka。

### 开局识别

对于已加载的局面或手动摆放的局面，**不会**识别开局（ECO）：没有起始局面检查，因此任意局面永远不会被标记为某个开局名称。

## 🔤 文件编码与字体

### PGN 编码

- PGN 文件以 **UTF-8** 读取。
- 对于 ChessBase 生成的文件（Windows-1251）有**编码自动检测**，已在 **1.8.1** 中修复。
- 问题症状：西里尔字母显示为 `???` 或乱码。如果仍然出错 — 请在问题报告中附上文件的一小段并说明您的操作系统。

### CJK 字体

中文界面需要 CJK 字体。在 Debian/Ubuntu 上缺少时，字符会显示为「方块」：

```bash
sudo apt install fonts-dejavu-core fonts-noto-cjk
```

### 区域设置 (Locale)

在 Linux 上请确保区域设置为 UTF-8（`LANG=ru_RU.UTF-8`、`en_US.UTF-8` 或 `zh_CN.UTF-8`）。非 UTF-8 区域设置可能破坏文本渲染。

## 📦 安装

### Windows
从 [Releases](https://github.com/AndreyKhrypach/Kletka/releases) 页面下载 `Kletka.exe` 并运行安装程序。

### macOS
从 [Releases](https://github.com/AndreyKhrypach/Kletka/releases) 页面下载 `Kletka.dmg`，打开并将 `Kletka.app` 拖入 `Applications`（应用程序）文件夹。

- **Apple Silicon (M1/M2/M3... MacBook Air/Pro)：** `Kletka-1.9.0-air.dmg`
- **Intel (x86_64)：** `Kletka-1.9.0-intel.dmg`

⚠️ macOS 重要提示：安装新版本前，请从 Applications 中删除旧版「Kletka」。由于 macOS 处理 app bundle 的方式，覆盖安装可能导致设置或文件关联出现问题。

**未签名的应用 /「Kletka 已损坏，无法打开」：** 该构建未经过公证，因此 macOS 会在首次启动时阻止它。请在 **系统设置 → 隐私与安全性 → 仍要打开** 中允许一次，或手动移除隔离标记：

```bash
xattr -d com.apple.quarantine /Applications/Kletka.app
```

### Linux (Debian/Ubuntu)
从 [Releases](https://github.com/AndreyKhrypach/Kletka/releases) 页面下载 `kletka.deb`

```bash
sudo dpkg -i kletka*.deb
```

### Linux (Fedora / RHEL / Rocky / Alma / openSUSE)
从 [Releases](https://github.com/AndreyKhrypach/Kletka/releases) 页面下载 `kletka.rpm`

```bash
sudo dnf install kletka*.rpm
```

## 🛠️ 从源码构建

### 环境要求
- **Java 17** (推荐 Liberica Full JDK) — 从 [BellSoft](https://bell-sw.com/pages/downloads/#/java-17-lts) 下载
- **Maven** — 通过 `brew install maven` (macOS) 或 `sudo apt install maven` (Linux) 安装

### 开发时的重要 JVM 参数

在 IDE 中运行时，请添加以下 VM 选项：

```
--add-opens java.base/sun.nio.ch=ALL-UNNAMED
--add-opens java.base/sun.misc=ALL-UNNAMED
```

这可以确保在开发期间完全支持 Polyglot 书籍功能。

```bash
git clone https://github.com/AndreyKhrypach/Kletka.git
cd Kletka
mvn clean package
```

### 特定平台构建

```bash
# Windows
mvn clean package -P windows

# Linux (Debian)
mvn clean package -P linux-debian

# Linux (Ubuntu)
mvn clean package -P linux-ubuntu

# Linux (Fedora / RHEL / openSUSE)
mvn clean package -P linux-rpm

# macOS
mvn clean package -P mac
```

RPM 构建注意事项：构建机器上必须安装 rpm-build：

```bash
sudo dnf install rpm-build
```

---

## 🧠 配置 Stockfish

Kletka 使用 Stockfish UCI 引擎进行分析。您需要单独安装它。

### Windows

1. 从官方网站下载 Stockfish：https://stockfishchess.org/download/
2. 解压归档文件
3. 在 Kletka 中，进入 **引擎 → 配置引擎** 并选择 `stockfish.exe` 文件

### Linux (Debian/Ubuntu)

```bash
sudo apt install stockfish
```

然后在 Kletka 中，进入 **引擎 → 配置引擎** 并选择 stockfish 二进制文件。

### Linux (Fedora / RHEL)

```bash
sudo dnf install stockfish
```

然后在 Kletka 中，进入 **引擎 → 配置引擎** 并选择 stockfish 二进制文件。

### macOS

```bash
brew install stockfish
```

然后在 Kletka 中，进入 **引擎 → 配置引擎** 并选择 stockfish 二进制文件。

---

## 🧑‍💻 面向开发者

- **`BookToPgnConverter`** — 流式 Polyglot→PGN 转换器：宽度 10，上限 60 个半回合，每个根变着的节点预算 200,000，检测转置。`bin → pgn → bin` 往返无损失。
- **`LongLongMap`** — 紧凑的开放寻址哈希表 `long → long`，在热点路径中替代 `HashMap<Long, Long>`。
- **代码清理：** 140 个编译器警告 → 7 个（其余为有意保留）；移除了未使用的语言键。
- **语言切换**在重启后生效 — 动态切换已被有意移除。
- **SQLite 的设置占位符**已标记为 2.0 的预留。
- **着法记录处理链：** `PgnFileBrowser.loadGame` / `editSelectedGame` 不再调用 `PgnParser.parse()`（头部通过逐行扫描读取）；树只在 `parseToGameTree` 中构建一次。`plyCount` 取自 `[PlyCount]` 头部，缺失时取主线的长度。`nodeUuid` 由 `AtomicLong` 计数器生成（16 位十六进制），替代 `UUID.randomUUID()`。`MoveParser` 改为手动解析 SAN（每步不再使用 `Pattern.compile` / `replaceAll`），并避免在 `log.trace` 参数中提前调用 `board.getFen()`。`HashUtils` 在解析线程中计算；诊断计时改为 `debug` 级别。

## 📄 许可证

本项目采用 GNU General Public License v3.0 许可证。
详见 [LICENSE](https://github.com/AndreyKhrypach/Kletka/blob/master/LICENSE)。

---

## 👨‍💻 作者

Andrey Khrypach

---

## ⭐ 支持

如果您喜欢这个项目，请在 GitHub 上给它一个星标！