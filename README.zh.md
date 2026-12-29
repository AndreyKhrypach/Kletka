# ♟️ Клетка（Kletka）— 跨平台国际象棋分析器

[![最新版本](https://img.shields.io/github/v/release/AndreyKhrypach/Kletka?label=%E6%9C%80%E6%96%B0%E7%89%88%E6%9C%AC&color=success&style=flat-square)](https://github.com/AndreyKhrypach/Kletka/releases/latest)
[![许可证：GPL v3](https://img.shields.io/badge/%E8%AE%B8%E5%8F%AF%E8%AF%81-GPLv3-blue.svg?style=flat-square)](https://www.gnu.org/licenses/gpl-3.0)
[![平台](https://img.shields.io/badge/%E5%B9%B3%E5%8F%B0-Windows%20%7C%20Linux%20%7C%20macOS-lightgrey?style=flat-square)]()

## 🌐 **网站：** [https://andreykhrypach.github.io/Kletka/](https://andreykhrypach.github.io/Kletka/)

**其他语言：**
[🇬🇧 English](README.md) |
[🇷🇺 Русский](README.ru.md) |
[🇨🇳 中文](README.zh.md)

---

**Клетка（Kletka）** 是跨平台的国际象棋分析工具，支持 PGN 文件、变着、注释和 Stockfish 引擎。界面现代且可自定义，支持 Windows、Linux、macOS。

## 📝 更新日志

详细变更历史见 [CHANGELOG.zh.md](CHANGELOG.zh.md)。

---

## 🚀 功能

- 📁 打开、编辑和保存 PGN 文件
- 🗄️ **Kletka 数据库 `.kbf`（SQLite）** — PGN → 数据库转换（`Ctrl+I`）、SQL 搜索与排序、软删除、紧凑走法编码
- 📦 **`.kba` 归档** — 用 zstd 压缩 `.kbf` 数据库，并带 SHA-256 校验解包
- 📥 **大型 PGN 自动转换** — 超过 2 GiB 或 150 万局的文件在打开时自动转为 `.kbf`，而不是加载到内存
- 🆕 **文件 → 新建…（`Ctrl+Shift+N`）** — 创建空的 `.kbf` 数据库或空 `.pgn` 文件
- 🧭 **统一的 文件 → 打开…（`Ctrl+O`）** — `.pgn / .klt / .kbf / .bin / .kba` 一个对话框搞定
- 🔗 **现成数据库** — [KletkaGigaBase](https://github.com/AndreyKhrypach/KletkaGigaBase)：1350 万局，单个 `.kba` 归档
- 🧩 完整支持变着与注释
- 📚 **Polyglot 开局库** — 加载、浏览并**编辑**开局变着
- 📤 **将变例树导出为 Polyglot 开局库** — 建立个人开局棋路
- 🏗️ **从 PGN 文件创建 Polyglot 开局库** — 基于数千局构建统计开局库
- 🚀 **多对局加载到 Polyglot 开局库** — 在 PGN 浏览器中选择对局，按 Enter — 开局库即时创建并加载（最多 10 000 局）
- 🧹 **批量清除 PGN 注释** — 流式处理大文件（约 1 GB / 约 2.5 分钟），不加载到内存
- ⚙️ **JVM 动态内存分配** — 应用自动适应可用 RAM（4/8/16/32 GB）
- 🌳 **将 Polyglot 开局库导出为变例树** — 把 `.bin` 转成完整可导航的 PGN 树（已在 22 万+ 节点上测试）
- 📊 **PGN 浏览器的「走法」列** — 表格显示 `ECO`，然后是 `走法`，取代原来的开局名称列
- 🔎 **按走法步数筛选对局** — 对局筛选新增 `走法` 字段
- 🗂️ **局面与对局的独立文件夹** — 可在设置中配置；保存对话框会打开对应文件夹
- 🏷️ **保存局面时保留元数据** — 棋手、赛事、日期和结果都写入导出的 PGN（`Ctrl+Shift+E`）
- 🧭 **重建变着树** — 在着法记录中右键上下文菜单
- ♟️ 分析时引擎显示**兵升变**
- 🈶 **CJK 字体说明** — 中文界面需要 Noto CJK（见 *编码与字体*）
- 🔍 使用 **Stockfish**（UCI 引擎）分析局面
- 🎨 可自定义棋盘主题
- 📋 **复制局面** 为 FEN + ASCII 图（`Ctrl+Shift+P`）
- 💾 **将局面保存为 PGN** — 把对局中的局面提取为题目文件（`Ctrl+Shift+E`）
- 🐛 **报告问题** — 通过 GitHub 的内置反馈表单（帮助菜单）
- 📦 **Debian、Ubuntu、Fedora、RHEL、openSUSE 安装包** — 一键安装
- 🌍 多语言：中文、英语、俄语
- 🖥️ 跨平台：Windows、Linux、macOS

---

## 📺 视频教程

YouTube 频道上的分步指南：

**Windows：**
- [Клетка 教程：Windows 安装](https://www.youtube.com/watch?v=OSaSA-Qm0GY)
- [Клетка 教程：Windows — 配置 Stockfish](https://www.youtube.com/watch?v=TWhIM4zsmIY)
- [Клетка 教程：如何使用 Polyglot 开局库](https://www.youtube.com/watch?v=QAz95CSiDy0)

**Linux：**
- [Клетка 教程：Linux 安装](https://www.youtube.com/watch?v=NXeR6J0_rXA)
- [Клетка 教程：Linux — 配置 Stockfish](https://www.youtube.com/watch?v=m-qWoTGNIXg)

**macOS：**
- [Клетка 教程：macOS 安装](https://www.youtube.com/watch?v=JBtitIr7mF8)
- [Клетка 教程：macOS — 配置 Stockfish](https://www.youtube.com/watch?v=v29AsFNnBEc)

---

## 💬 社区

- 🇷🇺 [Представляю Клетка — шахматный анализатор (Lichess blog)](https://lichess.org/@/KhrypachAndrey/blog/-/Qz4tM8oE)
- 🇬🇧 [Introducing Kletka — chess analyzer (Lichess blog)](https://lichess.org/@/KhrypachAndrey/blog/introduce-kletka-chess-analyzer/p73trA8b)

---

## 🗄️ Kletka 数据库（`.kbf` / `.kba`）

自 **2.0.0** 起，Клетка（Kletka）将对局存储在自有数据库格式中 —— 扩展名为 `.kbf` 的普通 SQLite 文件 —— 而不再依赖扁平 PGN 索引。

### 现成数据库（KletkaGigaBase）

- 📦 仓库：**https://github.com/AndreyKhrypach/KletkaGigaBase**
- ⬇️ 下载：**https://github.com/AndreyKhrypach/KletkaGigaBase/releases/tag/2026-IV**

| | |
|---|---|
| 文件 | `KletkaGigaBase2026-IV.kba` |
| 对局数 | 13 479 096 |
| 大小 | 2 022 498 678 字节（1.88 GiB），单分卷 |
| SHA-256 | `b5a3d9527c751153e373477e462b110d9e9e0cfaf1b9f78033f5abb8a08b5628` |
| 来源 | Lumbra's Gigabase OTB Complete，2026-12-01 |
| 数据许可 | **CC BY-NC 4.0** — 仅限非商业使用，须署名：Lumbra |

该数据库**不包含**在 Клетка 的发行包（exe/deb/rpm）中，仅通过该仓库分发。解包需要约 7.6 GiB 可用空间。

### 将 PGN 转换为数据库

1. 菜单 **数据库 → 将 PGN 转换为 .kbf 数据库…**（`Ctrl+I`）—— 或直接打开大于 2 GiB / 150 万局的 PGN：
   它会自动转换，而不是加载到内存。
2. 进度显示各阶段：导入对局 → 创建索引（12 个索引，逐步）→ `ANALYZE` → `VACUUM`。
3. 数据库创建在 `.pgn` 旁边，命名为 `<名称>.kbf`。若同名数据库已存在，则拒绝转换并显示路径 ——
   请自行重命名、移动或删除它。

### 使用数据库

- **文件 → 打开…**（`Ctrl+O`）在一个对话框中打开 `.pgn / .klt / .kbf / .bin / .kba`；窗口标题显示
  `[PGN] file.pgn` 或 `[DB] file.kbf`。
- 搜索与排序以 SQL 查询执行：棋手（白方 / 黑方 / 任一方）、结果、年份、走法数、ECO 范围、
  双方评分（支持交换颜色）、赛事、开局。
- 复制/粘贴双向可用：PGN → 数据库，数据库 → PGN。
- **文件 → 新建…**（`Ctrl+Shift+N`）创建空的 `.kbf` 数据库或空 `.pgn`。
- 删除对局为软删除（`deleted = 1`）—— 行仍保留在文件中。
- 菜单 **数据库 → 打开 KletkaGigaBase**（`Ctrl+G`）打开设置中指定文件夹（「KletkaGigaBase 文件夹」）里的
  数据库，选择最新的 `KletkaGigaBase*.kbf`。

### `.kba` 归档

- **数据库 → 压缩数据库…** — `VACUUM INTO` + zstd（19 级快 / 22 级最大）。分卷按 2 GiB **压缩后**数据切分，
  因此归档可满足 GitHub 2 GiB 的附件限制。
- **数据库 → 解包数据库…** — 逐卷校验大小与 SHA-256，并还原 `.kbf`。
- 命令行：`Kletka --import file.pgn`、`--pack file.kbf [out.kba]`、`--unpack file.kba [out.kbf]`。

格式规范：[KBF-spec.md](KBF-spec.md)。

---

## 📚 开局库（Polyglot）

Клетка 支持 **Polyglot 开局库**（`.bin` 文件），可交互式研究开局并构建自己的棋路。

### 如何使用开局库：

1. **书籍 → 加载开局库**
2. 选择 Polyglot 开局库文件（`.bin`）
3. 用键盘浏览变着：
   - **↑ / ↓** — 在变着之间移动
   - **→ / Enter** — 选择变着
   - **←** — 返回上一个局面

### 如何编辑开局库：

- 在棋盘上走一步 — 自动加入开局库
- **Alt+Z** — 撤销最后添加的走法
- **书籍 → 保存开局库**（`Ctrl+Shift+S`）— 写入 `.bin`
- **书籍 → 清空开局库**（`Ctrl+Shift+C`）— 卸载开局库
- 在 **BOOK** 模式下，黑方走法用省略号显示：`1… e5`，而不是 `1. e5`。

### 将变例树导出为 Polyglot 开局库：

1. 分析或摆放一个带变着的局面
2. **书籍 → 导出为 Polyglot 开局库...**
3. 选择文件夹和文件名 — 开局库以 `.bin` 格式创建

树中的所有走法（主线 + 所有变着）都会进入开局库，转置和重复自动去重。
生成的开局库可重新加载到 Клетка，也可用于 Stockfish、Leela、ChessBase、Scid、Arena。

### 从 PGN 文件创建 Polyglot 开局库：

1. **书籍 → 从 PGN 创建开局库...**
2. 选择源 `.pgn` 和目标 `.bin`
3. 程序解析每一局（仅主线），为每个走法累计胜/和/负统计，并写入 Polyglot 开局库。

与**将变例树导出为开局库**（基于一局分析建立个人棋路）不同，这里构建的是基于数千局真实对局的
**统计开局库**。

### 多对局加载到 Polyglot 开局库：

1. 打开 PGN 浏览器（`Ctrl+B`）—— 可以是 `[PGN] file.pgn` 或 `[DB] file.kbf`
2. 选择需要的对局（最多 10 000 局）—— 用 Shift/Ctrl，或 `Ctrl+A` 全选
3. 按 **Enter**

系统在后台即时于临时文件夹创建 Polyglot 开局库并立刻加载到 **BOOK** 模式 —— 没有「另存为」对话框，
没有多余点击。

创建开局库时会检查**三次重复**：对局在发生和棋处截断，之后的走法不包含在内。若已加载的开局库有未保存
更改，会弹出 **保存 / 不保存 / 取消** 对话框（临时开局库总是询问）。

### 将 Polyglot 开局库导出为变例树：

**必须先加载一个 Polyglot 开局库** —— 此对话框不会询问 `.bin`，而是转换当前已打开的开局库。

1. 加载开局库：**书籍 → 加载开局库**，选择 `.bin`
2. **书籍 → 将书籍另存为 PGN…**
3. 选择目标文件夹和文件名

转换在后台线程进行并显示进度。完成后 Клетка 只提示文件已保存。**PGN 文件不会自动打开**：程序仍停留在
BOOK 模式、保持同一开局库，直到您自己打开保存的文件（**文件 → 打开**）。

转换参数：分支宽度 10，每行上限 60 个半回合，每个根变着的节点预算 200 000，检测转置。22 万节点的开局库
可转换为普通树；`bin → pgn → bin` 往返不丢失数据。

### 复制 PGN 按钮：

着法记录下方有两个按钮，把整棵变例树复制为 PGN 文本：

- **复制 PGN** — 纯文本 PGN（棋子用字母：`Nf3`、`Qxd5`）
- **复制 PGN (Unicode)** — 相同内容但使用 Unicode 棋子符号（`♘f3`、`♕xd5`）

两个按钮适用于任何已打开的树 —— 分析过的对局，或刚从 Polyglot 开局库保存的树。

#### 大树的着法记录

- 超过 **5 000 个节点**时，着法记录切换到惰性（「窗口式」）模式：打印从根到当前走法的路径，
  以及该路径每个节点上备选变着的预览。
- **▼ 还有 20** 向前扩展窗口；5 000 节点以内的对局仍完整渲染。
- 带树形缩进的变着列表（`├─` / `└─`）与指向父走法的垂直引导线；`▸` 展开变着尾部（最多 8 步），
  点击走法可导航，`(+N)` 打开变着选择对话框。
- 即使选中了备选的根分支，主线仍保持粗体。
- 着法记录自动滚动到当前走法，并留 20 % 视口边距。
- **在着法记录上右键 → 重建变着树** —— 从当前 PGN 重新生成树。
- 深层嵌套：变着窗口一次显示一层 —— 更深的支线通过导航到达。

**限制：** 超过 5 000 节点的树不会在每次更改时从树重建 PGN —— 在此类树中所做的注释只有通过显式**保存**
才会写入文件。在 BOOK 模式下注释被禁用。

### 开局库的系统要求

- **Java 25 LTS**（推荐 Liberica Full JDK）
- JVM 参数（启动器自动应用）：

```
--enable-native-access=ALL-UNNAMED,javafx.graphics,javafx.web
```

**提示：** 从命令行运行时：
```bash
java --enable-native-access=ALL-UNNAMED,javafx.graphics,javafx.web -jar Kletka-2.0.0.jar
```

Polyglot 开局库通过 `FileChannel.map(..., Arena.ofShared())` 映射到内存 —— 自 2.0.0 起不再需要
`--add-opens` 或 `sun.misc.Unsafe`。

**内存：** Клетка 使用 JVM 动态内存分配 —— `-XX:MaxRAMPercentage=70.0` 与 `-XX:InitialRAMPercentage=20.0`，
而不是固定的 `-Xmx`。应用自动适应可用 RAM。从大型 PGN 文件创建 Polyglot 开局库时可能出现内存不足
警告 —— 按文件中的对局数量估算。

**要求：** 对于超过 500 000 局的数据库，建议 **≥ 8 GB RAM**。

**测试配置（2.0.0）：** Windows 与 Debian Linux 上 16 GB RAM。在内存更少的系统上，应用仍使用动态堆
分配（`MaxRAMPercentage=70`），但此类配置未纳入本次发布的测试矩阵 —— 处理大型 PGN 文件时可能会出现
内存不足警告或性能下降。

### 技术细节：内存映射文件

Клетка 使用**内存映射文件**（`FileChannel.map` + `MemorySegment`），即使在 HDD 上开局库操作也很快。

自 2.0.0 起，映射由 `Arena.ofShared()` 管理，并在卸载或保存开局库时通过 `Arena.close()` 显式释放。
`sun.misc.Unsafe.invokeCleaner` 反射 hack 已移除。

这对您意味着：

✅ 卸载开局库后可安全删除、移动 `.bin` 文件
✅ 可用新文件替换开局库文件
✅ Windows 上不再出现「文件被另一个进程占用」错误

### Linux：Wayland 焦点修复

在 Debian Trixie / Ubuntu 24.04+ / Fedora 41+ 的 Wayland 环境下，对话框可能无法获得焦点
（键盘有效，鼠标无效）—— 已知的 JavaFX 错误，跟踪于
[JDK-8353643](https://bugs.openjdk.org/browse/JDK-8353643)。

我们在 Клетка 中修复了它：

    用 VBox + Button 替换 ListView（ListView 的虚拟化与 Wayland 冲突）。

    在场景根节点使用 Modality.NONE + setMouseTransparent(true) —— 绕过 GNOME 的 Focus Stealing Prevention。

    移除对 -Djdk.gtk.version=2 的依赖（现在支持纯 GTK 3 + Wayland）。

结果：对话框在 Wayland 上如同 Windows/macOS 一样工作 —— 不需要按 Tab 的变通办法。

---

### 推荐的开局库：

推荐使用 **`uho-pohl.bin`** 开局库，它包含丰富且高质量的开局变着。

### 在哪里获取 Polyglot 开局库：

🔗 **[Polyglot Books Repository](https://github.com/ChrisWhittington/polyglot-books)**

其他来源：
- [UHO-Pohl openings](https://www.chessdb.com/) — 高质量开局数据库
- [ChessTempo's Polyglot books](https://www.chesstempo.com/)
- 或者按 Polyglot 格式自行创建

---

## ⚡ 性能

- **PGN → `.kbf` 导入** — 1350 万局（Lumbra Gigabase，PGN 12.4 GB）完整流程约 1.5 小时，
  9 575 局/秒，堆 60–110 MB；打开生成的 8 GB 数据库耗时 16 ms。
- **`VACUUM` + zstd-22** — `.kbf` 7.5 GiB → `.kba` 1.88 GiB（×4.18），约 2 小时。
- **PGN 索引** — 900 000 局约 50 秒（提速 ×21）。
- **批处理** — 删除/插入 100 000 局明显更快（×2）。
- **复杂对局加载** — 变着命名算法快 5–6 倍。
- **批量清除注释** — 流式处理约 1 GB PGN（900 000 局）约 2.5 分钟，不加载到内存。
- **JVM 动态内存** — `-XX:MaxRAMPercentage=70.0` 取代固定 `-Xmx4g`：应用自动适应可用 RAM（4/8/16/32 GB）。

---

## 🔄 自动检查更新

启动时，Клетка 向 GitHub API 发送一个 HTTPS 请求以检查新版本。若有可用更新，顶部菜单出现 🔄 图标，
点击打开版本发布页。

- 匿名：只发送 `User-Agent`（Kletka-UpdateChecker）和 IP 地址（与任何 HTTPS 请求相同）。

- 不收集任何个人数据。

- 手动检查：**帮助 → 检查更新**。

---

## 📋 复制局面（FEN + ASCII）

可将当前局面以方便的形式复制到剪贴板 —— **FEN** 加 **ASCII 图**：

- 菜单：**编辑 → 复制局面**
- 快捷键：**Ctrl+Shift+P**

适用于：

- 在聊天、论坛或 issue 中分享局面；
- 与 AI 助手一起分析局面；
- 在文本文件中记录局面。

输出第一行为 FEN，下方为 ASCII 图，包裹在 Markdown 代码块中。

---

## 🐛 macOS 已知问题

### 拖放：棋子「抓住角落」— **2.0.0 中已修复**

JavaFX 错误 **JDK-8333919**（macOS 上 `dragViewOffsetX/Y` 被忽略）已在 JavaFX 23 修复。
Клетка 2.0.0 运行在 **Java 25 + JavaFX 25** 上，因此拖放正常工作，不再需要 click-to-move 变通方案。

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
    <td><img src="screenshots/zh/book_loaded_zh.png" width="400" alt="Polyglot 开局库已加载"></td>
  </tr>
  <tr>
    <td><em>打开 Polyglot 开局库</em></td>
    <td><em>Polyglot 开局库已加载</em></td>
  </tr>
</table>

---

## 🖥️ 完整尺寸

<img src="screenshots/zh/Main_zh.png" alt="主界面">

<img src="screenshots/zh/Browser_zh.png" alt="PGN 浏览器">

<img src="screenshots/zh/book_open_zh.png" alt="打开 Polyglot 开局库">

<img src="screenshots/zh/book_loaded_zh.png" alt="Polyglot 开局库已加载">

---

## ⚙️ 设置与配置文件位置

### 局面与对局的文件夹

**设置**中有两个独立文件夹：

- **局面文件夹** — *将局面保存为 PGN*（`Ctrl+Shift+E`）的默认文件夹
- **对局文件夹** — 保存和导出对局的默认文件夹

保存对话框按内容类型打开对应文件夹，局面与对局不再混在同一目录。

### config.properties 的位置

| 操作系统 | 路径 | 大小写 |
|---|---|---|
| Windows | `%APPDATA%\Kletka\config.properties` | `Kletka` |
| Linux | `~/.config/kletka/config.properties` | `kletka`，小写 |
| macOS | `~/Library/Application Support/Kletka/config.properties` | `Kletka` |

在 Linux 上目录以小写字母创建 —— 这是有意为之（重命名会让现有用户丢失设置）。

### 语言切换

界面语言在**应用重启后**生效。运行时（动态）切换已被有意移除：请在设置中更改语言，然后重启 Клетка。

### 开局识别

已加载或手动摆放的局面**不会**识别开局（ECO）：没有起始局面检查，因此任意局面永远不会被标注开局名称。

## 🔤 编码与字体

### PGN 编码

- 编码自动检测：**UTF-8**（带或不带 BOM）、**UTF-16 LE/BE** 和 **Windows-1251**。
- 自 2.0.0 起检测适用于所有路径：PGN → `.kbf` 转换与准备，而不仅仅是索引。来自 Windows 文件中的
  俄语姓名不再在数据库中变成 `???` 或 `U+FFFD`。
- KOI8-R 与 ISO-8859-5 不自动检测：此类文件会报解码错误，而不是静默产生乱码。

### CJK 字体

中文界面需要 CJK 字体。Debian/Ubuntu 上若缺少，会显示「方块」而不是字形：

```bash
sudo apt install fonts-dejavu-core fonts-noto-cjk
```

### 区域设置

在 Linux 上请确保区域设置为 UTF-8（`LANG=ru_RU.UTF-8`、`en_US.UTF-8` 或 `zh_CN.UTF-8`）。
非 UTF-8 区域设置可能破坏文字渲染。

## 📦 安装

### Windows
从 [Releases](https://github.com/AndreyKhrypach/Kletka/releases) 页面下载 `Kletka-2.0.0.exe` 并运行安装程序。

### macOS
从 [Releases](https://github.com/AndreyKhrypach/Kletka/releases) 页面下载 dmg，打开后将 `Kletka.app` 拖入 `Applications`。

- **Apple Silicon（M1/M2/M3... MacBook Air/Pro）：** `Kletka-2.0.0-air.dmg`
- **Intel（x86_64）：** `Kletka-2.0.0-intel.dmg`

⚠️ macOS 重要提示：安装新版本前请先从 Applications 删除旧的「Kletka」。由于 macOS 处理 app bundle 的
方式，覆盖安装可能导致设置或文件关联出现问题。

**未签名的应用 /「Kletka 已损坏，无法打开」：** 构建未做公证，因此 macOS 会阻止首次启动。
在 **系统设置 → 隐私与安全性 → 仍要打开** 中允许一次，或手动移除隔离标记：

```bash
xattr -d com.apple.quarantine /Applications/Kletka.app
```

### Linux（Debian）
从 [Releases](https://github.com/AndreyKhrypach/Kletka/releases) 页面下载 `kletka-debian_2.0.0-1_amd64.deb`

```bash
sudo dpkg -i kletka-debian*.deb
```

### Linux（Ubuntu）
从 [Releases](https://github.com/AndreyKhrypach/Kletka/releases) 页面下载 `kletka-ubuntu_2.0.0-1_amd64.deb`

```bash
sudo dpkg -i kletka-ubuntu*.deb
```

> Debian 与 Ubuntu 的包在 `libjpeg-turbo` 依赖上不同（`control` 中的 `Depends`）——
> 请安装与您的发行版匹配的那一个。

### Linux（Fedora / RHEL / Rocky / Alma / openSUSE）
从 [Releases](https://github.com/AndreyKhrypach/Kletka/releases) 页面下载 `kletka-2.0.0-1.x86_64.rpm`

```bash
sudo dnf install kletka*.rpm
```

## 🛠️ 从源码构建

### 前置条件
- **Java 25（推荐 Liberica Full JDK）** — [BellSoft](https://bell-sw.com/pages/downloads/)
- **Maven 3.10+**

### 开发时的重要 JVM 参数
在 IDE 中运行时添加：

```
--enable-native-access=ALL-UNNAMED,javafx.graphics,javafx.web
```

自 2.0.0 起不需要 `--add-opens` / `--add-exports` —— 代码不接触 JDK 内部。仓库中的 `.mvn/jvm.config`
添加了 `--sun-misc-unsafe-memory-access=allow`，以消除 JDK 25 上 Lombok 的警告。

```bash
git clone https://github.com/AndreyKhrypach/Kletka.git
cd Kletka
mvn clean package
```

按平台构建：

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

RPM 构建需要在构建机上安装 `rpm-build`：

```bash
sudo dnf install rpm-build
```

Windows 构建：JDK 25 上的 `jpackage` 需要 **WiX 5.0.2** 及扩展
`WixToolset.Util.wixext/5.0.2`、`WixToolset.UI.wixext/5.0.2`（WiX 7 不适用：WIX7015 / OSMF EULA）。

---

## 🧠 配置 Stockfish

Клетка 使用 UCI 引擎 Stockfish 进行分析，需要单独安装：

### Windows

1. 从官网下载 Stockfish：https://stockfishchess.org/download/
2. 解压归档
3. 在 Клетка 中：**引擎 → 配置引擎** → 选择 `stockfish.exe`

### Linux（Debian/Ubuntu）

```bash
sudo apt install stockfish
```

然后在 Клетка 中：**引擎 → 配置引擎** → 选择 `stockfish` 可执行文件。

### Linux（Fedora / RHEL）

```bash
sudo dnf install stockfish
```

然后在 Клетка 中：**引擎 → 配置引擎** → 选择 `stockfish` 可执行文件。

### macOS

```bash
brew install stockfish
```

然后在 Клетка 中：**引擎 → 配置引擎** → 选择 `stockfish` 可执行文件。

---

## 🧑‍💻 开发者

- **PGN 读取：** 所有读取器都经过 `PgnEncodingConverter.openReader(Path, InputStream)` —— 检测编码
  （UTF-8 / UTF-16 / Windows-1251）、去除 BOM，并以 `REPORT` 解码，因此损坏的数据会抛出异常，而不是写入
  `U+FFFD`。数据库格式详见 `KBF-spec.md`。
- **`BookToPgnConverter`** — 流式 Polyglot→PGN 转换器：宽度 10、每行上限 60 半回合、每个根变着节点预算
  200 000、检测转置。`bin → pgn → bin` 往返无损。
- **`LongLongMap`** — 紧凑的开放寻址哈希表 `long → long`，在热路径中替代 `HashMap<Long, Long>`。
- **代码清理：** 编译器警告 140 → 7（其余为有意保留）；移除未使用的语言键。
- **语言切换**在重启后生效 —— 动态切换已被有意移除。
- **着法记录管线：** `PgnFileBrowser.loadGame` / `editSelectedGame` 不再调用 `PgnParser.parse()`
  （标题按行扫描读取）；树在 `parseToGameTree` 中只构建一次。`plyCount` 取自 `[PlyCount]`，缺失时取
  主线长度。`nodeUuid` 由 `AtomicLong` 计数器生成（16 位十六进制）而非 `UUID.randomUUID()`。
  `MoveParser` 手动解析 SAN（每步不再 `Pattern.compile` / `replaceAll`），并避免在 `log.trace` 参数中
  提前调用 `board.getFen()`。`HashUtils` 在解析线程中计算；诊断计时改为 `debug`。

## 📄 许可

本项目代码以 GNU General Public License v3.0 授权。
详见 [LICENSE](https://github.com/AndreyKhrypach/Kletka/blob/master/LICENSE)。

`KletkaGigaBase` 数据库**不**受 GPL-3.0 覆盖：它是 Lumbra's Gigabase 的衍生作品，以 **CC BY-NC 4.0**
（仅限非商业使用，须署名：Lumbra）从 [KletkaGigaBase](https://github.com/AndreyKhrypach/KletkaGigaBase)
仓库分发。

---

## 👨‍💻 作者

Andrey Khrypach

---

## ⭐ 支持

如果这个项目对您有帮助，请在 GitHub 上点个星！