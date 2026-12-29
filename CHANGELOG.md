# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

**Read this changelog in:**
[🇬🇧 English](CHANGELOG.md) |
[🇷🇺 Русский](CHANGELOG.ru.md) |
[🇨🇳 中文](CHANGELOG.zh.md)

**Project documentation:**
[🇬🇧 English](README.md) |
[🇷🇺 Русский](README.ru.md) |
[🇨🇳 中文](README.zh.md)

---

## [2.0.0] - 2026-12-29

> **A New Year release and Kletka's first anniversary.** The project was conceived on
> 29 December 2025 and the first public releases have been shipping since 14 August 2026 —
> exactly one year after the start, on 29 December 2026, comes 2.0.0: Kletka's own database
> on SQLite (`.kbf` / `.kba`), Java 25 LTS and JavaFX 25.

### Added

**Kletka database (`.kbf`, SQLite)**

- **The `.kbf` database format (KBF 1.1).** A regular SQLite 3 file: `PRAGMA application_id = 0x4B424631`
  (KBF1), `PRAGMA user_version = 1` (schema version), `kbf_meta.format_version = "1.1"`. Schema v1:
  `Players / Events / Sites / Openings` dictionaries, `Games` (normalized headers, `result`, Elo, partial
  date, `ply_count / moves_count`, `setup / fen / position_type`, soft delete `deleted`, `content_hash`),
  `GameHeaders` (other PGN tags in source order), an empty `PositionHashes` (2.1.0 groundwork),
  12 indexes, including the partial indexes `idx_games_welo / belo / moves` (`WHERE deleted = 0`).
- **Game body codec (structural SAN).** `Games.moves_blob` — ~2 bytes per ply (piece, promotion, capture,
  `+` / `#`, target square, optional disambiguation byte); `Games.notes_blob` — comments, NAGs, variations
  and `!?` suffixes bound to a ply. Move numbers and the result are restored on read. 1.0 databases
  (`Games.moves_text`) remain readable: the version is detected from `PRAGMA table_info(Games)`.
- **PGN → `.kbf` conversion:** `PgnRecord`, `PgnToKbfImporter`, `PgnImportPlanner`. Streaming import
  (one game in memory), batch commits, `synchronous = OFF`, WAL → DELETE, dropping and recreating indexes
  after the insert, `ANALYZE`, phases `indexes / analyze / vacuum`, cancellation that deletes the partial file.
- **Automatic threshold for large PGNs:** a file larger than 2 GiB or with more than 1.5 million games is
  automatically converted to `.kbf` when opened (the PGN browser does not open such a file — it would OOM).
- **`.kba` (Kletka Base Archive):** a 64-byte header (`KBA1`, `format_version`, `transform`, `flags`,
  `uncompressed_size`, `sha256`, `part_index`, `part_count`) + zstd. Packing: `VACUUM INTO` → zstd
  (level 19 or 22, LDM from level 20), single-threaded; a part is closed when 2 GiB − 32 MiB of
  **compressed** data is reached, so an archive usually consists of a single part, while large databases
  are split into `base.kba.001…`. Unpacking is done part by part with size and sha256 verification;
  cancellation deletes the `.part`.
- **"Database" menu:** "Convert PGN to .kbf database…" (`Ctrl+I`), "Compress database…",
  "Unpack database…", "Open KletkaGigaBase" (`Ctrl+G`), "Statistics", "Information".
  The `Ctrl+I` and `Ctrl+G` accelerators are duplicated in `ChessBoardView`
  (`ContextMenu` accelerators do not fire).
- **Overwrite protection on conversion:** if `<name>.kbf` already exists next to the `.pgn`, conversion is
  not started — a message shows the full path to the existing database; the user decides whether to rename,
  delete or move it.
- **"File → Open…" (`Ctrl+O`)** — a single dialog: `.pgn / .klt / .kbf` → browser, `.bin` → Polyglot book,
  `.kba` → unpack next to the archive and offer to open the database.
- **"File → Create…" (`Ctrl+Shift+N`)** — create an empty file and open it in the browser right away:
  a Kletka `.kbf` database (schema + `kbf_meta`, 0 games) or an empty `.pgn` (the index is built on open).
  The extension is appended by the selected type, and an existing file is never overwritten.
- **Gigabase settings:** `base.gigabase.directory` (default `<config>/bases/KletkaGigaBase`),
  `base.gigabase.file` (last opened file), a "KletkaGigaBase folder" row in the settings dialog.
  File selection: remembered file → newest `KletkaGigaBase*.kbf` in the folder → any `.kbf` in the folder;
  the database name is `KletkaGigaBase<year>-<quarter in Roman numerals>.kbf`. If no database is found,
  the user is asked to pick a folder.
- **Data abstraction:** `GameDataSource` (+ `GameDataSourceFactory`), `PgnFileDataSource` (`.pgn / .klt`),
  `SqliteDataSource` (`.kbf`); `PgnFileBrowser` works only through `GameDataSource`; window titles are
  `[PGN] file.pgn` / `[DB] file.kbf`.
- **SQL search and sorting** in the `.kbf` browser with parity to `.klt` (Cyrillic surnames, `ignoreColours`,
  result "OR", years / moves / ECO / Elo + swap, event / opening, sorting, pagination); locked in by
  `SearchParityTest` across the whole criteria matrix.
- **Unified copy/paste of games** between `.pgn` and `.kbf` (`.kbf` now accepts pastes: `pasteGames` in
  a single transaction, ids appended, `kbf_meta` counters updated once).
- **Multi-game loading (Polyglot book from selected games) for `.kbf`:**
  `MultiGameBookBuilder.buildForSource` reads games one by one via `GameDataSource.readGame`, sharing the
  parsing code with the `.pgn` branch (main line → `Board` → Zobrist → `[wins, losses, draws]`, cut at
  the third repetition); limit 10,000 games, `[SetUp "1"]` positions are skipped.
