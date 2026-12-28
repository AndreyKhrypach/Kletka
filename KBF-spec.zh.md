# KBF — Kletka Base Format（版本 1.1.1）

**语言：** [Русский](KBF-spec.md) · [English](KBF-spec.en.md) · 中文

`.kbf` 是 Kletka 的数据库文件：标准的 **SQLite 3** 数据库，包含规范化后的 PGN 头信息、
以结构化编码存储的棋局主体（`moves_blob` + `notes_blob`），以及为位置索引预留的结构。
关联容器：`.kba`（Kletka Base Archive）—— 用 zstd 压缩的同一个 `.kbf`。

## 1. 标识

魔数 `KBF1` **不** 写入文件开头（字节 0..15 必须是 `SQLite format 3\0`）。
数据库由三个标记识别：

| 标记 | 值 |
|---|---|
| `PRAGMA application_id` | `0x4B424631`（ASCII `KBF1`） |
| `PRAGMA user_version` | `1` —— **模式**版本 |
| 表 `kbf_meta` | 键 `created`、`kletka_version`、`format_version`、… |

**模式版本与格式版本是两回事。**

| 项目 | 值 | 位置 |
|---|---|---|
| 模式版本 | `1` | `PRAGMA user_version` |
| 格式版本 | \"1.0"` / `"1.1"` / `"1.1.1"` | `kbf_meta.format_version`（字符串） |`

格式 `1.0`：棋局主体存放于 `Games.moves_text`（TEXT）。
格式 `1.1`：棋局主体存放于 `Games.moves_blob` + `Games.notes_blob`（BLOB，见 §4）。
格式 `1.1.1`：与 1.1 相同，另加排序用 partial 索引（§3）。

格式版本按段从左到右按数值比较，缺少的段视为 0：`1.1.1 < 1.2 < 2.0`，`1.2 == 1.2.0`。
若 `format_version` 高于受支持版本，读取器必须拒绝打开（「数据库由更新版本的 Kletka 创建」）。
模式版本仅在表/列变化时提升；索引集合是派生结构，不计入模式版本。

读取器必须校验 `application_id`，遇到其他值应拒绝打开。
若 `user_version` 高于受支持版本 —— 给出明确错误「数据库由更新版本的 Kletka 创建」。
读取器必须通过 `PRAGMA table_info(Games)` 区分 1.0 和 1.1：
存在 `moves_text` 列 → 1.0，存在 `moves_blob` 列 → 1.1。

## 2. `kbf_meta`

键值表（`key TEXT PRIMARY KEY, value TEXT`），`WITHOUT ROWID`。

| 键 | 含义 |
|---|---|
| `created` | 创建时间，ISO-8601 UTC（`2026-01-02T03:04:05Z`） |
| `kletka_version` | 创建该文件的 Kletka 版本（`2.0.0`） |
| `name`, `author`, `description` | 数据库的可选元数据 |
| `format_version` | KBF 格式版本：`"1.0"`、`"1.1"` 或 `"1.1.1"` |
| `zobrist_version` | `position_hash` 函数版本（`1`）—— 2.1.0 预留 |
| `pawn_hash_version` | `pawn_hash` 函数版本（`1`）—— 2.1.0 预留 |
| `games_total` | 棋局总数（含已删除） |
| `games_active` | 有效棋局数（`deleted = 0`） |

`games_total` / `games_active` 是缓存计数器，使 1350 万局的数据库在 0.1–0.3 秒内打开。
若缺少这些键（旧文件），读取器通过覆盖索引 `idx_games_active(deleted, id)` 重新统计并写回。
软删除和新增棋局时必须更新计数器。

## 3. 模式（user_version = 1）

### 字典表

```sql
CREATE TABLE Players  (id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE COLLATE NOCASE);
CREATE TABLE Events   (id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE);
CREATE TABLE Sites    (id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE);
CREATE TABLE Openings (id INTEGER PRIMARY KEY,
                       eco TEXT NOT NULL DEFAULT '', opening TEXT NOT NULL DEFAULT '',
                       variation TEXT NOT NULL DEFAULT '', UNIQUE(eco, opening, variation));
```

