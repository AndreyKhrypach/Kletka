# ♟️ Kletka — Cross-Platform Chess Analyzer

[![Latest Release](https://img.shields.io/github/v/release/AndreyKhrypach/Kletka?label=Latest%20Release&color=success&style=flat-square)](https://github.com/AndreyKhrypach/Kletka/releases/latest)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg?style=flat-square)](https://www.gnu.org/licenses/gpl-3.0)
[![Platform](https://img.shields.io/badge/Platform-Windows%20%7C%20Linux%20%7C%20macOS-lightgrey?style=flat-square)]()

## 🌐 **Website:** [https://andreykhrypach.github.io/Kletka/](https://andreykhrypach.github.io/Kletka/)

**Read this in:**
[🇬🇧 English](README.md) |
[🇷🇺 Русский](README.ru.md) |
[🇨🇳 中文](README.zh.md)

---

**Kletka** is a cross-platform chess analysis tool that supports PGN files, variations, annotations, and the Stockfish engine. It features a modern, customizable interface and is available for Windows, Linux, and macOS.

## 📝 Changelog

See [CHANGELOG.md](CHANGELOG.md) for a detailed history of changes.

---

## 🚀 Features

- 📁 Open, edit, and save PGN files
- 🧩 Full support for variations and annotations
- 📚 **Polyglot opening books** — load, browse, and **edit** opening variations
- 📤 **Export game tree to Polyglot book** — save your personal repertoire
- 🏗️ **Create Polyglot book from PGN file** — build a statistical book from thousands of games
- 🚀 **Multi-game loading into a Polyglot book** — select games in the PGN browser, press Enter — the book is created and loaded instantly (up to 10,000 games)
- 🧹 **Mass comment removal in PGN** — streaming processing of large files (~1 GB in ~2.5 minutes) without loading into memory
- ⚙️ **Dynamic JVM memory allocation** — the app automatically adapts to available RAM (4/8/16/32 GB)
- 🌳 **Export Polyglot book to variation tree** — convert a `.bin` book into a fully navigable PGN tree (tested on 220,000+ nodes)
- 📊 **Moves column in the PGN browser** — the table now shows `ECO` then `Moves` instead of the opening-name column
- 🔎 **Filter games by move count** — new `Moves` field in the game filter
- 🗂️ **Separate folders for positions and games** — configurable in Settings; save dialogs open in the right folder
- 🏷️ **Position export keeps metadata** — players, event, date and result headers are written into the extracted PGN (Ctrl+Shift+E)
- 🧭 **Rebuild variation tree** — right-click context menu on the notation
- ♟️ **Pawn promotion shown by the engine** during analysis
- 🈶 **CJK fonts note** — Chinese UI needs Noto CJK (see *File Encodings & Fonts*)
- 🔍 Position analysis with **Stockfish** (UCI engine)
- 🎨 Customizable board themes
- 📋 **Copy position** as FEN + ASCII diagram (Ctrl+Shift+P)
- 💾 **Save position to PGN** — extract a position from a game into a puzzle file (Ctrl+Shift+E)
- 🐛 **Report a problem** — built-in feedback form via GitHub (Help menu)
- 📦 **Packages for Debian, Ubuntu, Fedora, RHEL, openSUSE** — one-click install
- 🌍 Multilingual: English, Russian, Chinese
- 🖥️ Cross-platform: Windows, Linux, macOS

---

## 📺 Video Tutorials

Step-by-step guides on our YouTube channel:

**Windows:**
- [Kletka tutorial: Windows installation](https://www.youtube.com/watch?v=OSaSA-Qm0GY)
- [Kletka tutorial: Windows — setting up Stockfish](https://www.youtube.com/watch?v=TWhIM4zsmIY)
- [Kletka tutorial: How to use Polyglot opening books](https://www.youtube.com/watch?v=QAz95CSiDy0)

**Linux:**
- [Kletka tutorial: Linux — installation](https://www.youtube.com/watch?v=NXeR6J0_rXA)
- [Kletka tutorial: Linux — setting up Stockfish](https://www.youtube.com/watch?v=m-qWoTGNIXg)

**macOS:**
- [Kletka tutorial: macOS installation](https://www.youtube.com/watch?v=JBtitIr7mF8)
- [Kletka tutorial: macOS — setting up Stockfish](https://www.youtube.com/watch?v=v29AsFNnBEc)

---

## 💬 Community

- 🇷🇺 [Представляю Клетка — шахматный анализатор (Lichess blog)](https://lichess.org/@/KhrypachAndrey/blog/-/Qz4tM8oE)
- 🇬🇧 [Introducing Kletka — chess analyzer (Lichess blog)](https://lichess.org/@/KhrypachAndrey/blog/introduce-kletka-chess-analyzer/p73trA8b)

---

## 📚 Opening Books (Polyglot)

Kletka supports **Polyglot opening books** (`.bin` files), allowing you to explore and study chess openings interactively — and to build your own repertoire.

### How to use opening books:

1. Go to **Books → Load Book**
2. Select a Polyglot book file (`.bin`)
3. Navigate through variations using the keyboard:
   - **↑ / ↓** — move between variations
   - **→ / Enter** — select a variation
   - **←** — go back to the previous position

### How to edit a book:

Kletka allows you to add moves directly to the loaded book:

- Play a move on the board — it's automatically added to the book
- Press **Alt+Z** — undo the last added move
- Use **Books → Save Book** (Ctrl+Shift+S) — apply changes to the `.bin` file
- Use **Books → Clear Book** (Ctrl+Shift+C) — unload the book
- In **BOOK** mode a Black move is rendered with an ellipsis: `1… e5`, not `1. e5`.

### Export game tree to Polyglot book:

You can export your current analysis tree as a Polyglot book:

1. Analyse or set up a position with variations
2. Go to **Books → Export to Polyglot Book...**
3. Choose a folder and filename — the book is created in `.bin` format

All moves from the tree (main line + all variations) go into the book. Transpositions and duplicates are automatically deduplicated.

The resulting book can be loaded back into Kletka or used with Stockfish, Leela, ChessBase, Scid, Arena, and other compatible software.

### Create Polyglot book from PGN file:

Build a **statistical opening book** from a large PGN database (e.g., 900,000 games):

1. Go to **Books → Create Book from PGN...**
2. Select the source `.pgn` file and the target `.bin` file
3. The app parses every game (main line only), accumulates win/draw/loss statistics for each move, and writes a Polyglot book.

This is different from **Export game tree to Polyglot book** (which creates a personal repertoire from one analysed game). The PGN-to-book function builds a **statistical book** from thousands of real games. The resulting book is compatible with Stockfish, Leela, ChessBase, Scid, and Arena.

### Multi-game loading into a Polyglot book:

A quick way to build a book from selected games without intermediate dialogs:

1. Open the PGN browser (Ctrl+B)
2. Select the games you need (up to 10,000) — with Shift/Ctrl or Ctrl+A for all
3. Press **Enter**

Under the hood, a Polyglot book is instantly created in a temporary folder and immediately loaded into **BOOK** mode. You instantly see all moves and opening variations — no "Save As" dialogs, no extra clicks.

When the book is created, **threefold repetition** is checked: the game is truncated at the draw point, and moves after it are not included.

If a book was already loaded and has unsaved changes, a **Save / Don't Save / Cancel** dialog will appear (for a temporary book the prompt is always shown).

### Export Polyglot book to variation tree:

A **Polyglot book must already be loaded** in the app. Kletka does not ask for a `.bin` file in this dialog — it converts the book that is currently open.

1. Load a book: **Books → Load Book** and select a `.bin` file
2. Go to **Books → Save book as PGN…**
3. Choose the target folder and file name

The conversion runs in a background thread and shows a progress indicator. When it finishes, Kletka only reports that the file has been saved — that's it. **The PGN file is not opened automatically:** the app stays in BOOK mode with the same book loaded until you open the saved file yourself (**File → Open**). The resulting `.pgn` opens as a regular variation tree in notation mode.

Conversion details: branching width 10, cap 60 plies per line, node budget 200,000 per root variation, transposition detection. A 220,000-node book is converted into a normal tree, and a `bin → pgn → bin` round-trip keeps all data.

### Copy PGN buttons:

Under the notation there are two buttons that copy the whole variation tree as PGN text, so it can be quickly forwarded, sent to someone, or pasted into a document:

- **Copy PGN** — plain-text PGN (pieces as letters: `Nf3`, `Qxd5`)
- **Copy PGN (Unicode)** — the same PGN with Unicode chess symbols instead of letters (`♘f3`, `♕xd5`), for cases where figurine notation looks better in the destination text

Both buttons work with any opened tree — an analysed game as well as a tree you just saved from a Polyglot book.

#### Notation for large trees

- Above **5,000 nodes** the notation switches to a lazy (“windowed”) mode: the path from the root to the current move is printed, plus a preview of the alternatives at every node of that path.
- **▼ more 20** extends the window forward; games up to 5,000 nodes are rendered entirely as before.
- Variation list with tree indents (`├─` / `└─`) and a vertical guide line to the parent move; `▸` expands the tail of a variation (up to 8 moves), a click on a move navigates, `(+N)` opens a variation picker.
- The main line stays bold even when an alternative root branch is selected.
- The notation auto-scrolls to the active move with a 20% viewport margin.
- **Right-click the notation → Rebuild variation tree** to regenerate the tree from the current PGN.
- Deep nesting: the variation window shows one level at a time — deeper branches are reached by navigation.

**Limitation:** for trees above 5,000 nodes the PGN is not rebuilt from the tree on every change. Annotations made in such a tree are written out only on an explicit **Save**. In BOOK mode annotations are disabled.

### System Requirements for Books

For opening book functionality, Kletka requires:

- **Java 17 LTS** (Liberica Full JDK recommended)
- JVM arguments (automatically applied when running from the launcher):


```
--add-opens java.base/sun.nio.ch=ALL-UNNAMED
--add-opens java.base/sun.misc=ALL-UNNAMED
```

**Note:** If you're running Kletka from the command line, use:
```bash
java --add-opens java.base/sun.nio.ch=ALL-UNNAMED --add-opens java.base/sun.misc=ALL-UNNAMED -jar Kletka-1.9.0.jar
```

These arguments are required for fast Polyglot book operations using memory-mapped files.

**Memory:** Kletka uses dynamic JVM memory allocation — `-XX:MaxRAMPercentage=70.0` and `-XX:InitialRAMPercentage=20.0` instead of a fixed `-Xmx`. The app adapts to the available RAM automatically, nothing needs to be tuned. When creating a Polyglot book from large PGN files, a low-memory warning may appear — estimated from the number of games in the file.

**Requirements:** for databases above 500,000 games we recommend **≥ 8 GB RAM**.

**Tested configuration (1.9.0):** 16 GB RAM on Windows and Debian Linux. On machines with less memory the app still uses dynamic heap sizing (`MaxRAMPercentage=70`), but such configurations were not part of the release testing matrix — with large PGN files you may see low-memory warnings or slower performance.

### Technical details: Memory-Mapped Files

Kletka uses **memory-mapped files** (`MappedByteBuffer`) for lightning-fast Polyglot book operations, even on an HDD.

**Important:** a mapped byte buffer is **not released** by the JVM garbage collector while a reference to it exists. So that you can **delete, move, or replace** a book file while Kletka is running, the app explicitly calls:

```
sun.misc.Unsafe.invokeCleaner(mappedByteBuffer);
```

This immediately releases the OS-level file lock.

What this means for you:

✅ You can safely delete and move a .bin file after unloading the book
✅ You can replace the book file with a new one
✅ No "file is used by another process" errors on Windows

### Linux: Wayland Focus Fix

On Debian Trixie / Ubuntu 24.04+ / Fedora 41+ with Wayland, dialogs may not receive focus (keyboard works, mouse doesn't). This is a known JavaFX 17 bug, tracked in JDK-8353643.

We fixed it in Kletka:

    Replaced ListView with VBox + Button (ListView virtualization conflicts with Wayland).

    Used Modality.NONE + setMouseTransparent(true) on the scene root to bypass GNOME's Focus Stealing Prevention.

    Removed the -Djdk.gtk.version=2 dependency (pure GTK 3 + Wayland is now supported).

Result: Dialogs now work on Wayland exactly like on Windows/macOS — no Tab workaround needed.

This is a known JavaFX + Wayland bug tracked in [JDK-8353643](https://bugs.openjdk.org/browse/JDK-8353643).

---

### Recommended books:

For best results, we recommend using the **`uho-pohl.bin`** opening book, which contains extensive high-quality opening variations.

### Where to get Polyglot books:

You can download free opening books from the official Polyglot books repository:
🔗 **[Polyglot Books Repository](https://github.com/ChrisWhittington/polyglot-books)**

Other popular sources:
- [UHO-Pohl openings](https://www.chessdb.com/) — high-quality opening database
- [ChessTempo's Polyglot books](https://www.chesstempo.com/)
- Create your own using the Polyglot format

---

## ⚡ Performance

- **PGN indexing** — 900,000 games in ~50 seconds (21× speedup).
- **Batch processing** — deleting/inserting 100,000 games is noticeably faster (2×).
- **Loading complex games** — the variation naming algorithm is 5–6× faster.
- **Mass comment removal** — streaming processing of a ~1 GB PGN (900,000 games) in ~2.5 minutes without loading into memory.
- **Dynamic JVM memory** — `-XX:MaxRAMPercentage=70.0` instead of a fixed `-Xmx4g`: the app adapts to available RAM (4/8/16/32 GB).

---

## 🔄 Automatic Update Check

On launch, Kletka makes one HTTPS request to the GitHub API to check for a new version. If an update is available, a 🔄 icon appears in the top menu. Clicking it opens the releases page.

- Anonymous: only the User-Agent (Kletka-UpdateChecker) and IP address are sent (as with any HTTPS request).

- No personal data is collected.

- You can also check manually: Help → Check for updates.

---

## 📋 Copy Position (FEN + ASCII)

You can copy the current position to the clipboard in a convenient format — **FEN** plus an **ASCII diagram**:

- Menu: **Edit → Copy Position**
- Shortcut: **Ctrl+Shift+P**

This is useful for:

- Sharing positions in chats, forums, or issue trackers
- Analyzing positions with AI assistants
- Documenting positions in text files

The output includes the FEN on the first line and an ASCII diagram below it, wrapped in a Markdown code block for easy pasting.

---

## 🐛 Known Issues on macOS

### Drag-and-drop: piece is grabbed by the corner

**Symptoms:**
- A piece is visually grabbed by the corner instead of the center.
- To make a move, you need to drag the mouse to the corner of the target square.
- After dropping, the cursor may disappear until the mouse enters the menu area.

**Cause:**
Known JavaFX bug **JDK-8333919** — `dragViewOffsetX/Y` are ignored on macOS.

**Fix:**
Fixed in **JavaFX 23** (requires **JDK 21+**).
Kletka currently uses **Java 17** + **JavaFX 17**.

**Workaround:**
- Use **click-to-move** (click on a piece → click on a square) instead of drag-and-drop.
- Or wait for Kletka to migrate to **JDK 25** + **JavaFX 25** (planned in future releases).

**Status:**
Will be fixed when we migrate to JDK 25 + JavaFX 25 (planned in future releases).

---

## 🖥️ Screenshots

### Quick Preview

<table>
  <tr>
    <td><img src="screenshots/en/Main_en.png" width="400" alt="Main interface"></td>
    <td><img src="screenshots/en/Browser_en.png" width="400" alt="PGN browser"></td>
  </tr>
  <tr>
    <td><em>Main interface</em></td>
    <td><em>PGN browser</em></td>
  </tr>
  <tr>
    <td><img src="screenshots/en/book_open_en.png" width="400" alt="Open Polyglot Book"></td>
    <td><img src="screenshots/en/book_loaded_en.png" width="400" alt="Polyglot Book Loaded"></td>
  </tr>
  <tr>
    <td><em>Open Polyglot Book</em></td>
    <td><em>Polyglot Book Loaded</em></td>
  </tr>
</table>

---

## 🖥️ Full Size

<img src="screenshots/en/Main_en.png" alt="Main interface">

<img src="screenshots/en/Browser_en.png" alt="PGN browser">

<img src="screenshots/en/book_open_en.png" alt="Open Polyglot Book">

<img src="screenshots/en/book_loaded_en.png" alt="Polyglot Book Loaded">

---

## ⚙️ Settings & Configuration File Locations

### Folders for positions and games

**Settings** contains two separate target folders:

- **Positions folder** — the default folder for *Save position to PGN* (Ctrl+Shift+E)
- **Games folder** — the default folder for saving and exporting games

Save dialogs open in the folder matching the content type, so positions and games no longer mix in the same directory.

### Config file location

| OS | Path | Case |
|---|---|---|
| Windows | `%APPDATA%\Kletka\config.properties` | `Kletka` |
| Linux | `~/.config/kletka/config.properties` | `kletka`, lowercase |
| macOS | `~/Library/Application Support/Kletka/config.properties` | `Kletka` |

On Linux the directory is created with a lowercase letter — this matches the code and is intentional (renaming it would make existing users lose their settings).

### Language switching

The UI language is applied **after an application restart**. Runtime (dynamic) language switching was removed intentionally; changing the language in Settings then relaunching Kletka is the supported flow.

### Opening detection

The opening (ECO) is **not** detected for a loaded position or a manually set-up position: there is no start-position check, so arbitrary positions are never labelled with an opening name.

## 🔤 File Encodings & Fonts

### PGN encoding

- PGN files are read as **UTF-8**.
- For files produced by ChessBase (Windows-1251) there is **automatic encoding detection**, fixed in **1.8.1**.
- Symptom of a problem: `???` or mojibake instead of Cyrillic text. If it still happens — please attach a small fragment of the file and state your OS in the bug report.

### CJK fonts

The Chinese UI requires CJK fonts. On Debian/Ubuntu without them you will see “boxes” instead of glyphs:

```bash
sudo apt install fonts-dejavu-core fonts-noto-cjk
```
### Locale
On Linux make sure the locale is UTF-8 (LANG=ru_RU.UTF-8, en_US.UTF-8 or zh_CN.UTF-8). A non-UTF-8 locale may break text rendering.

## 📦 Installation

### Windows
Download `Kletka.exe` from the [Releases](https://github.com/AndreyKhrypach/Kletka/releases) page and run the installer.

### macOS
Download `Kletka.dmg` from the [Releases](https://github.com/AndreyKhrypach/Kletka/releases)  page, open it, and drag `Kletka.app` to the `Applications` folder.

- **Apple Silicon (M1/M2/M3... MacBook Air/Pro):** `Kletka-1.9.0-air.dmg`
- **Intel (x86_64):** `Kletka-1.9.0-intel.dmg`

⚠️ Important for macOS: Before installing a new version, delete the old "Kletka" from Applications. Due to how macOS handles app bundles, installing over an existing copy may cause issues with settings or file associations.

**Unsigned application / “Kletka is damaged or can’t be opened”:** the build is not notarized, so macOS blocks it on first launch. Allow it once in **System Settings → Privacy & Security → Open Anyway**, or remove the quarantine flag manually:

```bash
xattr -d com.apple.quarantine /Applications/Kletka.app
```

### Linux (Debian/Ubuntu)
Download `kletka.deb` from the [Releases](https://github.com/AndreyKhrypach/Kletka/releases)  page

```bash
sudo dpkg -i kletka*.deb
```

### Linux (Fedora / RHEL / Rocky / Alma / openSUSE)
Download `kletka.rpm` from the [Releases](https://github.com/AndreyKhrypach/Kletka/releases)  page

```bash
sudo dnf install kletka*.rpm
```

## 🛠️ Building from Source

### Prerequisites
- **Java 17 (Liberica Full JDK recommended)** — download from [BellSoft](https://bell-sw.com/pages/downloads/#/java-17-lts)
- **Maven** — install via `brew install maven` (macOS) or `sudo apt install maven` (Linux)

### Important JVM Arguments for Development
When running from your IDE, add these VM options:

```
--add-opens java.base/sun.nio.ch=ALL-UNNAMED
--add-opens java.base/sun.misc=ALL-UNNAMED
```

This ensures full Polyglot book support during development.

```bash
git clone https://github.com/AndreyKhrypach/Kletka.git
cd Kletka
mvn clean package
```

Platform-specific builds:

```bash
# Windows
mvn clean package -P windows

# Linux (Ubuntu)
mvn clean package -P linux-debian

# Linux (Ubuntu)
mvn clean package -P linux-ubuntu

# Linux (Fedora / RHEL / openSUSE)
mvn clean package -P linux-rpm

# macOS
mvn clean package -P mac
```

Note for RPM builds: rpm-build must be installed on the build machine:

```bash
sudo dnf install rpm-build
```

---

## 🧠 Setting up Stockfish

Kletka uses the Stockfish UCI engine for analysis. You need to install it separately:

### Windows

1. Download Stockfish from the official website: https://stockfishchess.org/download/
2. Extract the archive
3. In Kletka, go to **Engine → Configure Engine** and select the `stockfish.exe` file

### Linux (Debian/Ubuntu)

```bash
sudo apt install stockfish
```

Then in Kletka, go to **Engine → Configure Engine** and select the `stockfish` binary.

### Linux (Fedora / RHEL)

```bash
sudo dnf install stockfish
```

Then in Kletka, go to Engine → Configure Engine and select the stockfish binary.

### macOS

```bash
brew install stockfish
```

Then in Kletka, go to **Engine → Configure Engine** and select the `stockfish` binary.

---

## 🧑‍💻 For Developers

- **`BookToPgnConverter`** — streaming Polyglot→PGN converter: width 10, cap 60 plies, node budget 200,000 per root variation, transposition detection. `bin → pgn → bin` round-trip is lossless.
- **`LongLongMap`** — compact open-addressing hash table `long → long`, replaces `HashMap<Long, Long>` in hot paths.
- **Code cleanup:** 140 compiler warnings → 7 (the remaining ones are intentional); unused language keys removed.
- **Language switching** is applied on restart — dynamic switching was removed deliberately.
- **Settings stubs for SQLite** are marked as groundwork for 2.0.
- **Notation pipeline:** `PgnFileBrowser.loadGame` / `editSelectedGame` no longer call `PgnParser.parse()` (headers are read by a line scan); the tree is built once in `parseToGameTree`. `plyCount` comes from the `[PlyCount]` header, falling back to the main-line length. `nodeUuid` is generated by an `AtomicLong` counter (16 hex chars) instead of `UUID.randomUUID()`. `MoveParser` uses manual SAN parsing (no `Pattern.compile` / `replaceAll` per move) and avoids eager `board.getFen()` in `log.trace` arguments. `HashUtils` runs on the parsing thread; diagnostic timings moved to `debug`.

## 📄 License

This project is licensed under the GNU General Public License v3.0.
See the [LICENSE](https://github.com/AndreyKhrypach/Kletka/blob/master/LICENSE) file for details.

---

## 👨‍💻 Author

Andrey Khrypach

---

## ⭐ Support

If you like this project, please ⭐ it on GitHub!