- **Headless CLI:** `Kletka --import` (alias `--convert`) `<file.pgn>`, `--pack <file.kbf> [out.kba]`,
  `--unpack <file.kba> [out.kbf]` — without starting JavaFX.
- **`KBF-spec.md`** (+ `KBF-spec.en.md`, `KBF-spec.zh.md`): identification, `kbf_meta`, schema, move codec,
  PGN ↔ KBF rules, `.kba`, compatibility, query examples, measurements.

**PGN browser and search**

- **Index format `.klt` — version 2:** Elo ratings of White and Black added to the entry; format version
  v1 → v2; an old index is re-indexed automatically.
- **Rating columns** (White / Black) in the PGN browser.
- **Dedicated search and sorting window:** search by White player / Black player / either, result, moves,
  White / Black / either rating, event name, year. Sorting moved to the search window; only one sort is
  active at a time — a new choice cancels the previous one.
- Navigation buttons got ids `nav-first`, `nav-prev`, `nav-next`, `nav-last`.

**UI**

- i18n keys (ru / en / zh) for all new menu items, compression and unpack dialogs, conversion phases,
  zstd levels and Gigabase messages.

### Changed

- **Java 25 LTS + JavaFX 25** (Liberica Full JDK 25): `maven.compiler.release = 25`,
  `javafx.version = 25.0.1`.
- **Memory-mapped books without `sun.misc.Unsafe`:** `PolyglotBookParser` maps the book via
  `FileChannel.map(READ_ONLY, 0, size, Arena.ofShared())` + `MemorySegment.asByteBuffer()`, `Arena.close()`
  in `close()`; `PolyglotBookWriter` writes a new/empty book with a buffered stream; `System.gc()` and
  `Thread.sleep(100)` removed from `BookManager.saveBook`.
- **JVM launch options cleaned up:** legacy `--add-opens` (`sun.misc`, `sun.nio.ch`, `jdk.internal.ref`)
  and `--add-exports` into JavaFX internals removed (the code did not use them);
  `--enable-native-access=ALL-UNNAMED,javafx.graphics,javafx.web` added (JEP 472).
- **Analysis panel:** `go depth 5000` → `go movetime` (`ANALYSIS_MOVETIME_MS`); the `isShouldSkip` heuristic
  that dropped short PVs removed; PV numbering comes from the FEN (fullmove) with a fallback to ply;
  PVs are legality-checked and cut at the first mismatch; `multiPvInfo` → `ConcurrentHashMap`;
  `lastBestMove` is filled on `bestmove`; `stopAnalysis()` without `Thread.sleep(50)`.
  In `ChessBoardView.updateEngineAfterMove()` `ucinewgame` and `go infinite` are gone and analysis restarts
  through a single point (`sendCurrentPositionToEngine()`, 200 ms debounce).
- **Notation (WebView):** `ScrollPane` / `applyDocHeight` removed, the WebView is placed directly with
  `VBox.setVgrow` (native scrolling); the HTML shell is loaded once, then `innerHTML`; `splitVisitorHtml()`;
  scrolling and highlighting go through DOM / JS (`scrollIntoView`, `highlightMove`); `contain: paint`
  removed from `.variation`.
- **Variation choice dialog:** `VariationChoiceDialog` gained `confirmDefault()`, `cancel()`,
  `getActiveDialog()`, keeps a `Stage` reference; mouse behaviour aligned with keyboard behaviour.
- **File management:** "Import PGN to database" renamed to "Convert PGN to .kbf database" (the database is
  created from scratch; importing games into an existing database is a 2.1.0 task). The unsaved-changes save
  dialog no longer asks "file or database" — it goes straight to `FileChooser → SaveGameDialog → PGN write`.
- **Conversion progress:** phases `indexes / analyze / vacuum`; index creation is step-by-step
  ("Index 3 of 12: idx_games_white") with ETA, `ANALYZE` and `VACUUM` have no percentage. The completion
  dialog shows the `.kbf` size and time; the compression dialog shows the archive size, the size after
  `VACUUM` and the source file; zstd level choice (19 — fast, 22 — maximum) with 19 as the default for
  databases larger than 2 GB.
- **Fast `.kbf` open:** `games_total / games_active` counters in `kbf_meta` with an index-based fallback;
  opening a 13.5M-game database takes 0.1–0.3 s.
- `KbfMeta.format_version` is a string (`"1.0"` / `"1.1"`) instead of an int; `user_version` stays 1.
- `MainController` split into `UiFeedback`, `BrowserController`, `ImportController`, `CompressController`;
  the public surface of `MainController` is preserved (delegates).
- `TableView.CONSTRAINED_RESIZE_POLICY` → `CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN`;
  `UpdateChecker`: `new URL(String)` → `URI.create(...).toURL()`.
- "Help → Shortcuts" brought up to date (`Ctrl+O`, `Ctrl+I`, `Ctrl+G`, `Ctrl+Shift+N`).
- Version bumped to **2.0.0** (`project.version`, `app.version`).

### Fixed

- **PGN encodings (CP1251 / BOM).** On conversion without prior indexing, Russian names and headers from
  Windows files ended up in the database as `U+FFFD` (mojibake). Added
  `PgnEncodingConverter.charsetFor()` and `openReader(Path, InputStream)` — a `BufferedReader` with a `REPORT`
  decoder, BOM stripped via `mark(1)` / `reset`; `PgnToKbfImporter` and `PgnFilePreparer` read PGNs only
  through `openReader`, the file on disk is not rewritten. Tests for CP1251, UTF-8-BOM and `openReader` added.
- **SQLite query plan at `LIMIT 1`:** `SCAN pw + TEMP B-TREE` (84 s on 13.5M games) → two-phase `query()`
  (id page without joins, then details via `IN` in batches of 500) — 9 ms.