`Players.name` 的 `COLLATE NOCASE` 仅对 ASCII 生效；对于西里尔文等字母表，
读取器注册 SQL 函数 `kcontains(haystack, needle)`（不区分大小写的子串查找）并在字典子查询中使用。
`Openings` —— 每个 (ECO, Opening, Variation) 组合一行，空值存为 `''`。

### Games —— 一行 = 一局

| 列 | 类型 | 含义 |
|---|---|---|
| `id` | INTEGER PK AUTOINCREMENT | 稳定 id，不复用 |
| `white_id`, `black_id` | INTEGER NOT NULL → Players | |
| `event_id`, `site_id`, `opening_id` | INTEGER → 字典表 | NULL = 未设置 |
| `result` | INTEGER NOT NULL | `0=*`, `1=1-0`, `2=0-1`, `3=1/2-1/2` |
| `white_elo`, `black_elo` | INTEGER | NULL = “?” / 缺失 |
| `year`, `month`, `day` | INTEGER | 部分日期：`1840.??.??` → `year=1840, month=NULL, day=NULL` |
| `round`, `subround`, `annotator`, `time_control`, `source`, `white_team`, `black_team`, `white_fide_id`, `black_fide_id` | TEXT | NULL = 无此标签；`''` = 标签存在但为空 |
| `ply_count` | INTEGER NOT NULL DEFAULT 0 | 取自 `[PlyCount]` 或按主体统计 |
| `moves_count` | INTEGER NOT NULL DEFAULT 0 | `(ply_count + 1) / 2` |
| `setup` | INTEGER NOT NULL DEFAULT 0 | `[SetUp "1"]` |
| `fen` | TEXT | `[FEN]`，无则 NULL |
| `position_type` | TEXT | `[PositionType]`，无则 NULL |
| `deleted` | INTEGER NOT NULL DEFAULT 0 | 软删除 |
| `moves_blob` | BLOB NOT NULL | **格式 1.1：** 着法编码（§4） |
| `notes_blob` | BLOB | **格式 1.1：** 注释/NAG/变着；无则为 NULL |
| `moves_text` | TEXT NOT NULL | **仅格式 1.0：** 文本棋局主体（已废弃） |
| `content_hash` | INTEGER | 原始棋局文本的哈希（不用于标识） |

格式 1.1 没有 `moves_text` 列；格式 1.0 没有 `moves_blob` / `notes_blob` 列。

索引：

```
idx_games_active(deleted, id), idx_games_white(white_id, deleted),
idx_games_black(black_id, deleted), idx_games_event(event_id),
idx_games_opening(opening_id), idx_games_year(year), idx_games_result(result),
idx_games_welo(white_elo, id) WHERE deleted = 0,
idx_games_belo(black_elo, id) WHERE deleted = 0,
idx_games_moves(moves_count, id) WHERE deleted = 0
```

排序索引（`idx_games_welo`、`idx_games_belo`、`idx_games_moves`）是 partial 索引
（`WHERE deleted = 0`）并附带 `id`：`ORDER BY white_elo DESC, id DESC` 直接走索引、无需排序
（1350 万局时为毫秒级而非分钟级）。`DESC` 时 `NULL`（未知 Elo）排最后，`ASC` 时排最前。
打开时读取器将索引与基准列表比对并重建不一致的索引（`KbfSchema.ensureIndexes`）——
对大型数据库是一次性操作。

### GameHeaders —— 「其他」PGN 标签

```sql
CREATE TABLE GameHeaders (
    game_id INTEGER NOT NULL REFERENCES Games(id) ON DELETE CASCADE,
    ord     INTEGER NOT NULL,
    key     TEXT NOT NULL,
    value   TEXT,
    PRIMARY KEY (game_id, ord)
) WITHOUT ROWID;
```

没有独立列的标签放在这里（Variant、Termination、WhiteTitle、UTCDate、EventDate、SourceDate …）。
`ord` 保留相对顺序。Kletka 的服务标签 `[Deleted]` 不写入（使用 `deleted` 列）。

### PositionHashes —— 2.1.0 预留（2.0.0 中始终为空）

