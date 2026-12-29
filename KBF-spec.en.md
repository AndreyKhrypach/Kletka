# KBF — Kletka Base Format (version 1.1.1)

**Language:** [Русский](KBF-spec.md) · English · [中文](KBF-spec.zh.md)

`.kbf` is a Kletka database file: an ordinary **SQLite 3** database with normalised PGN headers,
the game body in a structural code (`moves_blob` + `notes_blob`) and a hook for positional indexes.
Related container: `.kba` (Kletka Base Archive) — the same `.kbf` compressed with zstd.

## 1. Identification

The `KBF1` magic is **not** written at the start of the file (bytes 0..15 must be
`SQLite format 3\0`). The database is identified by three markers:

| Marker | Value |
|---|---|
| `PRAGMA application_id` | `0x4B424631` (ASCII `KBF1`) |
| `PRAGMA user_version` | `1` — **schema** version |
| Table `kbf_meta` | keys `created`, `kletka_version`, `format_version`, … |

**Schema version and format version are different things.**

| | Value | Where |
|---|---|---|
| Schema version | `1` | `PRAGMA user_version` |
| Format version | `"1.0"` / `"1.1"` / `"1.1.1"` | `kbf_meta.format_version` (string) |

Format `1.0`: game body in `Games.moves_text` (TEXT).
Format `1.1`: game body in `Games.moves_blob` + `Games.notes_blob` (BLOB, §4).
Format `1.1.1`: same as 1.1 plus partial sort indexes (§3).

Format versions are compared segment by segment, left to right, missing segments count as
zero: `1.1.1 < 1.2 < 2.0`, `1.2 == 1.2.0`. A file with a newer `format_version` than
supported must be rejected ("database created by a newer Kletka version"). The schema version
is bumped only when tables/columns change; the index set is derived and is not part of it.

A reader must verify `application_id` and refuse files with another value.
If `user_version` is newer than supported, report "database created by a newer Kletka version".
The reader must distinguish 1.0 and 1.1 by `PRAGMA table_info(Games)`:
column `moves_text` present → 1.0, `moves_blob` present → 1.1.

## 2. `kbf_meta`

Key-value table (`key TEXT PRIMARY KEY, value TEXT`), `WITHOUT ROWID`.

| Key | Meaning |
|---|---|
| `created` | creation timestamp, ISO-8601 UTC (`2026-01-02T03:04:05Z`) |
| `kletka_version` | Kletka version that created the file (`2.0.0`) |
| `name`, `author`, `description` | optional database metadata |
| `format_version` | KBF format version: `"1.0"`, `"1.1"` or `"1.1.1"` |
| `zobrist_version` | `position_hash` function version (`1`) — 2.1.0 hook |
| `pawn_hash_version` | `pawn_hash` function version (`1`) — 2.1.0 hook |
| `games_total` | total game counter (including deleted) |
| `games_active` | active game counter (`deleted = 0`) |

`games_total` / `games_active` are cached so that a 13.5M-game base opens in 0.1–0.3 s.
If the keys are absent (older file), the reader recomputes them from the covering index
`idx_games_active(deleted, id)` and writes them back. The counters must be updated on
soft delete and on append.

## 3. Schema (user_version = 1)

### Dictionaries

```sql
CREATE TABLE Players  (id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE COLLATE NOCASE);
CREATE TABLE Events   (id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE);
CREATE TABLE Sites    (id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE);
CREATE TABLE Openings (id INTEGER PRIMARY KEY,
                       eco TEXT NOT NULL DEFAULT '', opening TEXT NOT NULL DEFAULT '',
                       variation TEXT NOT NULL DEFAULT '', UNIQUE(eco, opening, variation));
```

`Players.name` is case-insensitive only for ASCII (`COLLATE NOCASE`); for Cyrillic and other
alphabets the reader registers the SQL function `kcontains(haystack, needle)` (case-insensitive
substring search) and uses it in dictionary subqueries.
`Openings` — one row per (ECO, Opening, Variation) triple, empty values stored as `''`.