- **Engine / analysis panel:** analysis "hang" at `= 0.00 / —`; PV numbering on a Black move
  (`1... c4++ 1. Kb1`); `Platform.runLater` race (a PV from the previous position applied to a new board —
  `tempBoard` corruption, `MoveGeneratorException`, `ArrayIndexOutOfBoundsException: Index 64`);
  `SanGenerator.getDisambiguation()` wraps `board.legalMoves()` in `try/catch`; `stopAnalysis()` no longer
  blocks the FX thread or duplicates `stop`.
- **Notation:** white screen and disappearing notation on macOS and Linux, WebKit memory growth; scrolling
  when jumping to the root of a large game.
- **Navigation:** a second "forward" press while the fork dialog is open confirms the default variation,
  other navigation buttons cancel the choice; the endless `showBranchChoiceDialog` re-schedule removed;
  window blocking via `mouseTransparent` removed — replaced by targeted `isAnyDialogOpen()` guards in
  `handleTileClick()`, `setOnDragDetected()`, `JavaScriptBridge.onMoveSelected()`.
- **Large PGNs (3.2 GB):** double index residency in memory on save / delete / edit / duplicate / batch
  delete (the old index copy is released before the new one is loaded); batch delete — fixed index byte
  writing after deletion.
- **macOS: drag-and-drop "grabs by the corner"** (JDK-8333919) — fixed by moving to JavaFX 25, the
  click-to-move workaround is no longer needed.
- `resetWithNewBoard()`: fixed `setBoard → refreshBoard` order in the branch without a start position.
- **`.kbf` / `.kba`:** `KbaArchive.pack` — `ClosedChannel` when writing the header (patched through a
  separate `FileChannel.open`); a part is closed by compressed size, read size limited to the part limit;
  `VACUUM INTO` during compression shrinks the unpacked `.kbf` relative to the source (the post-`VACUUM`
  size is shown separately).
- **PGN index:** `fullEntry()` takes real offsets from `.klt` (garbage was read otherwise); opening a file
  no longer resets the board / notation / book; first-game autoload is one-shot and only for the first browser.
- **Move codec:** move numbers are not normalized globally (it broke variations in brackets); correct
  numbering when Black moves first (`1... Nf6 2. …`); unrecognized tokens go to `notes_blob` verbatim and
  no longer break parsing.

### Performance

| Item | Value |
|---|---|
| TWIC full (3,634,717 games) | PGN 3.12 GB (900 B/game), `.kbf` 2.82 GB after `VACUUM` (812 B/game), zstd-19 → 724 MB (**×4.01**) |
| TWIC import before / after optimization | 645 → **10,048 games/s** (**×15.6**) |
| Synthetic 100k (≈ Gigabase profile) | PGN 460 B/game, `.kbf` 415 B/game, import 15,777 games/s |
| Lumbra Gigabase OTB Complete | 13,479,096 games; PGN 12.43 GB → `.kbf` 8,055.6 MB (**598 B/game**), import 1,408 s (**9,575 games/s**), open **16 ms** |
| Gigabase `.kba` | 2,022,498,678 B (**1.88 GiB**), 1 part, zstd-22, ratio **×4.18**, 7,462 s (≈ 2 h 4 min) |
| Import memory | 60–110 MB (constant) |
| `.kbf` browser page of 50 rows | 25 ms (was 84 s on the first Elo sort without filters) |

- Import speed-up comes from dropping indexes during the insert, batching `GameHeaders`,
  `synchronous = OFF` and explicit `id`.
- `ChessBoardView.refreshBoard()`: `boardRefreshScheduled` guard — at most one `GridPane` rebuild per FX
  pulse; duplicate notation and board refreshes removed (`executeMove()`, `navigateToMoveInVariation()`,
  `applySnapshot()`, `applyVariationChoice()`, `makeCurrentVariationMainLine()`,
  `clearAllAnnotationsAndComments()`, `setNavigationMode()`); `refreshDisplay()` delegates to
  `updateNotationView()` without the double `refreshFromMainLine` + `updateNotationDisplayWithVisitor`.

### Removed

- "Database" menu items: "Connect" (`Ctrl+D`), "Open last", "Search" (`Ctrl+Shift+F`) — they belonged to
  the old `FileSystemRepository`.
- `@Deprecated` `AppPreferences` methods: `saveDatabasePath`, `getDatabasePath`, `saveLastOpened`,
  `getLastOpened`, `resetDatabaseSettings`.
- `MainController` stubs: `connectToDatabase`, `openLastDatabase`, `searchDatabase`, `showSearchResults`,
  `loadGameFromDatabase`, `showFutureImplementationMessage`, `exportCurrentGameToPgn`,
  `importPgnFromClipboard`, `saveToDatabaseWithDialog`; `pgnService` field, `initPgnService()`,
  `DEFAULT_DATABASE_DIR` constant.
- Menu items and hotkeys "Export current game" (`Ctrl+E`) and "Import from clipboard" (`Ctrl+Shift+V`),
  the "Save to database" button in the save dialog, and the matching Shortcuts entries.
- The "not implemented" stub for multi-game loading from `.kbf`.
- The `sun.misc.Unsafe.invokeCleaner` reflection hack (`PolyglotBookParser.unmap`, `PolyglotBookWriter.unmap`).
- The old sorting and search model in the PGN browser (replaced by the search window).

### Build / Toolchain

- maven-compiler-plugin 3.14.1, maven-shade-plugin 3.6.0 (classfile 69), maven-surefire-plugin 3.5.4,
  JUnit 5.13.4, Lombok 1.18.48 with explicit `annotationProcessorPaths` (annotation processing is disabled
  by default since JDK 23).
- `maven-shade-plugin`: `ManifestResourceTransformer` (with `<mainClass>`) and `ServicesResourceTransformer`
  are separate `<transformer>` elements — otherwise the build fails on configuration parsing.