```sql
CREATE TABLE PositionHashes (
    game_id       INTEGER NOT NULL,
    ply           INTEGER NOT NULL,
    position_hash INTEGER NOT NULL,   -- Polyglot key (Zobrist), 64-bit
    pawn_hash     INTEGER,            -- 仅兵结构的 Zobrist
    material_sig  INTEGER,            -- 可选
    PRIMARY KEY (game_id, ply)
) WITHOUT ROWID;
CREATE INDEX idx_pos_hash  ON PositionHashes(position_hash, game_id);
CREATE INDEX idx_pawn_hash ON PositionHashes(pawn_hash, game_id);
```

`position_hash` 等于 Polyglot key（与 Kletka 的 Polyglot 书键相同）；
`pawn_hash` 仅为兵的子力-格键的异或。若 `kbf_meta` 中的 `zobrist_version` /
`pawn_hash_version` 不匹配，读取器必须提示「请重建位置索引」，且不得使用该表。

## 4. 棋局主体编码（格式 1.1）

棋局主体被拆分为 **着法**（`moves_blob`）与 **注记**（`notes_blob`）。
着法序号与最终结果不存储 —— 读取时重建（结果取自 `Games.result`）。
写入时的规范化：`0-0` → `O-O`，`e8Q` → `e8=Q`，`1.e4` → `1. e4`，`;…` 注释原样保留，
`!?` 之类的评注后缀进入注记。

### `moves_blob`

```
[u8 version = 1]
随后每个半回合 2 字节（小端）；需要消歧时 3 字节。
```

| 位 | 字段 | 含义 |
|---|---|---|
| 15..13 | piece | 0=P, 1=N, 2=B, 3=R, 4=Q, 5=K, 6=O-O, 7=O-O-O |
| 12..10 | promotion | 0=无, 1=N, 2=B, 3=R, 4=Q |
| 9 | capture | `x` |
| 8 | check | `+` |
| 7 | mate | `#` |
| 6..4 | to-file | 0..7（`a`..`h`） |
| 3..1 | to-rank | 0..7（`1`..`8`） |
| 0 | has-extra | 后跟 1 字节消歧 |

消歧字节：位 7 = `hasFile`，位 6 = `hasRank`，位 5..3 = file，位 2..0 = rank
（`Nbd2` → file `b`；`R1e2` → rank `1`；`exd5` → file `e`）。

平均每个半回合 2 字节（1.0 中 SAN 文本约 4–6 字节加一个空格）。

### `notes_blob`

```
[u8 version = 1]
记录：varint ply（LEB128）、u8 kind、varint len、len 字节 UTF-8
```

| kind | 含义 |
|---|---|
| 1 | 注释 `{…}` 或 `;…`（原样，含括号） |
| 2 | NAG `$12` |
| 3 | 整个变着 `( … )`（原样，含嵌套括号） |
| 4 | 评注后缀 `!`、`?`、`!!`、`!?` —— 紧接前一个记号打印，**不加空格** |
| 5 | 未识别记号（原样）—— 保证不丢数据 |

`ply` —— 注记出现时已输出的半回合数：`ply = k` 的注记打印在第 `k+1` 着之前。
注记按 `ply` 非递减存储。

文本重建：`1. e4 {c} e5!? 2. Nf3 1-0` —— 记号间用一个空格分隔，`kind = 4` 紧贴前一个记号；
结果由 `Games.result` 追加。对于 FEN 局面中黑方先走的情况，编号从 `1...` 开始。

## 5. PGN ↔ KBF 转换规则

### 导入（PGN → KBF）

- 标签按任意顺序读取（PGN 中顺序无语义）；重复标签取最后一个。
- 标签值原样保存（不做转义）；导出时 `"` 替换为 `'`，`\r`/`\n` 替换为空格。
- 棋局主体为头部块之后的全部内容；仅规范化换行（`\r\n` → `\n`）与行尾空白。
- `[Date]` 解析为 `YYYY.MM.DD`；`??` 或无效部分 → NULL。
- `WhiteElo`/`BlackElo`：`?`、空、非数字 → NULL。
- 源文件编码为 UTF-8（完成字符集转换之后）。
- 无着法的棋局（主体为空）在导入时跳过。

### 导出（KBF → PGN）

标签按规范顺序输出：