### Games — one row = one game

| Column | Type | Meaning |
|---|---|---|
| `id` | INTEGER PK AUTOINCREMENT | stable id, never reused |
| `white_id`, `black_id` | INTEGER NOT NULL → Players | |
| `event_id`, `site_id`, `opening_id` | INTEGER → dictionaries | NULL = not set |
| `result` | INTEGER NOT NULL | `0=*`, `1=1-0`, `2=0-1`, `3=1/2-1/2` |
| `white_elo`, `black_elo` | INTEGER | NULL = "?" / absent |
| `year`, `month`, `day` | INTEGER | partial dates: `1840.??.??` → `year=1840, month=NULL, day=NULL` |
| `round`, `subround`, `annotator`, `time_control`, `source`, `white_team`, `black_team`, `white_fide_id`, `black_fide_id` | TEXT | NULL = tag absent; `''` = tag present but empty |
| `ply_count` | INTEGER NOT NULL DEFAULT 0 | from `[PlyCount]` or counted from the body |
| `moves_count` | INTEGER NOT NULL DEFAULT 0 | `(ply_count + 1) / 2` |
| `setup` | INTEGER NOT NULL DEFAULT 0 | `[SetUp "1"]` |
| `fen` | TEXT | `[FEN]`, NULL if absent |
| `position_type` | TEXT | `[PositionType]`, NULL if absent |
| `deleted` | INTEGER NOT NULL DEFAULT 0 | soft delete |
| `moves_blob` | BLOB NOT NULL | **format 1.1:** move codec (§4) |
| `notes_blob` | BLOB | **format 1.1:** comments/NAG/variations; NULL if none |
| `moves_text` | TEXT NOT NULL | **format 1.0 only:** game body as text (legacy) |
| `content_hash` | INTEGER | hash of the original game text (not an identity) |

Format 1.1 has no `moves_text` column; format 1.0 has no `moves_blob` / `notes_blob`.

Indexes:

```
idx_games_active(deleted, id), idx_games_white(white_id, deleted),
idx_games_black(black_id, deleted), idx_games_event(event_id),
idx_games_opening(opening_id), idx_games_year(year), idx_games_result(result),
idx_games_welo(white_elo, id) WHERE deleted = 0,
idx_games_belo(black_elo, id) WHERE deleted = 0,
idx_games_moves(moves_count, id) WHERE deleted = 0
```

The sort indexes (`idx_games_welo`, `idx_games_belo`, `idx_games_moves`) are partial
(`WHERE deleted = 0`) with a trailing `id`: `ORDER BY white_elo DESC, id DESC` is served
by the index with no sorting (milliseconds instead of minutes on 13.5M games). In `DESC`
`NULL` (unknown Elo) comes last, in `ASC` first. On open the reader compares the indexes
with the reference list and recreates any that differ (`KbfSchema.ensureIndexes`) — a one-off
operation on a large database.

### GameHeaders — "other" PGN tags

```sql
CREATE TABLE GameHeaders (
    game_id INTEGER NOT NULL REFERENCES Games(id) ON DELETE CASCADE,
    ord     INTEGER NOT NULL,
    key     TEXT NOT NULL,
    value   TEXT,
    PRIMARY KEY (game_id, ord)
) WITHOUT ROWID;
```

Tags without a dedicated column live here (Variant, Termination, WhiteTitle, UTCDate,
EventDate, SourceDate, …). `ord` preserves the relative order.
The Kletka service tag `[Deleted]` is not stored (the `deleted` column is used).

### PositionHashes — 2.1.0 hook (always empty in 2.0.0)