- Windows installer: `jpackage` on JDK 25 requires **WiX 5.0.2** with the
  `WixToolset.Util.wixext/5.0.2` and `WixToolset.UI.wixext/5.0.2` extensions (WiX 7 does not work:
  WIX7015 / OSMF EULA).
- `jpackage` gets `--input target/jpackage-input` (antrun): `test-classes`, `surefire-reports`,
  `maven-archiver`, `original-Kletka-*.jar` no longer end up in the package.
- `control` for deb/ubuntu: extended `Depends` (gtk3, gl1, alsa, xrender1, xtst6, t64 alternatives for
  trixie/noble).
- Docker images: Liberica Full JDK 25, `fedora:43`, fixed `find` priority for `LIBERICA_HOME`;
  `.dockerignore` — build context without `target` / `.git`.
- CI: `java-version: 25` (Liberica `jdk+fx`), WiX 5.0.2 installed via `dotnet tool`.
- `.mvn/jvm.config`: `--sun-misc-unsafe-memory-access=allow` — silences Lombok compile-time warnings
  on JDK 25.
- Tests: **1319** green on JDK 25 (Windows, Debian Trixie, Fedora 43 in containers); new:
  `KbfSchema`, `SqliteDataSource`, `PgnToKbfImporter`, `PgnImportPlanner`, `ImportCli`, `SearchParityTest`,
  `KbaArchive`, PGN encoding tests.
- Manually verified: PGN (mate in 1/2, K+R vs K, 3 GB, 20+ games, variation tree, a window > 5000 nodes);
  BOOK (level list, selection / scroll, clicks, keyboard, navigation buttons, font size, `Alt+Z`,
  PGN ↔ BOOK); Linux (Debian Trixie, ES2, GTK3) — no white screen or memory growth.

### Known Limitations

- `netscape.javascript.JSObject` is marked for removal in JDK 25 (the `jdk.jsobject` module moves from
  the JDK to JavaFX) — the code is unchanged, suppressed with `@SuppressWarnings("removal")` in `NotationView`.
- Linux / Wayland: dialog focus (JDK-8353643) — to be re-checked on JavaFX 25.
- `jpackage` without `--add-modules` pulls all Liberica Full modules into the runtime (~290 MB):
  `.deb` ≈ 137 MB, `.rpm` ≈ 145 MB, installed size ≈ 353 MB. Trimming the module set is a separate task.
- PGN encoding autodetection covers UTF-8 (with and without BOM), UTF-16 LE/BE and Windows-1251;
  KOI8-R and ISO-8859-5 are not detected (they lead to a decoding error rather than mojibake).
- Importing games into an **existing** `.kbf` database, positional indexes (`PositionHashes`),
  `position_hash / pawn_hash / material_signature` — 2.1.0 tasks.
- The `KletkaGigaBase` database is distributed separately (repository `AndreyKhrypach/KletkaGigaBase`,
  data under CC BY-NC 4.0, data author Lumbra) and is not part of Kletka distributions.

---

## [1.9.0] - 2026-XX-XX

### Added

- **Polyglot book → PGN → variation tree** — **Books → Save book as PGN…** converts the currently loaded book into a full PGN variation tree: width 10, cap 60 plies per line, node budget 200,000 per root variation, transposition detection. A 220,000-node book is converted into a normal tree; `bin → pgn → bin` round-trip keeps all data. The PGN file is **not** opened automatically — the app stays in BOOK mode until you open the saved file yourself.
- **Lazy ("windowed") notation rendering** for trees above 5,000 nodes: the root → current-move path is printed plus alternative previews at every node of the path; **▼ more 20** extends the window forward. Games ≤ 5,000 nodes render entirely as before.
- **Variation list with tree indents** (`├─` / `└─`) and a vertical guide line to the parent move; `▸` expands the tail of a variation (up to 8 moves), a move click navigates, `(+N)` opens a variation picker.
- **Rebuild variation tree** — right-click context menu in the notation.
- **Copy PGN buttons** under the notation: **Copy PGN** (plain text) and **Copy PGN (Unicode)** (figurine symbols), for quickly forwarding a tree or pasting it into a document.
- **Moves column in the PGN browser** — column order is `ECO`, then `Moves`, then the rest; replaces the opening-name column.
- **Filtering games by move count** — new `Moves` field in the game filter.
- **Separate folders for positions and games** in Settings: *Save position to PGN* (Ctrl+Shift+E) suggests the positions folder, saving/exporting games suggests the games folder.
- **Position export keeps metadata** — players, event, date, ECO/opening and result headers are written into the extracted PGN.
- Engine shows **pawn promotion** during analysis.

### Changed

- **Opening detection is skipped for loaded and set-up positions** — there is no start-position check, so arbitrary positions are never labelled with an opening name.
- **Language switching is applied after an application restart** — dynamic (runtime) switching was removed intentionally.
- **Settings stubs for SQLite** are marked as groundwork for 2.0.
- `PgnFileBrowser.loadGame` / `editSelectedGame` no longer call `PgnParser.parse()`: headers are read by a line scan, the tree is built once in `parseToGameTree`.
- `plyCount` is taken from the `[PlyCount]` header, falling back to the main-line length; the full-tree `findMaxPly` walk is gone.
- `nodeUuid` is generated by an `AtomicLong` counter (16 hex chars) instead of `UUID.randomUUID()`: −250…300 ms per parse, −14 MB heap.
- `MoveParser` uses manual SAN parsing: no `Pattern.compile` / `replaceAll` per move (4–6 compilations → 0), no eager `board.getFen()` calls in `log.trace` arguments.
- `HashUtils` hashing runs on the parse thread, not on the FX thread; for trees above the threshold `updateCurrentGameData` no longer rebuilds the PGN on every tree change.
- Diagnostic timings moved to `debug`; the production log is clean.
- Code cleanup: 140 compiler warnings → 7 (the remaining ones are intentional); unused language keys removed.