```
Event, Site, Date, Round, White, Black, Result        ← Seven Tag Roster（必须最先）
Subround, WhiteElo, BlackElo, ECO, Opening, Variation, Annotator, TimeControl,
Source, WhiteTeam, BlackTeam, WhiteFideId, BlackFideId, PlyCount, SetUp, FEN, PositionType
GameHeaders（按 ord）
```

规则：

- 缺失的必需标签输出占位符：Event/Site/Round/White/Black → `?`，
  Date → `????.??.??`（部分日期为 `1840.??.??`），Result → `*`；
- 可选标签为 NULL → 不输出；`''` → 输出为空值 `""`；
- ECO/Opening/Variation 为空则不输出；WhiteElo/BlackElo 仅在非 NULL 时输出；
- `ply_count > 0` 时输出 PlyCount；
- `setup = 1` 时输出 `SetUp "1"` + FEN；PositionType 非空时输出；
- 然后一个空行与棋局主体。

往返转换在语义上等价于原始 PGN（标签/值与主体一致）；标签顺序变为规范顺序，
`[Deleted]` 不会恢复。

## 6. `.kba` —— Kletka Base Archive

容器：64 字节头部（小端）+ 覆盖 `.kbf` 的 zstd 流。
一个归档 = 一个或多个**分卷**（多分卷）。

| 偏移 | 大小 | 字段 |
|---|---|---|
| 0 | 4 | 魔数 `KBA1` |
| 4 | 4 | `format_version`（int）= 1 |
| 8 | 1 | `transform`：`0 = none`（预留 `1 = moves-v1`） |
| 9 | 1 | `flags`：位 0 = 多分卷（分卷数 > 1） |
| 10 | 2 | 保留（0） |
| 12 | 8 | `uncompressed_size` —— **本分卷**未压缩数据大小 |
| 20 | 32 | **本分卷**未压缩数据的 `sha256` |
| 52 | 4 | `part_index`（0 = `base.kba`） |
| 56 | 4 | `part_count`（≥ 1） |
| 60 | 4 | 保留（0） |

### 打包

1. `VACUUM INTO` —— 数据库的紧凑副本（无空闲页）。**不删除索引。**
2. 每个分卷独立压缩：zstd，单线程（确定性）；长距离匹配（`long = 27`，窗口 128 MB）从等级 20 起启用。
3. 当**压缩后**的文件接近 2 GiB − 32 MiB 上限时立即关闭当前分卷。
   若整个归档能放下，则只有一个分卷（`part_count = 1`、`flags = 0`）；
   更大的数据库会自动生成 `base.kba.001`、… 分卷。
4. 分卷命名：`base.kba`、`base.kba.001`、`base.kba.002`、…

### 解包

- 可指定任意分卷（`base.kba.001` → 以 `base.kba` 为基准）。
- 按 `part_index` 顺序读取；每个分卷用 `uncompressed_size` 与 `sha256` 校验；
  不一致则视为归档损坏，并删除部分文件。
- `transform != 0` 或 `format_version` 高于受支持版本 → 报错。

## 7. 兼容性与迁移

- 模式版本 = `PRAGMA user_version`；格式版本 = `kbf_meta.format_version`
  （按段比较：`1.1.1 < 1.2 < 2.0`；更高的格式无法读取）。
- 打开时将索引与基准列表对齐：缺失或 SQL 不同的索引会被重建；`user_version` 不变。
- 格式 1.0 可读；写入始终为 1.1。没有就地转换 —— 重新导入 PGN。
- 新增列/表通过迁移实现并提升 `user_version`；旧读取器遇到更高的 `user_version` 必须拒绝打开。
- `Games.id` 稳定：删除后保留 `deleted = 1`；id 不复用。
- 2.1.0 中删除棋局同时删除其 `PositionHashes` 行。

## 8. 查询示例