```sql
CREATE TABLE PositionHashes (
    game_id       INTEGER NOT NULL,
    ply           INTEGER NOT NULL,
    position_hash INTEGER NOT NULL,   -- Polyglot key (Zobrist), 64-bit
    pawn_hash     INTEGER,            -- pawn-only Zobrist
    material_sig  INTEGER,            -- optional
    PRIMARY KEY (game_id, ply)
) WITHOUT ROWID;
CREATE INDEX idx_pos_hash  ON PositionHashes(position_hash, game_id);
CREATE INDEX idx_pawn_hash ON PositionHashes(pawn_hash, game_id);
```

`position_hash` equals the Polyglot key (the same as Kletka's Polyglot book keys);
`pawn_hash` is the XOR of pawn piece-square keys only. If `zobrist_version` /
`pawn_hash_version` in `kbf_meta` do not match, the reader must tell the user
"rebuild the positional index" and must not use the table.

## 4. Game body codec (format 1.1)

The body is split into **moves** (`moves_blob`) and **notes** (`notes_blob`).
Move numbers and the final result are not stored — they are regenerated on read
(the result comes from `Games.result`). Normalisation on write: `0-0` → `O-O`,
`e8Q` → `e8=Q`, `1.e4` → `1. e4`, `;…` comment kept verbatim, `!?` suffixes go to notes.

### `moves_blob`

```
[u8 version = 1]
then 2 bytes (little-endian) per half-move; 3 bytes when disambiguation is needed.
```

| Bit | Field | Meaning |
|---|---|---|
| 15..13 | piece | 0=P, 1=N, 2=B, 3=R, 4=Q, 5=K, 6=O-O, 7=O-O-O |
| 12..10 | promotion | 0=none, 1=N, 2=B, 3=R, 4=Q |
| 9 | capture | `x` |
| 8 | check | `+` |
| 7 | mate | `#` |
| 6..4 | to-file | 0..7 (`a`..`h`) |
| 3..1 | to-rank | 0..7 (`1`..`8`) |
| 0 | has-extra | 1 disambiguation byte follows |

Disambiguation byte: bit 7 = `hasFile`, bit 6 = `hasRank`, bits 5..3 = file, bits 2..0 = rank
(`Nbd2` → file `b`; `R1e2` → rank `1`; `exd5` → file `e`).

Average size — 2 bytes per half-move (≈4–6 bytes of SAN text plus a space in 1.0).

### `notes_blob`

```
[u8 version = 1]
records: varint ply (LEB128), u8 kind, varint len, len bytes UTF-8
```

| kind | Meaning |
|---|---|
| 1 | comment `{…}` or `;…` (verbatim, braces included) |
| 2 | NAG `$12` |
| 3 | variation `( … )` as a whole (verbatim, nested parentheses included) |
| 4 | evaluation suffix `!`, `?`, `!!`, `!?` — printed **with no space** after the previous token |
| 5 | unrecognised token (verbatim) — guarantees nothing is lost |

`ply` — the number of half-moves already emitted when the note appears: a note with `ply = k`
is printed before move `k+1`. Notes are stored in non-decreasing `ply` order.

Text reconstruction: `1. e4 {c} e5!? 2. Nf3 1-0` — tokens are separated by a single space,
`kind = 4` is glued to the previous token; the result is appended from `Games.result`.
For FEN positions where Black moves first, numbering starts with `1...`.

## 5. PGN ↔ KBF conversion rules

### Import (PGN → KBF)

- Tags are read in any order (order is not semantic in PGN); for duplicate tags the last wins.
- Tag values are stored as is (no escaping); on export `"` is replaced by `'`,
  `\r`/`\n` by a space.
- The body is everything after the header block; only line endings (`\r\n` → `\n`)
  and trailing whitespace are normalised.
- `[Date]` is split into `YYYY.MM.DD`; `??` and invalid parts → NULL.
- `WhiteElo`/`BlackElo`: `?`, empty, non-numeric → NULL.
- Source encoding is UTF-8 (after charset conversion).
- Games without moves (empty body) are skipped on import.

### Export (KBF → PGN)

Tags are printed in canonical order:

```
Event, Site, Date, Round, White, Black, Result        ← Seven Tag Roster (must come first)
Subround, WhiteElo, BlackElo, ECO, Opening, Variation, Annotator, TimeControl,
Source, WhiteTeam, BlackTeam, WhiteFideId, BlackFideId, PlyCount, SetUp, FEN, PositionType
GameHeaders (by ord)
```

Rules:

- missing required tags are printed as placeholders: Event/Site/Round/White/Black → `?`,
  Date → `????.??.??` (or `1840.??.??` for a partial date), Result → `*`;
- NULL optional tag → tag is not printed; `''` → printed as `""`;
- empty ECO/Opening/Variation are not printed; WhiteElo/BlackElo only if not NULL;
- PlyCount is printed when `ply_count > 0`;
- `SetUp "1"` + FEN when `setup = 1`; PositionType when non-empty;
- then a blank line and the game body.

The round-trip is semantically equivalent to the original PGN (same tags/values and body);
tag order becomes canonical and `[Deleted]` is not restored.

## 6. `.kba` — Kletka Base Archive

Container: a 64-byte header (little-endian) + a zstd stream over `.kbf`.
One archive = one or more **parts** (multipart).

| Offset | Size | Field |
|---|---|---|
| 0 | 4 | magic `KBA1` |
| 4 | 4 | `format_version` (int) = 1 |
| 8 | 1 | `transform`: `0 = none` (hook: `1 = moves-v1`) |
| 9 | 1 | `flags`: bit 0 = multipart (more than one part) |
| 10 | 2 | reserved (0) |
| 12 | 8 | `uncompressed_size` — uncompressed size of **this part** |
| 20 | 32 | `sha256` of **this part** uncompressed data |
| 52 | 4 | `part_index` (0 = `base.kba`) |
| 56 | 4 | `part_count` (≥ 1) |
| 60 | 4 | reserved (0) |

### Packing

1. `VACUUM INTO` — a compact copy of the database (no free pages). **Indexes are kept.**
2. Each part is compressed independently: zstd, single thread (deterministic);
   Long Distance Matching (`long = 27`, 128 MB window) is enabled from level 20 up.
3. A part is closed as soon as the **compressed** file approaches the 2 GiB − 32 MiB limit.
   If the whole archive fits, it consists of a single part (`part_count = 1`, `flags = 0`);
   for larger databases parts `base.kba.001`, … appear automatically.
4. Part names: `base.kba`, `base.kba.001`, `base.kba.002`, …

### Unpacking

- Any part is accepted (`base.kba.001` → `base.kba` is treated as the base).
- Parts are read in `part_index` order; each is verified against `uncompressed_size`
  and `sha256`; on mismatch the archive is considered corrupted and the partial file is deleted.
- `transform != 0` or a newer `format_version` → error.

## 7. Compatibility and migration

- Schema version = `PRAGMA user_version`; format version = `kbf_meta.format_version`
  (compared by segments: `1.1.1 < 1.2 < 2.0`; a newer format is not readable).
- On open, indexes are brought to the reference list: missing ones or ones with a different
  SQL are recreated; `user_version` is unchanged.
- Format 1.0 is readable; writing always produces 1.1. There is no in-place conversion — re-import the PGN.
- New columns/tables are added by migration with a `user_version` bump; an older reader must
  refuse a database with a newer `user_version`.
- `Games.id` is stable: deleted games stay with `deleted = 1`; ids are never reused.
- In 2.1.0 deleting a game also deletes its `PositionHashes` rows.

## 8. Query examples

```sql
-- games of a player (as White), active
SELECT g.id FROM Games g
JOIN Players p ON p.id = g.white_id
WHERE g.deleted = 0 AND p.name = 'Kasparov, Garry';

-- Elo, year, result and ECO-range filter
SELECT COUNT(*) FROM Games g
JOIN Openings o ON o.id = g.opening_id
WHERE g.deleted = 0 AND g.white_elo >= 2500 AND g.year BETWEEN 1990 AND 2000
  AND g.result = 1 AND o.eco BETWEEN 'B01' AND 'B99';

-- top-10 openings
SELECT o.opening, COUNT(*) AS c FROM Games g JOIN Openings o ON o.id = g.opening_id
WHERE g.deleted = 0 AND o.opening <> '' GROUP BY o.opening ORDER BY c DESC LIMIT 10;

-- multi-filter page: id page first, then details by IN (two-phase query)
SELECT g.id FROM Games g
WHERE g.deleted = 0 AND g.year >= 1990 AND g.result = 1
ORDER BY g.id LIMIT 100 OFFSET 0;
```

## 9. CLI

```
Kletka --import <file.pgn>          # PGN → .kbf conversion (headless, no JavaFX; alias --convert)
Kletka --pack   <file.kbf> [out.kba]
Kletka --unpack <file.kba> [out.kbf]
```

In the GUI: «База» menu → "Convert PGN to .kbf database…", "Compress database…",
"Extract database…", "Open KletkaGigaBase".
"File → Open…" (`Ctrl+O`) accepts `.pgn`, `.klt`, `.kbf`, `.bin` (Polyglot book)
and `.kba` (an archive is extracted next to itself and the base is offered to open).

### KletkaGigaBase file name

- File name: `KletkaGigaBase<year>-<quarter in Roman numerals>.kbf`, e.g. `KletkaGigaBase2026-IV.kbf`.
- Settings: `base.gigabase.directory` — the folder (default `<config>/bases/KletkaGigaBase`),
  `base.gigabase.file` — full path of the last opened file.
- Resolution order in "Open KletkaGigaBase":
    1. `base.gigabase.file`, if the file exists;
    2. otherwise the newest (by modification time) `KletkaGigaBase*.kbf` in `base.gigabase.directory`;
    3. otherwise any `.kbf` in that folder;
    4. otherwise a message showing the folder path.
- After opening, the chosen path is stored in `base.gigabase.file`.

«База» menu: `Ctrl+I` — convert PGN → `.kbf`; `Ctrl+G` — open KletkaGigaBase.

## 10. Measurements

| Dataset | games | PGN | `.kbf` | `.kba` |
|---|---|---|---|---|
| TWIC Collection (full) | 3 634 717 | 3.12 GB (900 B/game) | 2.82 GB (812 B/game), format 1.0 | 724 MB zstd-19 (×4.01) |
| synthetic 100k (≈ Gigabase profile) | 100 000 | 44 MB (460 B) | 39.6 MB (415 B), format 1.0 | — |
| Lumbra Gigabase OTB Complete | 13 479 096 | 12.43 GB (922 B/game) | 12.70 GB (942 B/game), format 1.0 | ≈3.1–3.3 GB zstd-19 |
| Lumbra Gigabase OTB Complete (format 1.1.1) | 13 479 096 | 12.43 GB | 8.06 GB (598 B/game) | — |

Import: TWIC — 645 → **10 048 games/s** (×15.6 after optimisation: drop indexes, batch
`GameHeaders`, `synchronous = OFF`, explicit `id`); Gigabase — 6 979 games/s (41 min),
full cycle with indexes and `ANALYZE` ≈ 1.5 h. Import memory — 60–110 MB (constant).
Opening a 13.5M-game base — 0.1–0.3 s (counters from `kbf_meta`).
`VACUUM` after import gains ~1–3 % — off by default.

Import of 13 479 096 games (format 1.1.1): 1408 s (**9 575 games/s**), `.kbf` 8.06 GB
(598 B/game), database open — 16 ms.
Elo sorting without filters: the first page comes from the partial index; a repeated query
on 13.5M games takes 3–5 s (the first one after index recreation takes longer).
`.kba` of format 1.1: 1.93 GiB (level 19) / 1.84 GiB (level 22) — below the 2 GiB per-file
limit (GitHub Releases); multipart remains a safety net.