### Fixed

- **Castling validation** now checks that the moved piece is the king — a queen or rook move is no longer accepted as castling.
- **BOOK mode**: a Black move is rendered with an ellipsis — `1… e5`, not `1. e5`.
- **Game pagination while filtering** — game bodies are now displayed for filtered results as well.
- **Stockfish move/variation handling** — when the move or variation already exists, the engine navigates to it instead of offering to create a new variation on an existing move.
- Double parsing of the same PGN when a game is clicked in the browser.
- `showNotification` (`showAndWait`) in the load path blocked the JavaFX Application Thread for up to 4 s.
- `WebEngine.getLoadWorker().stateProperty()` listener leak — one listener per render; replaced by a single permanent listener.
- Up to five full HTML builds (34 MB) per load; coalesced into a single render per FX tick.
- A move click performed a recursive walk of the whole tree; the node is now taken from the rendered-window index (O(1)), and highlighting is re-applied without rebuilding the HTML.
- Double `onMoveSelected` invocation (inline `onclick` + delegated listener) — navigation fired twice.
- `VariationParser.updateMoveNumber`: the move number was truncated but parsed from the original string — `NumberFormatException` on 111,617 tokens, plus WARN spam.
- `nextparent` self-healing on a repeated `addMoveToTree` (infinite loop and GC thrashing).
- Notation did not scroll: coordinates were compared in different units and content height was read before the layout pass.
- The game appears in the notation before the browser window collapses (previously the browser jumped down immediately, leaving an empty notation for ~5 s).

### Performance

| Operation | Before | After |
|---|---|---|
| Opening a PGN after book conversion (uho-pohl, 1.6 MB) | 14.5 s | 4.2 s |
| `tokenize` (400,637 tokens) | ~0.8 s | ~1.1 s ¹ |
| `parseMoves` (220,307 moves) | 4,956 ms | 2,918 ms |
| `convertSanToMove` total | 1,786 ms | 666 ms |
| Notation render (DOM ready) | 11,435 ms | 10–16 ms |
| HTML document | 34.3 MB / 510,395 nodes | 36.8 KB / 16 nodes |
| Move lookup by click | O(N) over the whole tree | O(1) |

¹ grew with the file size (1.58 → 1.60 MB after the converter); the algorithm is unchanged.

### Limitations

- For trees above 5,000 nodes the PGN is not rebuilt from the tree on every change — annotations made in such a tree reach the saved file only through an explicit save. In BOOK mode annotations are disabled.
- The variation window shows one nesting level at a time; deeper branches are reached by navigation.
- **Tested configuration:** 16 GB RAM on Windows and Debian Linux. On systems with less memory the app still uses dynamic heap sizing (`MaxRAMPercentage=70`), but such configurations were not part of the release testing matrix — with large PGN files you may see low-memory warnings or slower performance.

## [1.8.1] - 2026-11-14

> Hotfix release — it did not make it into the changelog at the time.

### Fixed

- **Critical PGN encoding bug (Windows-1251)** — Russian player names and comments turned into mojibake (`???`, `���`, boxes) when opening PGN files from ChessBase on macOS and Linux. Encoding autodetection is fixed; if you hit this problem, update to 1.8.1.
- **Indexing progress bar** improved for large databases.
- **Backup (`.bak`) creation logic** fixed.

### Documentation

- Linux config path documented as `~/.config/kletka/config.properties` (lowercase `kletka`) — the documentation now matches the code; the code was left unchanged so that existing users do not lose their settings.
- Encodings and locale requirements described (UTF-8 locale, `fonts-noto-cjk` for the Chinese UI).

## [1.8.0] - 2026-11-13

### Added

- **Multi-game loading into a Polyglot book** — the headline feature of this release. The user selects games in the PGN browser → presses Enter → under the hood a Polyglot book is instantly created in a temporary folder → it is immediately loaded into BOOK mode. The user instantly sees all moves and opening variations. No "Save As" dialogs, no extra clicks. Supports up to 10,000 games at once, with load progress and browser minimization.

- **Mass comment removal in PGN files** — new item in the File menu. Allows removing comments across an entire PGN file, as well as removing all comments for a single game. Works streaming: a ~1 GB file (900,000 games) is processed in ~2.5 minutes without loading into memory. Suitable for large PGN databases.

- **MultiGameBookBuilder component** — builds a book from selected games (up to 10,000) with threefold-repetition checking (the game is truncated at creation — moves after a draw are not included).

- **PgnToBookConverter component** — converts * → DRAW (weight=1); fixed SAN parser (b3, bxc3, b6 — pawn, not bishop); added BuildOptions.forMultiGame() (300 half-moves).

- **BookManager** — new methods: temporaryMultiBook, promoteTemporaryToPermanent (with allowOverwrite), discardTemporaryMultiBook, auto-rename (1).bin, closing mmap before move.

- **PgnFileBrowser.startMultiGameLoad** — UI trigger (Enter on multi-select), 10,000 limit, progress, browser minimization.

- **MainController.loadMultiGameBook** — loads the temporary book.

- **MainController.handleLoadedBookBeforeAction** — single save/discard/cancel entry point: for a temporary book — always asks; for a regular one — only when there are changes.

- **MoveNavigationController** — threefold-repetition check in BOOK mode: both with the mouse (navigateToMoveInVariation) and the keyboard (selectCurrentVariation).

- **WINDOW_CLOSE_REQUEST** — combined condition + return (no double dialogs).

### Fixed

- **Exporting a position from a game to PGN** — the move number is now reset on export. ✅

- **Save order** — the user first chooses where to save, and only then what to save (game data). ✅

- **Resetting a game to a new one** — fixed the save check for terminal positions (checkmate, stalemate). Previously nothing was offered. ✅

- **Position set up but not modified** — if the position differs from the initial setup and no moves have been made, the user is now prompted to save changes. ✅

