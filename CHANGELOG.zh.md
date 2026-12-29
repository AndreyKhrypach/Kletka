# 更新日志

本文件记录项目的所有重要更改。

格式基于 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.0.0/)，
本项目遵循 [语义化版本](https://semver.org/lang/zh-CN/spec/v2.0.0.html)。

**阅读更新日志：**
[🇬🇧 English](CHANGELOG.md) |
[🇷🇺 Русский](CHANGELOG.ru.md) |
[🇨🇳 中文](CHANGELOG.zh.md)

**项目文档：**
[🇬🇧 English](README.md) |
[🇷🇺 Русский](README.ru.md) |
[🇨🇳 中文](README.zh.md)

---

## [2.0.0] - 2026-12-29

> **新年发布，也是 Kletka 的一周年。** 项目于 2025 年 12 月 29 日立项，
> 首批公开版本从 2026 年 8 月 14 日开始发布 —— 启动整整一年之后，
> 2026 年 12 月 29 日，2.0.0 发布：基于 SQLite 的自有数据库（`.kbf` / `.kba`）、
> Java 25 LTS 与 JavaFX 25。

### 新增

**Kletka 数据库（`.kbf`，SQLite）**

- **`.kbf` 数据库格式（KBF 1.1）。** 普通 SQLite 3 文件：`PRAGMA application_id = 0x4B424631`（KBF1）、
  `PRAGMA user_version = 1`（模式版本）、`kbf_meta.format_version = "1.1"`。模式 v1：字典表
  `Players / Events / Sites / Openings`，`Games`（规范化标题、`result`、Elo、部分日期、
  `ply_count / moves_count`、`setup / fen / position_type`、软删除 `deleted`、`content_hash`），
  `GameHeaders`（其余 PGN 标签按原始顺序），空表 `PositionHashes`（2.1.0 预留），共 12 个索引，
  其中包括部分索引 `idx_games_welo / belo / moves`（`WHERE deleted = 0`）。
- **对局正文编码（结构化 SAN）。** `Games.moves_blob` — 每半回合约 2 字节（棋子、升变、吃子、
  `+` / `#`、目标格、可选的消歧字节）；`Games.notes_blob` — 注释、NAG、变着和 `!?` 后缀，
  绑定到对应半回合。回合数和结果在读取时恢复。1.0 格式数据库（`Games.moves_text`）仍可读取：
  版本由 `PRAGMA table_info(Games)` 判定。
- **PGN → `.kbf` 转换：** `PgnRecord`、`PgnToKbfImporter`、`PgnImportPlanner`。流式导入
  （内存中只保留一局），批量提交，`synchronous = OFF`，WAL → DELETE，插入后删除并重建索引，
  `ANALYZE`，阶段 `indexes / analyze / vacuum`，取消时删除未完成的文件。
- **大型 PGN 的自动阈值：** 文件大于 2 GiB 或超过 150 万局时，打开时自动转换为 `.kbf`
  （PGN 浏览器不会打开这类文件 —— 否则会 OOM）。
- **`.kba`（Kletka Base Archive）：** 64 字节头部（`KBA1`、`format_version`、`transform`、`flags`、
  `uncompressed_size`、`sha256`、`part_index`、`part_count`）+ zstd。打包：`VACUUM INTO` → zstd
  （级别 19 或 22，从 20 起启用 LDM），单线程；当**压缩后**数据达到 2 GiB − 32 MiB 时关闭分卷，
  因此归档通常只有一份，大型数据库会自动拆分为 `base.kba.001…`。解包按分卷进行，逐卷校验大小与
  sha256；取消时删除 `.part`。
- **「数据库」菜单：** 「将 PGN 转换为 .kbf 数据库…」（`Ctrl+I`）、「压缩数据库…」、「解包数据库…」、
  「打开 KletkaGigaBase」（`Ctrl+G`）、「统计信息」、「信息」。`Ctrl+I` 与 `Ctrl+G` 在
  `ChessBoardView` 中重复注册（`ContextMenu` 的加速键不会触发）。
- **转换时的覆盖保护：** 如果 `.pgn` 旁边已存在 `<名称>.kbf`，则不启动转换 —— 会显示指向现有数据库的
  完整路径；由用户决定重命名、删除或移动它。
- **「文件 → 打开…」（`Ctrl+O`）** —— 统一对话框：`.pgn / .klt / .kbf` → 浏览器，`.bin` → Polyglot 开局库，
  `.kba` → 在归档旁解包并提示打开数据库。
- **「文件 → 新建…」（`Ctrl+Shift+N`）** —— 创建空文件并在浏览器中立即打开：Kletka `.kbf` 数据库
  （模式 + `kbf_meta`，0 局）或空 `.pgn`（索引在打开时构建）。扩展名按所选类型自动追加，
  已存在的文件不会被覆盖。
- **Gigabase 设置：** `base.gigabase.directory`（默认 `<config>/bases/KletkaGigaBase`）、
  `base.gigabase.file`（最后打开的文件），设置对话框中的「KletkaGigaBase 文件夹」一行。
  文件选择：已记住的文件 → 文件夹中最新的 `KletkaGigaBase*.kbf` → 文件夹中任意 `.kbf`；
  数据库名称为 `KletkaGigaBase<年份>-<罗马数字季度>.kbf`。若未找到数据库，则提示选择文件夹。
- **数据抽象：** `GameDataSource`（+ `GameDataSourceFactory`）、`PgnFileDataSource`（`.pgn / .klt`）、
  `SqliteDataSource`（`.kbf`）；`PgnFileBrowser` 只通过 `GameDataSource` 工作；窗口标题
  `[PGN] file.pgn` / `[DB] file.kbf`。
- **`.kbf` 浏览器中的 SQL 搜索与排序**，结果与 `.klt` 一致（含西里尔字母姓名、`ignoreColours`、
  结果「或」、年份 / 走法 / ECO / Elo + swap、event / opening、排序、分页）；由 `SearchParityTest`
  在整个条件矩阵上锁定。
- **`.pgn` 与 `.kbf` 之间统一的复制/粘贴对局**（`.kbf` 支持粘贴：`pasteGames` 单一事务，
  id 追加到末尾，`kbf_meta` 计数器只更新一次）。
- **`GameDataSource` 的多对局加载（从选中对局构建 Polyglot 开局库）**：
  `MultiGameBookBuilder.buildForSource` 通过 `GameDataSource.readGame` 逐局读取，
  解析代码与 `.pgn` 分支共用（主线 → `Board` → Zobrist → `[wins, losses, draws]`，第三次重复时截断）；
  上限 10 000 局，`[SetUp "1"]` 局面跳过。
- **无界面 CLI：** `Kletka --import`（别名 `--convert`）`<file.pgn>`、`--pack <file.kbf> [out.kba]`、
  `--unpack <file.kba> [out.kbf]` —— 不启动 JavaFX。
- **`KBF-spec.md`**（+ `KBF-spec.en.md`、`KBF-spec.zh.md`）：标识、`kbf_meta`、模式、走法编码、
  PGN ↔ KBF 规则、`.kba`、兼容性、查询示例、测量数据。

**PGN 浏览器与搜索**

- **索引格式 `.klt` 版本 2：** 记录中新增白黑双方 Elo；格式版本 v1 → v2，旧索引自动重建。
- **评分列**（白方 / 黑方）在 PGN 浏览器中。
- **独立的搜索与排序窗口：** 按白方 / 黑方 / 任一方、结果、走法数、白方 / 黑方 / 任一方评分、
  赛事名称、年份搜索。排序移到搜索窗口；同时只有一个排序生效 —— 新的选择会取消之前的。
- 导航按钮获得 id `nav-first`、`nav-prev`、`nav-next`、`nav-last`。

**界面**

- 所有新菜单项、压缩与解包对话框、转换阶段、zstd 级别和 Gigabase 消息的 i18n 键（ru / en / zh）。

### 变更

- **Java 25 LTS + JavaFX 25**（Liberica Full JDK 25）：`maven.compiler.release = 25`、
  `javafx.version = 25.0.1`。
- **内存映射开局库不再使用 `sun.misc.Unsafe`：** `PolyglotBookParser` 通过
  `FileChannel.map(READ_ONLY, 0, size, Arena.ofShared())` + `MemorySegment.asByteBuffer()` 映射，
  `close()` 中调用 `Arena.close()`；`PolyglotBookWriter` 用缓冲流写入新/空开局库；
  `BookManager.saveBook` 中的 `System.gc()` 和 `Thread.sleep(100)` 已移除。
- **清理 JVM 启动参数：** 移除遗留的 `--add-opens`（`sun.misc`、`sun.nio.ch`、`jdk.internal.ref`）
  和指向 JavaFX 内部的 `--add-exports`（代码并未使用）；新增
  `--enable-native-access=ALL-UNNAMED,javafx.graphics,javafx.web`（JEP 472）。
- **分析面板：** `go depth 5000` → `go movetime`（`ANALYSIS_MOVETIME_MS`）；移除会丢弃短 PV 的
  `isShouldSkip` 启发式；PV 编号取自 FEN（fullmove），回退为 ply；PV 做合法性校验并在第一处不匹配
  处截断；`multiPvInfo` → `ConcurrentHashMap`；`lastBestMove` 在 `bestmove` 时填写；
  `stopAnalysis()` 不再 `Thread.sleep(50)`。`ChessBoardView.updateEngineAfterMove()` 中移除
  `ucinewgame` 与 `go infinite`，分析重启走单一入口（`sendCurrentPositionToEngine()`，200 ms 去抖）。
- **着法记录（WebView）：** 移除 `ScrollPane` / `applyDocHeight`，WebView 直接放置并使用
  `VBox.setVgrow`（原生滚动）；HTML 外壳只加载一次，之后用 `innerHTML`；`splitVisitorHtml()`；
  滚动与高亮通过 DOM / JS（`scrollIntoView`、`highlightMove`）；移除 `.variation` 的 `contain: paint`。
- **变着选择对话框：** `VariationChoiceDialog` 新增 `confirmDefault()`、`cancel()`、
  `getActiveDialog()`，保留对 `Stage` 的引用；鼠标行为与键盘行为一致。
- **文件管理：** 「导入 PGN 到数据库」更名为「将 PGN 转换为 .kbf 数据库」（数据库从零创建；
  向现有数据库导入对局属于 2.1.0 任务）。未保存更改的保存对话框不再询问「文件还是数据库」——
  直接 `FileChooser → SaveGameDialog → 写入 PGN`。
- **转换进度：** 阶段 `indexes / analyze / vacuum`；索引创建按步进行（「索引 3/12：idx_games_white」）
  并带 ETA，`ANALYZE` 与 `VACUUM` 不显示百分比。完成对话框显示 `.kbf` 大小与耗时；压缩对话框显示
  归档大小、`VACUUM` 后的大小和源文件；zstd 级别可选（19 — 快，22 — 最大），大于 2 GB 的数据库
  默认 19。
- **快速打开 `.kbf`：** `kbf_meta` 中的 `games_total / games_active` 计数器并按索引回退计算；
  打开 1350 万局的数据库耗时 0.1–0.3 秒。
- `KbfMeta.format_version` 改为字符串（`"1.0"` / `"1.1"`）而非 int；`user_version` 仍为 1。
- `MainController` 拆分为 `UiFeedback`、`BrowserController`、`ImportController`、`CompressController`；
  `MainController` 的公开接口保持不变（委托）。
- `TableView.CONSTRAINED_RESIZE_POLICY` → `CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN`；
  `UpdateChecker`：`new URL(String)` → `URI.create(...).toURL()`。
- 「帮助 → 快捷键」更新为当前状态（`Ctrl+O`、`Ctrl+I`、`Ctrl+G`、`Ctrl+Shift+N`）。
- 版本号提升至 **2.0.0**（`project.version`、`app.version`）。

### 修复

- **PGN 编码（CP1251 / BOM）。** 未经预先索引直接转换时，来自 Windows 文件的俄语姓名与标题会以
  `U+FFFD`（乱码）进入数据库。新增 `PgnEncodingConverter.charsetFor()` 与
  `openReader(Path, InputStream)` —— 使用 `REPORT` 解码器的 `BufferedReader`，BOM 通过
  `mark(1)` / `reset` 去除；`PgnToKbfImporter` 与 `PgnFilePreparer` 只通过 `openReader` 读取 PGN，
  不重写磁盘文件。新增 CP1251、UTF-8-BOM 与 `openReader` 测试。
- **SQLite 在 `LIMIT 1` 时的查询计划：** `SCAN pw + TEMP B-TREE`（1350 万局上 84 秒）→
  两阶段 `query()`（先取不含 join 的 id 页，再按 `IN` 每批 500 取详情）—— 9 毫秒。
- **引擎 / 分析面板：** 分析「卡死」在 `= 0.00 / —`；黑方走法时的 PV 编号（`1... c4++ 1. Kb1`）；
  `Platform.runLater` 竞争（上一局面的 PV 被应用到新棋盘 —— `tempBoard` 损坏、`MoveGeneratorException`、
  `ArrayIndexOutOfBoundsException: Index 64`）；`SanGenerator.getDisambiguation()` 中对
  `board.legalMoves()` 加 `try/catch`；`stopAnalysis()` 不再阻塞 FX 线程或重复 `stop`。
- **着法记录：** macOS 与 Linux 上的白屏 / 着法记录消失、WebKit 内存增长；跳到大型对局根节点时的滚动。
- **导航：** 分叉对话框打开时再次按「前进」会确认默认变着，其它导航按钮取消选择；移除无限
  `showBranchChoiceDialog` 重调度；移除通过 `mouseTransparent` 阻塞窗口，改为在
  `handleTileClick()`、`setOnDragDetected()`、`JavaScriptBridge.onMoveSelected()` 中的
  `isAnyDialogOpen()` 精确防护。
- **大型 PGN（3.2 GB）：** 保存 / 删除 / 编辑 / 复制 / 批量删除时索引在内存中双份驻留
  （加载新索引前释放旧副本）；批量删除 —— 修复删除后索引字节写入错误。
- **macOS：拖放「抓住角落」**（JDK-8333919）—— 升级到 JavaFX 25 后修复，click-to-move 变通方案不再需要。
- `resetWithNewBoard()`：修复无起始局面的分支中 `setBoard → refreshBoard` 的顺序。
- **`.kbf` / `.kba`：** `KbaArchive.pack` —— 写头部时 `ClosedChannel`（通过单独的
  `FileChannel.open` 打补丁）；分卷按压缩后大小关闭，读取大小受分卷上限限制；压缩时的
  `VACUUM INTO` 会使解包后的 `.kbf` 小于源文件（`VACUUM` 后的大小单独显示）。
- **PGN 索引：** `fullEntry()` 从 `.klt` 取真实偏移（否则读到垃圾数据）；打开文件不再重置棋盘 / 着法记录 / 开局库；
  首局自动加载为一次性且仅对第一个浏览器生效。
- **走法编码：** 回合数不做全局规范化（会破坏括号内变着）；黑方先走时编号正确（`1... Nf6 2. …`）；
  无法识别的 token 原样写入 `notes_blob`，不再破坏解析。

### 性能

| 项目 | 数值 |
|---|---|
| TWIC 全量（3 634 717 局） | PGN 3.12 GB（900 B/局），`VACUUM` 后 `.kbf` 2.82 GB（812 B/局），zstd-19 → 724 MB（**×4.01**） |
| TWIC 导入优化前 / 后 | 645 → **10 048 局/秒**（**×15.6**） |
| 合成 100k（≈ Gigabase 画像） | PGN 460 B/局，`.kbf` 415 B/局，导入 15 777 局/秒 |
| Lumbra Gigabase OTB Complete | 13 479 096 局；PGN 12.43 GB → `.kbf` 8 055.6 MB（**598 B/局**），导入 1 408 秒（**9 575 局/秒**），打开 **16 ms** |
| Gigabase `.kba` | 2 022 498 678 B（**1.88 GiB**），1 卷，zstd-22，压缩比 **×4.18**，7 462 秒（约 2 小时 4 分） |
| 导入内存 | 60–110 MB（常量） |
| `.kbf` 浏览器 50 行一页 | 25 ms（第一次无筛选 Elo 排序曾为 84 秒） |

- 导入提速来自插入期间删除索引、`GameHeaders` 批处理、`synchronous = OFF` 与显式 `id`。
- `ChessBoardView.refreshBoard()`：`boardRefreshScheduled` 守卫 —— 每个 FX 脉冲最多一次 `GridPane`
  重建；移除重复的着法记录与棋盘刷新（`executeMove()`、`navigateToMoveInVariation()`、
  `applySnapshot()`、`applyVariationChoice()`、`makeCurrentVariationMainLine()`、
  `clearAllAnnotationsAndComments()`、`setNavigationMode()`）；`refreshDisplay()` 委托给
  `updateNotationView()`，不再重复 `refreshFromMainLine` + `updateNotationDisplayWithVisitor`。

### 移除

- 「数据库」菜单项：「连接」（`Ctrl+D`）、「打开上一个」、「搜索」（`Ctrl+Shift+F`）——
  属于旧的 `FileSystemRepository`。
- `@Deprecated` 的 `AppPreferences` 方法：`saveDatabasePath`、`getDatabasePath`、`saveLastOpened`、
  `getLastOpened`、`resetDatabaseSettings`。
- `MainController` 中的占位方法：`connectToDatabase`、`openLastDatabase`、`searchDatabase`、
  `showSearchResults`、`loadGameFromDatabase`、`showFutureImplementationMessage`、
  `exportCurrentGameToPgn`、`importPgnFromClipboard`、`saveToDatabaseWithDialog`；
  字段 `pgnService`、`initPgnService()`、常量 `DEFAULT_DATABASE_DIR`。
- 菜单项与快捷键「导出当前对局」（`Ctrl+E`）和「从剪贴板导入」（`Ctrl+Shift+V`），
  保存对话框中的「保存到数据库」按钮，以及「快捷键」中的对应条目。
- 关于从 `.kbf` 多对局加载的「未实现」占位。
- 反射 hack `sun.misc.Unsafe.invokeCleaner`（`PolyglotBookParser.unmap`、`PolyglotBookWriter.unmap`）。
- PGN 浏览器中旧的排序与搜索模型（由搜索窗口取代）。

### 构建 / 工具链

- maven-compiler-plugin 3.14.1、maven-shade-plugin 3.6.0（classfile 69）、maven-surefire-plugin 3.5.4、
  JUnit 5.13.4、Lombok 1.18.48 并显式配置 `annotationProcessorPaths`（自 JDK 23 起注解处理默认关闭）。
- `maven-shade-plugin`：`ManifestResourceTransformer`（带 `<mainClass>`）与 `ServicesResourceTransformer`
  必须是彼此独立的 `<transformer>` —— 否则构建在解析配置时失败。
- Windows 安装程序：JDK 25 上的 `jpackage` 需要 **WiX 5.0.2** 及
  `WixToolset.Util.wixext/5.0.2`、`WixToolset.UI.wixext/5.0.2` 扩展（WiX 7 不适用：WIX7015 / OSMF EULA）。
- `jpackage` 通过 antrun 获得 `--input target/jpackage-input`：`test-classes`、`surefire-reports`、
  `maven-archiver`、`original-Kletka-*.jar` 不再进入安装包。
- deb/ubuntu 的 `control`：扩展 `Depends`（gtk3、gl1、alsa、xrender1、xtst6，以及 trixie/noble 的 t64 替代项）。
- Docker 镜像：Liberica Full JDK 25、`fedora:43`，修正 `LIBERICA_HOME` 的 `find` 优先级；
  `.dockerignore` —— 构建上下文不含 `target` / `.git`。
- CI：`java-version: 25`（Liberica `jdk+fx`），通过 `dotnet tool` 安装 WiX 5.0.2。
- `.mvn/jvm.config`：`--sun-misc-unsafe-memory-access=allow` —— 消除 JDK 25 上 Lombok 的编译期警告。
- 测试：JDK 25 上 **1319** 个测试全绿（Windows、Debian Trixie、容器中的 Fedora 43）；新增：
  `KbfSchema`、`SqliteDataSource`、`PgnToKbfImporter`、`PgnImportPlanner`、`ImportCli`、
  `SearchParityTest`、`KbaArchive`、PGN 编码测试。
- 手工验证：PGN（一步/两步杀、K+R vs K、3 GB、20+ 局、变着树、超过 5000 节点的窗口）；
  BOOK（层级列表、选择 / 滚动、点击、键盘、导航按钮、字号、`Alt+Z`、PGN ↔ BOOK）；
  Linux（Debian Trixie、ES2、GTK3）—— 无白屏、无内存增长。

### 已知限制

- `netscape.javascript.JSObject` 在 JDK 25 中被标记为 for-removal（`jdk.jsobject` 模块从 JDK
  迁移到 JavaFX）—— 代码不变，在 `NotationView` 中用 `@SuppressWarnings("removal")` 抑制。
- Linux / Wayland：对话框焦点（JDK-8353643）—— 需在 JavaFX 25 上重新验证。
- `jpackage` 不带 `--add-modules` 会把 Liberica Full 的全部模块打入运行时（约 290 MB）：
  `.deb` ≈ 137 MB，`.rpm` ≈ 145 MB，安装后 ≈ 353 MB。裁剪模块集是另一项任务。
- PGN 编码自动检测支持 UTF-8（带/不带 BOM）、UTF-16 LE/BE 和 Windows-1251；
  KOI8-R 与 ISO-8859-5 不自动识别（会导致解码错误，而不是乱码）。
- 向**现有** `.kbf` 数据库导入对局、位置索引（`PositionHashes`）、
  `position_hash / pawn_hash / material_signature` —— 属于 2.1.0 任务。
- `KletkaGigaBase` 数据库单独分发（仓库 `AndreyKhrypach/KletkaGigaBase`，数据许可 CC BY-NC 4.0，
  数据作者 Lumbra），不包含在 Kletka 安装包中。

---

## [1.9.0] - 2026-12-04

### 新增

- **Polyglot 开局库 → PGN → 变着树** — **书籍 → 将书籍另存为 PGN...** 将当前已加载的开局库转换为完整的 PGN 变着树：分支宽度 10，每行上限 60 个半回合，每个根变着的节点预算 200,000，检测转置。220,000 节点的开局库可转换为普通树；`bin → pgn → bin` 往返转换不丢失任何数据。PGN 文件**不会自动打开** — 程序保持 BOOK 模式，直到您自己打开保存的文件。
- **大型树的惰性（「窗口式」）着法记录渲染** — 对于超过 5,000 个节点的树：打印从根到当前走法的路径，以及该路径每个节点上备选变着的预览；**▼ 还有 20** 向前扩展窗口。5,000 节点以内的对局仍和以前一样完整渲染。
- **带树形缩进的变着列表**（`├─` / `└─`）和指向父走法的垂直引导线；`▸` 展开变着尾部（最多 8 步），点击走法可导航，`(+N)` 打开变着选择对话框。
- **重建变着树** — 在着法记录中通过鼠标右键上下文菜单。
- **着法记录下方的 PGN 复制按钮**：**复制 PGN**（纯文本）和 **复制 PGN (Unicode)**（图形符号），便于快速转发树或将其粘贴到文档中。
- **PGN 浏览器中的「走法」列** — 列顺序为 `ECO`，然后是 `走法`，然后是其余列；取代原来的开局名称列。
- **按走法步数筛选对局** — 对局筛选新增 `走法` 字段。
- **局面和对局使用独立文件夹**（设置中）：*将局面保存为 PGN*（Ctrl+Shift+E）会打开局面文件夹，保存和导出对局会打开对局文件夹。
- **保存局面时保留元数据** — 棋手、赛事、日期、ECO/开局和结果等标签会写入导出的 PGN。
- 分析时引擎显示**兵升变**。

### 变更

- **对已加载和手动摆放的局面不做开局识别** — 没有起始局面检查，因此任意局面永远不会被标记为某个开局名称。
- **语言切换在应用重启后生效** — 运行时（动态）切换已被有意移除。
- **SQLite 的设置占位符**已标记为 2.0 的预留。
- `PgnFileBrowser.loadGame` / `editSelectedGame` 不再调用 `PgnParser.parse()`：头部通过逐行扫描读取，树只在 `parseToGameTree` 中构建一次。
- `plyCount` 取自 `[PlyCount]` 头部，缺失时取主线的长度；移除遍历整棵树的 `findMaxPly`。
- `nodeUuid` 由 `AtomicLong` 计数器生成（16 位十六进制），替代 `UUID.randomUUID()`：每次解析减少 250–300 毫秒，减少 14 MB 堆内存。
- `MoveParser` 改为手动解析 SAN：每一步不再使用 `Pattern.compile` / `replaceAll`（4–6 次编译 → 0），并避免在 `log.trace` 参数中提前调用 `board.getFen()`。
- `HashUtils` 的哈希计算在解析线程中进行，而不是在 FX 线程；对于超过阈值的树，`updateCurrentGameData` 不再在每次树更改时重建 PGN。
- 诊断计时改为 `debug` 级别；生产日志保持干净。
- 代码清理：140 个编译器警告 → 7 个（其余为有意保留）；移除了未使用的语言键。

### 修复

- **易位校验**现在检查移动的棋子是王 — 后或车的走法不再被当作易位。
- **BOOK 模式**：黑方走法使用省略号显示 — `1… e5`，而不是 `1. e5`。
- **筛选时的对局分页** — 筛选结果现在也会显示对局主体。
- **Stockfish 的走法/变着处理** — 当走法或变着已存在时，引擎会导航到它，而不是提议在已存在的走法上创建新变着。
- 在浏览器中点击对局时同一 PGN 被解析两次。
- 加载路径中的 `showNotification`（`showAndWait`）会阻塞 JavaFX Application Thread 长达 4 秒。
- `WebEngine.getLoadWorker().stateProperty()` 监听器泄漏 — 每次渲染一个；替换为一个常驻监听器。
- 每次加载最多五次完整 HTML 构建（34 MB）；合并为每个 FX 周期一次渲染。
- 点击走法会递归遍历整棵树；现在节点从已渲染窗口的索引中获取（O(1)），高亮重新应用而无需重建 HTML。
- 双重 `onMoveSelected` 调用（内联 `onclick` + 委托监听器）导致导航触发两次。
- `VariationParser.updateMoveNumber`：回合数被截断，但仍用原始字符串解析 — 在 111,617 个 token 上出现 `NumberFormatException`，并产生大量 WARN 日志。
- 重复 `addMoveToTree` 时 `nextparent` 的自愈（导致死循环和 GC 抖动）。
- 着法记录不滚动：坐标用不同单位比较，且内容高度在布局完成前读取。
- 对局在浏览器窗口折叠之前就出现在着法记录中（以前浏览器会立即下移，留下约 5 秒的空白着法记录）。

### 性能

| 操作 | 之前 | 之后 |
|---|---|---|
| 开局库转换后加载 PGN 文件（uho-pohl，1.6 MB） | 14.5 秒 | 4.2 秒 |
| `tokenize`（400,637 个 token） | ~0.8 秒 | ~1.1 秒 ¹ |
| `parseMoves`（220,307 个走法） | 4,956 毫秒 | 2,918 毫秒 |
| `convertSanToMove` 合计 | 1,786 毫秒 | 666 毫秒 |
| 着法记录渲染（DOM ready） | 11,435 毫秒 | 10–16 毫秒 |
| HTML 文档 | 34.3 MB / 510,395 个节点 | 36.8 KB / 16 个节点 |
| 点击查找走法 | O(N) 遍历整棵树 | O(1) |

¹ 随文件大小增长（转换器处理后 1.58 → 1.60 MB），算法未变。

### 限制

- 对于超过 5,000 节点的树，不会在每次更改时从树重建 PGN — 在此类树中所做的注释只有通过显式保存才会写入文件。在 BOOK 模式下注释被禁用。
- 变着窗口一次显示一层嵌套；更深的支线通过导航到达。
- **测试配置：** 在 16 GB RAM 的机器上（Windows 与 Debian Linux）进行测试。在内存更少的系统上，应用仍使用动态堆分配（`MaxRAMPercentage=70`），但此类配置未纳入本次发布的测试范围 — 处理大型 PGN 文件时可能会出现内存不足警告或性能下降。

## [1.8.1] - 2026-11-14

> 热修复版本 — 当时未写入更新日志。

### 修复

- **PGN 编码严重错误（Windows-1251）** — 在 macOS 和 Linux 上打开来自 ChessBase 的 PGN 文件时，俄语棋手姓名和注释会变成乱码（`???`、`���`、方块）。编码自动检测已修复；如果您遇到此问题，请更新到 1.8.1。
- **索引进度条**针对大型数据库已改进。
- **备份（`.bak`）创建逻辑**已修复。

### 文档

- Linux 配置路径记录为 `~/.config/kletka/config.properties`（小写 `kletka`）— 文档已与代码一致；代码未改动，以免现有用户丢失设置。
- 补充了编码与区域设置要求（UTF-8 区域设置，中文界面需要 `fonts-noto-cjk`）。

## [1.8.0] - 2026-11-13

### 新增

- **多对局加载到 Polyglot 开局库** — 本次发布的主要功能。用户在 PGN 浏览器中选择对局 → 按 Enter → 系统在后台即时在临时文件夹中创建 Polyglot 开局库 → 并立即加载到 BOOK 模式。用户可立即看到所有走法和开局变着。无需「另存为」对话框，无需额外点击。一次最多支持 10,000 个对局，带加载进度和浏览器最小化。

- **批量清除 PGN 文件中的注释** — 文件菜单中的新项目。可清除整个 PGN 文件中的注释，也可删除单个对局的所有注释。采用流式处理：~1 GB 文件（900,000 个对局）约 2.5 分钟处理完成，不加载到内存。适用于大型 PGN 数据库。

- **MultiGameBookBuilder 组件** — 从所选对局（最多 10,000 个）构建开局库，并进行三次重复检查（创建时截断对局——不包含和棋之后的走法）。

- **PgnToBookConverter 组件** — 将 * 转换为 DRAW（weight=1）；修复 SAN 解析器（b3、bxc3、b6 — 兵，而非象）；新增 BuildOptions.forMultiGame()（300 个半回合）。

- **BookManager** — 新增方法：temporaryMultiBook、promoteTemporaryToPermanent（带 allowOverwrite）、discardTemporaryMultiBook、自动重命名 (1).bin、move 前关闭 mmap。

- **PgnFileBrowser.startMultiGameLoad** — UI 触发器（多选时按 Enter）、10,000 上限、进度、浏览器最小化。

- **MainController.loadMultiGameBook** — 加载临时开局库。

- **MainController.handleLoadedBookBeforeAction** — 统一的 save/discard/cancel 入口：临时开局库 — 总是询问；普通开局库 — 仅在有关更改时询问。

- **MoveNavigationController** — BOOK 模式下的三次重复检查：鼠标（navigateToMoveInVariation）和键盘（selectCurrentVariation）均支持。

- **WINDOW_CLOSE_REQUEST** — 合并条件 + return（无双重对话框）。

### 修复

- **从对局导出局面到 PGN** — 导出时回合数现在重置。✅

- **保存顺序** — 用户先选择保存到哪里，然后再选择保存什么（对局数据）。✅

- **重置对局为新对局** — 修复了终局局面（将杀、逼和）的保存检查。此前不会提示。✅

- **已摆放但未修改的局面** — 如果局面与初始摆放不同且尚未走棋，现在会提示保存更改。✅

- **从加载的 PGN 文件中的回合编号** — 当规范不要求具体回合号时，Kletka 中的编号可能从第 0 回合开始，而不是第 1 回合。已修复。✅

- **引擎找不到战术** — 即使变着线路列表很大，最强续着也不显示，只能通过「显示最佳走法」找到。现在能正确找到最强续着。✅

- **创建 Polyglot 开局库时的错误** — 「b」线的兵走法被理解为棋子（象）走法，导致走法丢失。已修复。✅

- **按住导航键、空格（引擎）或快速点击导航按钮时的保护** — 变着选择对话框现在能及时关闭，引擎能及时处理行棋方。✅

- **引擎评估重置** — 从 PGN 文件或局面加载对局时，引擎评估（或引擎本身）现在会重置。✅

- **将杀局面与引擎启动** — 当摆放将杀局面且轮到将杀方走棋时，尝试启动引擎会显示「局面不可能」的提示并阻止启动。✅

### 性能

- **复杂对局加载** — 改进了变着命名算法，速度提升 5–6 倍。✅

### 变更

- **JVM 动态内存分配** — 不再使用固定的 -Xmx4g，改为 -XX:MaxRAMPercentage=70.0。应用会自动适应机器的 RAM 容量（4 / 8 / 16 / 32 GB 及以上），在低内存系统上不再失败。

- **从大型 PGN 文件创建 Polyglot 开局库**：

    - 新增内存不足警告 — 根据文件中的对局数量进行估算。

    - 修复 SAN 解析器（b3、bxc3、b6 — 兵，而非象）：对局不再被截断，生成的开局库更完整。这增加了大型文件的内存消耗 — 因此改用 JVM 动态内存分配。

### 已知问题

- **macOS：拖放** — 棋子「抓住角落」是由于已知的 JavaFX 错误 JDK-8333919（dragViewOffsetX/Y 被忽略）。解决方法：使用点击移动（点击棋子 → 点击格子）。

## [1.7.0] - 2026-10-22

### 新增

- **从 PGN 文件创建 Polyglot 开局库** — 菜单 **书籍 → 从 PGN 创建开局库...** 中的新功能。与“将变例树导出为 Polyglot”（1.5.0，单个对局/棋路）不同，此功能从**多个对局**构建**统计开局库**。对局沿主线遍历（不含变着和注释），为每一步收集统计信息（胜/负/和），并计算走法权重（`wins*2 + draws`）。支持任意大小的数据库（900,000+ 对局）。结果为 `.bin` 文件，兼容 Stockfish、Leela、ChessBase 和 Scid。

- **自动检查更新** — 启动时，Kletka 向 GitHub API 发送一个 HTTPS 请求以检查新版本。如果有可用更新，顶部菜单会出现 **🔄 图标**。点击后打开发布页面。请求是匿名的：只发送 `User-Agent`（Kletka-UpdateChecker）和 IP 地址（与任何 HTTPS 请求一样）。不收集任何个人数据。可在 **帮助 → 检查更新** 中手动检查。

### 性能

- **PGN 索引加速 21 倍** — 900,000 个对局在 **~50 秒** 内完成索引（之前约 17 分钟）。这得益于：
    - `HeaderOnlyParser` — 轻量级解析器，**只读取标题**，不对正文（注释、变着）进行分词。
    - 写入 `.klt` 时使用 `BufferedOutputStream` — 使用 1 MB 缓冲区，而不是 14.4M 次系统调用。
- **批量处理加速 2 倍** — `PgnBatchOperation` 现在在循环结束时调用一次 `saveIndex`（而不是每个对局后），`BATCH_SIZE` 从 500 增加到 1000。删除/插入 100,000 个对局明显更快。

### 修复

- **关键解析器错误：在具有嵌套变着的对局上挂起** — 像 Spassky-Larsen 这样的对局（带有 NAG、注释和深度嵌套）不再导致 `findMaxPly` 中的无限递归。原因是 `oldMainLine` 的路径重复（分叉架构）。解决方案：`Set<ParentNode> visited` + 遍历时跳过 `oldMainLine`（其链可通过 `node.next` 到达）。
- **NAG 注释（`$1`、`$5`、`$142`）** 不再破坏对局。之前 `MoveAnnotation.fromSymbol("$1")` 返回 `null`，对局可能无法加载。
- **Linux（Wayland）上的对话框焦点** — 变着选择对话框（`VariationChoiceDialog`）现在在 **Debian Trixie**、**Fedora 41+**、**Ubuntu 24.04+** 上正确接收焦点和鼠标点击。解决方案：
    - `ListView` 替换为 `VBox` + `Button`（ListView 虚拟化与 Wayland 冲突）。
    - `Modality.NONE` + 场景根节点上的 `setMouseTransparent(true)` — 绕过 GNOME 的 `Focus Stealing Prevention`。
    - 在 `setOnShown` 中强制 `requestFocus()` 到第一个按钮。
    - 移除了对 `-Djdk.gtk.version=2` 的依赖（不再需要 GTK 2）。
- **引擎的兵升变** — `makeEngineMove()` 不再打开升变对话框。添加了 `convertUciToMove(String, Board)`，它会考虑引擎 UCI 字符串中的升变棋子。
- **摆棋时的数据丢失** — 在 `setupPosition()` 中添加了 `hasBodyChanges()` 检查，保存对话框现在在摆棋前显示。
- **保存到错误位置** — 在 `showSaveDialogBeforeLoading()` 中，`pgnService.saveGame()` 替换为 `saveGameDataWithChoice()`。用户选择：保存到 PGN 文件或数据库。
- **摆棋时的回合数** — 在 `PositionSetupDialog` 中，修复了 `removePieceFromSquare()` 和其他方法，将 `fullMoveNumber` 重置为 1（而不是从旧对局中延续）。
- **易位权** — 摆棋时现在真正保证易位权（修复了权利丢失的错误）。
- **可能走法的高亮卡住** — 在 `setBoard()` 中添加了 `selectedSquare` 和 `possibleMoves` 的清除。导航后绿点不再残留。
- **幽灵快捷键** — 从引擎配置帮助中移除了 `Ctrl+Shift+E`（代码中本来就没有）。
- **`PgnFilePreparer` 不再覆盖 `[Deleted]`** — 如果标签已存在，则保持原样（仅追加语义）。如果不存在，则根据对局正文的存在添加。修复了重新索引时已删除对局的“复活”。

### 变更

- **`PgnIndex`** — `addEntry()` 和 `updateEntry()` 现在以 **O(1)** 运行（而不是 O(n) 流）。`activeCount` 递增，`refreshCache()` 在批次结束时调用一次。
- **`BinaryIndexReader`** — `.klt` 通过 `FileChannel.read` 读入 `byte[]`，通道立即关闭。在 Windows 上，文件不再被锁定 → `saveIndex`/`move` 通过，无 `AccessDeniedException`。
- **`BinaryIndexWriter`** — 带后备的原子 `move`：`ATOMIC_MOVE` + `REPLACE_EXISTING`，在 `AccessDeniedException` 时 — `delete + move`。
- **`LazyPgnIndex`** — 添加了 `Map<Integer, LightGameEntry> lightById` 用于 **O(1)** 查找。`addEntry`/`updateEntry` 更新 map 和计数器，无 O(n) 流。
- **`PgnFileBrowser` / `PgnBrowserManager`** — 关闭浏览器时和写入 `.klt` 前释放通道（`releaseIndexChannel`）。通过 `AtomicBoolean isLoading` 防止双重 `loadGames()`。
- **`MainController`** — 在 `saveIndex` 之前，如果浏览器已打开，则释放通道。在 `saveIndex` 之后，重新加载浏览器（`refresh(false)`）。
- **从 `pom.xml` 中移除了 `-Djdk.gtk.version=2`** — 应用现在在纯 GTK 3 + Wayland 上正确工作。

### 已知问题

- **macOS：拖放** — 棋子“抓住角落”是由于已知的 JavaFX 错误 `JDK-8333919`（`dragViewOffsetX/Y` 被忽略）。**解决方法：** 使用点击移动（点击棋子 → 点击格子）。

## [1.6.0] - 2026-10-07

### 新增

- **将局面保存为 PGN 文件** — 从对局中提取有趣时刻（例如杀棋组合前的局面）到单独的题目文件。菜单 **文件 → 保存局面为 PGN...**，快捷键 **Ctrl+Shift+E**。局面保存时包含 `[SetUp "1"]` 和 `[FEN "..."]` 标签，以及元数据：棋手、赛事、日期、ECO 和开局。如果文件已存在，局面将追加到末尾，不覆盖已有内容。该文件兼容 ChessBase、lichess、Scid 以及任何国际象棋软件

- **报告问题（反馈）** — 内置反馈表单。菜单 **帮助 → 报告问题...**。用户选择问题类型（Bug / 功能 / 性能 / 界面 / 文档 / 其他），描述问题并点击 **"在 GitHub 上打开"**。浏览器将打开 GitHub 的新 issue 表单，其中包含预填的标题、正文和标签。系统会自动添加系统信息（Kletka 版本、操作系统、Java、引擎）— 可选择禁用。不收集或传输任何个人数据。还提供 **"复制到剪贴板"** 按钮，用于手动提交

- **「关于」对话框中的 Stockfish 版本** — 现在显示已安装的引擎版本（例如"Stockfish 16.1"）。如果未安装引擎，则显示"Stockfish 未安装"

- **支持 RPM 系列 Linux 发行版** — 新增构建配置 `-P linux-rpm`，生成 `.rpm` 软件包，适用于 Fedora、RHEL、CentOS、Rocky Linux、AlmaLinux、openSUSE、Amazon Linux 和 Oracle Linux。使用 `jpackage` 构建（需要 `rpm-build`）

- **Ctrl+Shift+E 快捷键** — 快速保存对局中的局面

### 修复

- **吃过路兵** — 现在正确记录为吃子走法，而不是普通兵走法

- **嵌套变着的显示** — 子变着（例如 `3... Nf6 4. O-O`）在更早的走法上添加新分支时不再消失

- **变例树显示** — 变着嵌套现在根据实际嵌套层级正确渲染。此前，主线的子变着（例如 `1. e4` 下的 `1... c5`）在视觉上显示为嵌套在根变着内（例如 `1. d4 ...`），造成错误的层级感

- **统一的变着添加逻辑** — 用户和 Stockfish 引擎走的走法现在使用相同的代码添加到树中。此前，引擎走法"直接"创建变着，导致树链接丢失（变着出现在树中但不在棋谱中）。现在只要走法与现有走法不匹配，就会显示变着选择对话框

- **打开文件前的未保存更改检查** — 点击"打开 PGN"时，"保存 / 不保存 / 取消"对话框现在出现在文件选择 **之前**，而不是之后。此前文件先打开，然后弹出对话框，体验不佳

- **双重保存对话框** — 修复了打开文件时"保存？"对话框出现两次的错误。原因 — "不保存"时哈希同步不正确

- **教练工具中的圆圈** — 现在关闭教练面板时正确重置（此前与叉号不同，保持激活状态）

- **棋盘尺寸改变时的教练工具** — 缩放时自动关闭，消除标记错位

### 变更

- **变例树遍历逻辑分离** — 为棋谱显示（HTML 访问器）和 PGN 导出使用单独的遍历方法。这允许独立优化显示和正确的 PGN 输出，无需妥协

- **比特币捐赠地址** — 更新为永久地址

- **俄语界面名称** — 俄语版本中所有 "Kletka" 均替换为 "Клетка"（关于、捐赠对话框）

- **快捷键列表扩展** — 添加 Ctrl+Shift+E（保存局面为 PGN）

### 已知问题

- **Fedora 41+（Wayland）：对话框焦点** — 在 Fedora 41 及更高版本中，GNOME 默认使用 Wayland 并移除了 X11 会话。由于 GNOME 的 **焦点窃取防护** 限制，JavaFX 在 Wayland 环境中显示模态对话框（例如变着选择对话框）时可能无法获得焦点。

  **临时解决方案：** 对话框出现时按 **Tab** 键 — 焦点将移动，之后一切正常。

  **替代方案：** 使用支持 X11 会话的 Linux 发行版（Kubuntu、Linux Mint 等），或使用 Xorg 会话（如果可用）。

  这是已知的 JavaFX 错误，跟踪于 [JDK-8353643](https://bugs.openjdk.org/browse/JDK-8353643)。

## [1.5.0] - 2026-09-23

### 新增

- **将变例树导出为 Polyglot 开局库** — 从分析过的变例中创建个人开局棋路。菜单 书籍 → 导出为 Polyglot 开局库...。树中的所有走法（主线 + 所有变着）都会进入开局库，转置和重复自动去重。生成的开局库可以重新加载到 Kletka，也可以在 Stockfish、Leela、ChessBase、Scid、Arena 等程序中使用

- **复制局面 (FEN + ASCII)** — 将当前局面以方便的形式复制到剪贴板：第一行为 FEN，下方为 ASCII 图表，包裹在 Markdown 代码块中。菜单 编辑 → 复制局面，快捷键 Ctrl+Shift+P。适用于在聊天、论坛中分享局面以及与 AI 助手进行分析

- **教练工具中的空心圆圈** — 新增的标记类型（第三种，与箭头和叉号并列）。适用于标记重要格子而无需划掉棋子

- **「关于」对话框中的可点击链接** — 项目网站、GitHub 仓库和 GPL v3 许可证文本链接可在系统浏览器中打开

- **所有关键操作的全局快捷键**：Ctrl+B（打开 PGN 浏览器）、Ctrl+R（刷新浏览器）、Ctrl+Shift+P（复制局面）、Ctrl+Shift+V（从剪贴板导入）、Ctrl+E（导出对局）、Ctrl+H（快捷键）、Ctrl+A（引擎分析）。这些快捷键以前仅在菜单打开时有效

- **CI/CD**：GitHub Actions 工作流用于构建安装程序

    - **Windows**：Liberica JDK 17 Full + WiX Toolset，带升级支持的 .exe 安装程序

    - **Linux**：通过 Docker 使用 Liberica Full 为 Debian 和 Ubuntu 构建 .deb

    - **macOS**：构建 .dmg

    - **工件和版本发布**

### 修复

- **卸载 Polyglot 开局库时不再显示错误的保存对局对话框** — 之前卸载已保存的开局库时会触发"保存对局？"对话框，即使对局未修改。现在卸载开局库正常工作，不影响对局逻辑

- **卸载前保存开局库** — 卸载有未保存更改的开局库时，会显示"保存 / 不保存 / 取消"对话框

- **开局库未保存更改检查的统一行为** — Ctrl+N（新对局）、关闭程序和卸载开局库现在使用相同的逻辑。用户永远不会意外丢失未保存的开局库走法

- **移除 Polyglot 开局库的全局走法缓存** — 现在可以通过不同走法路径（转置）到达的局面正确加载开局库中的变着。以前，到达同一局面的第二条路径会被错误地视为"已加载"

- **翻转棋盘和隐藏坐标时的教练工具** — 教练工具现在会在棋盘变化前关闭，消除标记错位

- **变例树导出到 Polyglot 时正确处理分支** — 修复了存储在分支子变着中的主线延续被导出两次的错误

- **打开菜单时的 ConcurrentModificationException** — 修复了在上下文菜单中重复使用同一个 SeparatorMenuItem 导致的崩溃

### 变更

- **菜单重组**：

    - **文件**：移出"打开 PGN 浏览器"(Ctrl+B) 和"刷新浏览器"(Ctrl+R) 项

    - **窗口**：现在包含所有 PGN 浏览器管理项（打开、刷新、剪贴板状态、清除剪贴板、关闭全部、已打开浏览器列表）

- **扩展的「关于」对话框** — 添加了指向网站、GitHub 和许可证的可点击链接

- **更新 README 和网站** 以反映 1.5 的新功能

### 移除

- **BookManager 中的全局 loadedKeys 缓存** — 替换为按节点树状态检查

## [1.4.0] - 2026-09-12

### 新增
- **Polyglot 开局库编辑** – 可以在对局中直接添加新变例
- **撤销添加的走法** – 可以在保存开局库之前撤销添加的走法
- **保存开局库按钮** – 将更改保存到 Polyglot 开局库
- **摆棋时翻转棋盘** – 在摆棋时添加了交换颜色按钮。现在您可以从白方或黑方的视角摆棋——如果您执黑棋且更容易从黑方角度记住局面，这会非常方便
- **开局库模式：允许分析** – 引擎可以分析局面，但禁止执行走法
- **MMap 开局库加载** – 大型和小型 Polyglot 开局库加载几乎瞬间完成，即使在 HDD 上

### 修复
- **开局库模式下导航面板按钮** – 修复导航按钮行为
- **Polyglot 开局库加载** – 修复了加载时并非所有走法都会被加载的错误（过滤时出现负数）
- **在 Linux (Debian) 上打开 GitHub 页面** – 修复链接打开问题
- **拖动棋子时走法显示** – 修复创建新变例时的问题
- **保存时索引** – 修复将局面保存到未索引的 PGN 文件时的索引问题
- **开局库模式下的上下文菜单** – 重新设计，以正确删除变例、走法和重建变例树
- **教练工具：隐藏坐标时的标记** – 修复隐藏坐标后和翻转棋盘时，绘制的箭头和叉号与棋盘格子不重合的问题
- **在主变分叉点选择变例** – 修复了刚创建变例后立即选择变例时，始终选中主变而不是所选变例的错误

### 变更
- **开局库性能** – 由于使用 MappedByteBuffer，开局库加载和操作速度显著提升
- **减少日志** – 优化日志输出

### 移除
- 多余的调试消息

---

## [1.3.0] - 2026-09-07

### 新增
- **二进制 PGN 索引** – 完全替代 JSON 索引格式
- **懒加载** 棋局功能，通过 `LazyPgnIndex` 提升性能
- **鼠标点击导航** 在 Polyglot 开局库中（不仅限键盘操作）
- 完整支持 Windows、Linux 和 macOS 跨平台

### 修复
- **macOS 对话框** – 修复变体选择对话框无法正常关闭的问题
- **Linux (Debian) 对话框** – 修复变体选择对话框问题
- 移除 Debian Linux 不必要的 `libjpeg-turbo` 依赖

### 变更
- **完全迁移** 从 JSON 索引迁移到二进制索引
- **性能提升** – 二进制索引速度提升 5-10 倍
- **内存优化** – 二进制索引消耗的内存大幅减少
- PGN 文件索引现在完全基于二进制格式

### 移除
- JSON 索引格式（不再使用）
- 旧版本的 `.idx` 索引文件可以安全删除
- Debian Linux 不必要的 `libjpeg-turbo` 依赖

### 升级指南
如果您从 1.2.x 版本升级：
1. 安装新版本
2. 旧的 `.idx` 索引文件可以安全删除 – 它们不再使用
3. 索引将自动重建

---

## [1.2.x] - 先前版本

### 功能
- PGN 文件浏览器
- 棋盘分析与引擎支持
- Polyglot 开局库支持
- 多语言支持（中文、英文、俄文）

[1.2.x]: https://github.com/AndreyKhrypach/Kletka/releases