```sql
-- 某棋手（执白）的对局，仅有效
SELECT g.id FROM Games g
JOIN Players p ON p.id = g.white_id
WHERE g.deleted = 0 AND p.name = 'Kasparov, Garry';

-- 按 Elo、年份、结果与 ECO 区间过滤
SELECT COUNT(*) FROM Games g
JOIN Openings o ON o.id = g.opening_id
WHERE g.deleted = 0 AND g.white_elo >= 2500 AND g.year BETWEEN 1990 AND 2000
  AND g.result = 1 AND o.eco BETWEEN 'B01' AND 'B99';

-- 前 10 个开局
SELECT o.opening, COUNT(*) AS c FROM Games g JOIN Openings o ON o.id = g.opening_id
WHERE g.deleted = 0 AND o.opening <> '' GROUP BY o.opening ORDER BY c DESC LIMIT 10;

-- 多条件分页：先取 id 页，再按 IN 取详情（两阶段查询）
SELECT g.id FROM Games g
WHERE g.deleted = 0 AND g.year >= 1990 AND g.result = 1
ORDER BY g.id LIMIT 100 OFFSET 0;
```

## 9. 命令行

```
Kletka --import <file.pgn>          # PGN → .kbf 转换（无图形界面；别名 --convert）
Kletka --pack   <file.kbf> [out.kba]
Kletka --unpack <file.kba> [out.kbf]
```

图形界面中：菜单「База」→「将 PGN 转换为 .kbf 数据库…」「压缩数据库…」「解压数据库…」
「打开 KletkaGigaBase」。
「文件 → 打开…」（`Ctrl+O`）支持 `.pgn`、`.klt`、`.kbf`、`.bin`（Polyglot 书籍）
和 `.kba`（归档会就地解压，并询问是否打开）。

### KletkaGigaBase 文件命名

- 文件名：`KletkaGigaBase<年份>-<罗马数字季度>.kbf`，例如 `KletkaGigaBase2026-IV.kbf`。
- 设置项：`base.gigabase.directory` — 文件夹（默认 `<config>/bases/KletkaGigaBase`），
  `base.gigabase.file` — 上次打开文件的完整路径。
- 「打开 KletkaGigaBase」的选择顺序：
    1. `base.gigabase.file`（若文件存在）；
    2. 否则取 `base.gigabase.directory` 中最新（按修改时间）的 `KletkaGigaBase*.kbf`；
    3. 否则取该文件夹中任意 `.kbf`；
    4. 都没有 — 显示包含文件夹路径的提示。
- 打开后，所选路径写入 `base.gigabase.file`。

「База」菜单：`Ctrl+I` — 将 PGN 转换为 `.kbf`；`Ctrl+G` — 打开 KletkaGigaBase。

## 10. 实测数据

| 数据集 | 对局数 | PGN | `.kbf` | `.kba` |
|---|---|---|---|---|
| TWIC Collection（完整） | 3 634 717 | 3.12 GB（900 B/局） | 2.82 GB（812 B/局），格式 1.0 | 724 MB zstd-19（×4.01） |
| 合成 100k（≈ Gigabase 画像） | 100 000 | 44 MB（460 B） | 39.6 MB（415 B），格式 1.0 | — |
| Lumbra Gigabase OTB Complete | 13 479 096 | 12.43 GB（922 B/局） | 12.70 GB（942 B/局），格式 1.0 | ≈3.1–3.3 GB zstd-19 |
| Lumbra Gigabase OTB Complete（格式 1.1.1） | 13 479 096 | 12.43 GB | 8.06 GB（598 B/局） | — |

导入：TWIC —— 645 → **10 048 局/秒**（优化后 ×15.6：删除索引、批量写 `GameHeaders`、
`synchronous = OFF`、显式 `id`）；Gigabase —— 6 979 局/秒（41 分钟），
含索引与 `ANALYZE` 的完整周期约 1.5 小时。导入内存 60–110 MB（恒定）。
打开 1350 万局的数据库 —— 0.1–0.3 秒（计数器来自 `kbf_meta`）。
导入后 `VACUUM` 只减少 ~1–3% —— 默认关闭。

导入 13 479 096 局（格式 1.1.1）：1408 秒（**9 575 局/秒**），`.kbf` 8.06 GB（598 B/局），
打开数据库 16 毫秒。
无过滤条件的 Elo 排序：首页直接由 partial 索引给出；1350 万局时重复查询 3–5 秒
（索引重建后的第一次更久）。
格式 1.1 的 `.kba`：1.93 GiB（等级 19）/ 1.84 GiB（等级 22）——低于单文件 2 GiB 限制
（GitHub Releases）；多分卷作为兜底保留。