- **Move numbering from a loaded PGN file** — when the specification does not require a specific move number, numbering in Kletka could start from move 0 instead of move 1. Fixed. ✅

- **Engine not finding tactics** — the strongest continuation was not shown even with a large list of variation lines, and worked only via "Show best move". The strongest continuation is now found correctly. ✅

- **Bug when creating a Polyglot book** — a pawn move from the "b" file was interpreted as a piece (bishop) move, causing moves to be lost. Fixed. ✅

- **Protection when holding navigation keys, Space (engine), or clicking navigation buttons rapidly** — variation choice dialogs now close in time, and the engine has time to process the side to move. ✅

- **Engine evaluation reset** — when loading a game from a PGN file or a position, the engine evaluation (or the engine itself) is now reset. ✅

- **Mate position and engine launch** — when a mate position is set up and it is the mating side's turn, attempting to launch the engine shows a message that the position is impossible and blocks the launch. ✅

### Performance

- **Loading complex games** — improved the variation naming algorithm; speed increased 5–6×. ✅

### Changed

- **Dynamic JVM memory allocation** — instead of a hard-coded -Xmx4g, the app now uses -XX:MaxRAMPercentage=70.0. The application automatically adapts to the machine's RAM (4 / 8 / 16 / 32 GB and more) and no longer fails on low-memory systems.

- **Creating a Polyglot book from large PGN files**:

  - Added a low-memory warning — estimated from the number of games in the file.

  - Fixed the SAN parser (b3, bxc3, b6 — pawn, not bishop): games are no longer truncated, and the resulting book is fuller. This increased memory consumption on large files — hence the switch to dynamic JVM memory allocation.

### Known Issues

- **macOS: Drag-and-drop** — the piece "grabs by the corner" due to a known JavaFX bug JDK-8333919 (dragViewOffsetX/Y are ignored). Workaround: use click-to-move (click on a piece → click on a square).

## [1.7.0] - 2026-10-22

### Added

- **Create Polyglot book from PGN file** — new feature in **Books → Create Book from PGN...**. Unlike "Export game tree to Polyglot" (1.5.0, one game/repertoire), this function builds a **statistical book** from **multiple games**. Games are traversed along the main line (without variations and comments), statistics (wins/losses/draws) are collected for each move, and the move weight is calculated (`wins*2 + draws`). Supports databases of any size (900,000+ games). The result is a `.bin` file compatible with Stockfish, Leela, ChessBase, and Scid.

- **Automatic update check** — on launch, Kletka sends one HTTPS request to the GitHub API to check for a new version. If an update is available, a **🔄 icon** appears in the top menu. Clicking it opens the releases page. The request is anonymous: only the `User-Agent` (Kletka-UpdateChecker) and IP address are sent (as with any HTTPS request). No personal data is collected. Manual check is available in **Help → Check for updates**.

### Performance

- **PGN indexing accelerated 21×** — 900,000 games are indexed in **~50 seconds** (previously ~17 minutes). Achieved thanks to:
  - `HeaderOnlyParser` — a lightweight parser that reads **only headers**, without tokenizing the body (comments, variations).
  - `BufferedOutputStream` when writing `.klt` — instead of 14.4M system calls, a 1 MB buffer is used.
- **Batch processing accelerated 2×** — `PgnBatchOperation` now calls `saveIndex` once at the end of the loop (not after each game), and `BATCH_SIZE` is increased from 500 to 1000. Deleting/inserting 100,000 games is noticeably faster.

### Fixed

- **Critical parser bug: hang on games with nested variations** — games like Spassky-Larsen (with NAG, comments, and deep nesting) no longer cause infinite recursion in `findMaxPly`. The cause was path duplication through `oldMainLine` (fork architecture). Solution: `Set<ParentNode> visited` + skipping `oldMainLine` during traversal (its chain is reachable via `node.next`).
- **NAG annotations (`$1`, `$5`, `$142`)** no longer break the game. Previously `MoveAnnotation.fromSymbol("$1")` returned `null`, and the game might fail to load.
- **Dialog focus on Linux (Wayland)** — the variation choice dialog (`VariationChoiceDialog`) now correctly receives focus and mouse clicks on **Debian Trixie**, **Fedora 41+**, **Ubuntu 24.04+**. Solution:
  - `ListView` replaced with `VBox` + `Button` (ListView virtualization conflicts with Wayland).
  - `Modality.NONE` + `setMouseTransparent(true)` on the scene root — bypasses `Focus Stealing Prevention` in GNOME.
  - Forced `requestFocus()` on the first button in `setOnShown`.
  - Removed dependency on `-Djdk.gtk.version=2` (GTK 2 is no longer required).
- **Pawn promotion for the engine** — `makeEngineMove()` no longer opens the promotion dialog. Added `convertUciToMove(String, Board)`, which respects the promotion piece from the engine's UCI string.
- **Data loss during position setup** — added `hasBodyChanges()` check in `setupPosition()`, the save dialog is now shown before setup.
- **Saving to the wrong place** — in `showSaveDialogBeforeLoading()`, `pgnService.saveGame()` is replaced with `saveGameDataWithChoice()`. The user chooses: save to a PGN file or to the database.
- **Move numbers during setup** — in `PositionSetupDialog`, `removePieceFromSquare()` and other methods are fixed to reset `fullMoveNumber` to 1 (instead of carrying it from the old game).
- **Castling rights** — castling rights are now truly guaranteed during position setup (fixed a bug where rights were lost).
- **Highlighting of possible moves stuck** — added clearing of `selectedSquare` and `possibleMoves` in `setBoard()`. Green dots no longer remain after navigation.
- **Phantom hotkey** — removed `Ctrl+Shift+E` from the help for engine configuration (it wasn't in the code anyway).
- **`PgnFilePreparer` no longer overwrites `[Deleted]`** — if the tag already exists, it is left as is (append-only semantics). If not, it is added based on the presence of the game body. Fixed the "resurrection" of deleted games during re-indexing.

### Changed

- **`PgnIndex`** — `addEntry()` and `updateEntry()` now run in **O(1)** (instead of O(n) streams). `activeCount` is incremented, `refreshCache()` is called once at the end of the batch.
- **`BinaryIndexReader`** — `.klt` is read into a `byte[]` via `FileChannel.read`, the channel is closed immediately. On Windows, the file is no longer locked → `saveIndex`/`move` pass without `AccessDeniedException`.
- **`BinaryIndexWriter`** — atomic `move` with fallback: `ATOMIC_MOVE` + `REPLACE_EXISTING`, and on `AccessDeniedException` — `delete + move`.
- **`LazyPgnIndex`** — added `Map<Integer, LightGameEntry> lightById` for **O(1)** lookup. `addEntry`/`updateEntry` update the map and counters without O(n) streams.
- **`PgnFileBrowser` / `PgnBrowserManager`** — channel release (`releaseIndexChannel`) on browser close and before writing `.klt`. Protection against double `loadGames()` via `AtomicBoolean isLoading`.
- **`MainController`** — before `saveIndex`, releases the channel if the browser is open. After `saveIndex`, reloads the browser (`refresh(false)`).
- **Removed `-Djdk.gtk.version=2`** from `pom.xml` — the app now works correctly on pure GTK 3 + Wayland.

### Known Issues

- **macOS: Drag-and-drop** — the piece "grabs by the corner" due to a known JavaFX bug `JDK-8333919` (`dragViewOffsetX/Y` are ignored). **Workaround:** use click-to-move (click on a piece → click on a square).

## [1.6.0] - 2026-10-07

### Added

- **Save position to PGN file** — extract an interesting moment from a game (e.g., the position before a mating combination) into a separate puzzle file. Menu **File → Save Position as PGN...**, shortcut **Ctrl+Shift+E**. The position is saved with `[SetUp "1"]` and `[FEN "..."]` tags, including metadata: players, event, date, ECO and opening. If the file already exists, the position is appended, not overwriting existing content. The file is compatible with ChessBase, lichess, Scid, and any chess software

- **Report a problem (Feedback)** — built-in feedback form. Menu **Help → Report a problem...**. The user selects the issue type (Bug / Feature / Performance / UI / Documentation / Other), describes it, and clicks **"Open on GitHub"**. A new issue form opens on GitHub with a pre-filled title, body, and label. System information (Kletka version, OS, Java, engine) is added automatically — with an option to disable. No personal data is collected or transmitted. A **"Copy to clipboard"** button is also available for manual submission

- **Stockfish version in the About dialog** — now shows the installed engine version (e.g., "Stockfish 16.1"). If the engine is not installed, a message "Stockfish is not installed" is displayed

- **RPM-based Linux distributions support** — new build profile `-P linux-rpm`, creating a `.rpm` package for Fedora, RHEL, CentOS, Rocky Linux, AlmaLinux, openSUSE, Amazon Linux, and Oracle Linux. Built with `jpackage` (requires `rpm-build`)

- **Ctrl+Shift+E shortcut** — quick access to saving a position from a game

### Fixed

- **En passant capture** — now correctly recorded in notation as a capture, not as a regular pawn move

- **Display of nested variations in notation** — sub-variations (e.g., `3... Nf6 4. O-O`) no longer disappear when new branches are added at earlier moves

- **Variation tree display** — variation nesting is now correctly rendered based on the actual nesting level. Previously, sub-variations of the main line (e.g., `1... c5` under `1. e4`) were visually shown as nested inside root variations (e.g., `1. d4 ...`), creating a false sense of hierarchy

- **Unified variation addition logic** — moves made by the user and by the Stockfish engine are now added to the tree with the same code. Previously, engine moves created variations "directly", leading to lost tree links (the variation appeared in the tree but not in the notation). The variation choice dialog now appears whenever a move doesn't match existing ones

- **Unsaved changes check before opening a file** — when clicking "Open PGN", the "Save / Don't Save / Cancel" dialog appears **before** file selection, not after. Previously, the file opened first and then a dialog popped up, creating a jarring experience

- **Double save dialog** — fixed a bug where the "Save?" dialog appeared twice when opening a file. Cause — incorrect hash synchronization on "Don't Save"

- **Circle in coach tools** — now correctly reset when the coach panel is closed (previously stayed active, unlike the cross marker)

- **Coach tools on board size change** — now close automatically on zoom, eliminating marker misalignment

### Changed

- **Variation tree traversal logic split** — separate traversal methods for notation display (HTML visitor) and for PGN export. This allows independent optimization of display and correct PGN output without compromise

- **Bitcoin donation address** — updated to a non-expiring address

- **Russian UI names** — all "Kletka" occurrences replaced with "Клетка" in the Russian version (About, Donate dialogs)

- **Shortcuts list extended** — added Ctrl+Shift+E (save position to PGN)

### Known Issues

- **Fedora 41+ (Wayland): dialog focus** — in Fedora 41 and later, GNOME uses Wayland by default and has removed the X11 session. JavaFX on Wayland may not receive focus when showing modal dialogs (e.g., the variation choice dialog) due to **Focus Stealing Prevention** in GNOME.

  **Workaround:** when a dialog appears, press **Tab** — focus will move and everything will work correctly afterward.

  **Alternative:** use a Linux distribution with X11 session support (Kubuntu, Linux Mint, etc.), or an Xorg session if available.

  This is a known JavaFX bug, tracked in [JDK-8353643](https://bugs.openjdk.org/browse/JDK-8353643).

## [1.5.0] - 2026-09-23

### Added

- **Export game tree to Polyglot book** — create a personal opening repertoire from analyzed variations. Menu Books → Export to Polyglot Book.... All moves from the tree (main line + all variations) go into the book, transpositions and duplicates are automatically deduplicated. The resulting book can be loaded back into Kletka or used in Stockfish, Leela, ChessBase, Scid, Arena, and other programs

- **Copy Position (FEN + ASCII)** — copies the current position to the clipboard in a convenient format: FEN on the first line and an ASCII diagram below, wrapped in a Markdown code block. Menu Edit → Copy Position, shortcut Ctrl+Shift+P. Useful for sharing positions in chats, forums, and for analysis with AI assistants

- **Empty circle in coach tools** — a new marker type (third, alongside arrows and crosses). Useful for commenting on important squares without crossing out the piece

- **Clickable links in the About dialog** — links to the project website, GitHub repository, and GPL v3 license text open in the system browser

- **Global hotkeys for all key actions**: Ctrl+B (open PGN browser), Ctrl+R (refresh browser), Ctrl+Shift+P (copy position), Ctrl+Shift+V (import from clipboard), Ctrl+E (export game), Ctrl+H (shortcuts), Ctrl+A (engine analysis). These shortcuts previously worked only when the menu was open

- **CI/CD**: GitHub Actions workflow for building installers

  - **Windows**: Liberica JDK 17 Full + WiX Toolset, .exe installer with upgrade support

  - **Linux**: .deb build for Debian and Ubuntu via Docker with Liberica Full

  - **macOS**: .dmg build

  - **Artifacts and release publishing**

### Fixed

- **Polyglot book unloading no longer shows a false game-save dialog** — previously, unloading an already-saved book could trigger a "Save game?" dialog even when the game wasn't modified. Book unloading now works correctly and doesn't touch game logic

- **Save book before unloading** — when unloading a book with unsaved changes, a "Save / Don't Save / Cancel" dialog appears

- **Unified unsaved-changes check for books** — Ctrl+N (new game), app close, and book unload now use the same logic. User will never lose unsaved book moves by accident

- **Removed global move cache for Polyglot books** — variations are now correctly loaded from the book for positions reached via different move paths (transpositions). Previously, the second path to the same position was incorrectly considered "already loaded"

- **Coach tools on board flip and coordinates hiding** — coach tools now close before the board changes, eliminating marker misalignment

- **Tree-to-Polyglot export correctly handles forks** — fixed a bug where the main line continuation, stored in fork sub-variations, was exported twice

- **ConcurrentModificationException when opening menus** — fixed a crash caused by reusing the same SeparatorMenuItem in a context menu

### Changed

- **Menu reorganization**:

  - **File**: "Open PGN Browser" (Ctrl+B) and "Refresh Browser" (Ctrl+R) items moved out

  - **Windows**: now contains all PGN browser management items (open, refresh, clipboard status, clear clipboard, close all, list of open browsers)

- **Extended About dialog** — added clickable links to the website, GitHub, and license

- **Updated README and website to reflect the new features in 1.5**

### Removed

- **Global loadedKeys cache in BookManager** — replaced with per-node tree state check

## [1.4.0] - 2026-09-12

### Added
- **Polyglot Book Editing** – ability to add new variations directly during the game
- **Undo added move** – can undo an added move before saving the book
- **Save book button** – saving changes to the Polyglot book
- **Board flip during position setup** – added a color swap button during position setup. Now you can set up the position from White's or Black's perspective — convenient if you played as Black and remember the position better from that side
- **Book mode: analysis allowed** – engine can analyze position, but move execution is disabled
- **MMap book loading** – large and small Polyglot books load almost instantly, even on HDD

### Fixed
- **Navigation panel buttons in book mode** – fixed navigation buttons behavior
- **Polyglot book loading** – fixed bug where not all moves were loaded (negative number during filtering)
- **GitHub page opening on Linux (Debian)** – fixed link opening issue
- **Move display when dragging a piece** – fixed when creating a new variation
- **Indexing on save** – fixed indexing when saving a position to a non-indexed PGN file
- **Context menu in book mode** – redesigned for correct deletion of variations, moves and tree rebuilding
- **Coach tools: markers when coordinates are hidden** – fixed misalignment of drawn arrows and crosses with board squares after hiding coordinates and when flipping the board
- **Variation selection at a main line fork** – fixed bug where selecting a variation right after creating it always picked the main line instead of the chosen variation

### Changed
- **Book performance** – due to MappedByteBuffer, book loading and operation accelerated significantly
- **Reduced logging** – optimized log output

### Removed
- Extra debug messages

---

## [1.3.0] - 2026-09-07

### Added
- **Binary PGN Index** – complete replacement of JSON index with binary format
- **Lazy loading** of games via `LazyPgnIndex` for better performance
- **Mouse click navigation** in Polyglot opening books (not just keyboard)
- Full cross-platform support for Windows, Linux and macOS

### Fixed
- **Dialog closing** on macOS – fixed variant selection dialog not closing properly
- **Dialog closing** on Linux (Debian) – fixed variant selection dialog issues
- Removed unnecessary `libjpeg-turbo` dependency for Debian Linux

### Changed
- **Complete migration** from JSON index to binary index
- **Performance improved** – binary index is 5-10x faster
- **Memory usage reduced** – binary index consumes significantly less RAM
- PGN file indexing is now fully binary-based

### Removed
- JSON index format (no longer used)
- `.idx` files from previous versions can be safely deleted
- Unnecessary `libjpeg-turbo` dependency for Debian Linux

### Migration Guide
If you are upgrading from version 1.2.x:
1. Install the new version
2. Old `.idx` index files can be safely deleted – they are no longer used
3. The index will be rebuilt automatically

---

## [1.2.x] - Previous versions

### Features
- PGN file browser
- Chess board with analysis
- Polyglot opening books support
- Multi-language support (English, Russian, Chinese)

[1.2.x]: https://github.com/AndreyKhrypach/Kletka/releases