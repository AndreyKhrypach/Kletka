# KBF — Kletka Base Format (версия 1.1.1)

**Язык:** Русский · [English](KBF-spec.en.md) · [中文](KBF-spec.zh.md)

`.kbf` — файл базы данных Kletka: обычная база **SQLite 3** с нормализованными заголовками PGN,
телом партии в структурном коде (`moves_blob` + `notes_blob`) и заделом под позиционные индексы.
Связанный контейнер: `.kba` (Kletka Base Archive) — тот же `.kbf`, сжатый zstd.

## 1. Идентификация

Магия `KBF1` **не** пишется в начало файла (байты 0..15 обязаны быть `SQLite format 3\0`).
База опознаётся по трём признакам:

| Признак | Значение |
|---|---|
| `PRAGMA application_id` | `0x4B424631` (ASCII `KBF1`) |
| `PRAGMA user_version` | `1` — версия **схемы** |
| Таблица `kbf_meta` | ключи `created`, `kletka_version`, `format_version`, … |

**Версия схемы и версия формата — разные вещи.**

| | Значение | Где |
|---|---|---|
| Версия схемы | `1` | `PRAGMA user_version` |
| Версия формата | `"1.0"` / `"1.1"` / `"1.1.1"` | `kbf_meta.format_version` (строка) |

Формат `1.0`: тело партии в `Games.moves_text` (TEXT).
Формат `1.1`: тело партии в `Games.moves_blob` + `Games.notes_blob` (BLOB, §4).
Формат `1.1.1`: то же, что 1.1, плюс partial-индексы сортировки (§3).

Версии формата сравниваются по числовым сегментам слева направо, отсутствующие сегменты
считаются нулём: `1.1.1 < 1.2 < 2.0`, `1.2 == 1.2.0`. Файл с `format_version` больше
поддерживаемой читатель обязан отвергнуть («база создана более новой версией Kletka»).
Версия схемы повышается только при изменении состава таблиц/колонок; набор индексов —
производная и в версию схемы не входит.

Читатель обязан проверить `application_id` и отказаться открывать файл с другим значением.
Если `user_version` больше поддерживаемой — понятная ошибка «база создана более новой версией Kletka».
Различить 1.0 и 1.1 читатель обязан по `PRAGMA table_info(Games)`:
наличие колонки `moves_text` → 1.0, `moves_blob` → 1.1.

## 2. `kbf_meta`

Таблица «ключ-значение» (`key TEXT PRIMARY KEY, value TEXT`), `WITHOUT ROWID`.

| Ключ | Смысл |
|---|---|
| `created` | дата создания, ISO-8601 UTC (`2026-01-02T03:04:05Z`) |
| `kletka_version` | версия Kletka, создавшей файл (`2.0.0`) |
| `name`, `author`, `description` | опциональные метаданные базы |
| `format_version` | версия формата KBF: `"1.0"`, `"1.1"` или `"1.1.1"` |
| `zobrist_version` | версия функции `position_hash` (`1`) — задел 2.1.0 |
| `pawn_hash_version` | версия функции `pawn_hash` (`1`) — задел 2.1.0 |
| `games_total` | счётчик всех партий (включая удалённые) |
| `games_active` | счётчик активных партий (`deleted = 0`) |

`games_total` / `games_active` — кэш для мгновенного открытия базы (13.5 млн партий открываются
за 0.1–0.3 с). Если ключей нет (база создана до их появления), читатель пересчитывает их по
покрывающему индексу `idx_games_active(deleted, id)` и записывает обратно.
Счётчики обязаны обновляться при мягком удалении и добавлении партий.

## 3. Схема (user_version = 1)

### Справочники

```sql
CREATE TABLE Players  (id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE COLLATE NOCASE);
CREATE TABLE Events   (id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE);
CREATE TABLE Sites    (id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE);
CREATE TABLE Openings (id INTEGER PRIMARY KEY,
                       eco TEXT NOT NULL DEFAULT '', opening TEXT NOT NULL DEFAULT '',
                       variation TEXT NOT NULL DEFAULT '', UNIQUE(eco, opening, variation));
```

`Players.name` сравнивается без учёта регистра только для ASCII (`COLLATE NOCASE`);
для кириллицы и других алфавитов читатель регистрирует SQL-функцию `kcontains(haystack, needle)`
(регистронезависимый поиск подстроки) и использует её в подзапросах по справочникам.
`Openings` — одна запись на тройку (ECO, Opening, Variation), пустые значения хранятся как `''`.

### Games — одна строка = одна партия

| Колонка | Тип | Смысл |
|---|---|---|
| `id` | INTEGER PK AUTOINCREMENT | стабильный id, не переиспользуется |
| `white_id`, `black_id` | INTEGER NOT NULL → Players | |
| `event_id`, `site_id`, `opening_id` | INTEGER → справочники | NULL = не задано |
| `result` | INTEGER NOT NULL | `0=*`, `1=1-0`, `2=0-1`, `3=1/2-1/2` |
| `white_elo`, `black_elo` | INTEGER | NULL = «?» / отсутствует |
| `year`, `month`, `day` | INTEGER | частичная дата: `1840.??.??` → `year=1840, month=NULL, day=NULL` |
| `round`, `subround`, `annotator`, `time_control`, `source`, `white_team`, `black_team`, `white_fide_id`, `black_fide_id` | TEXT | NULL = тега не было; `''` = тег был пустым |
| `ply_count` | INTEGER NOT NULL DEFAULT 0 | из `[PlyCount]` либо подсчёт по телу |
| `moves_count` | INTEGER NOT NULL DEFAULT 0 | `(ply_count + 1) / 2` |
| `setup` | INTEGER NOT NULL DEFAULT 0 | `[SetUp "1"]` |
| `fen` | TEXT | `[FEN]`, NULL если нет |
| `position_type` | TEXT | `[PositionType]`, NULL если нет |
| `deleted` | INTEGER NOT NULL DEFAULT 0 | мягкое удаление |
| `moves_blob` | BLOB NOT NULL | **формат 1.1:** код ходов (§4) |
| `notes_blob` | BLOB | **формат 1.1:** комментарии/NAG/варианты; NULL, если их нет |
| `moves_text` | TEXT NOT NULL | **только формат 1.0:** тело партии текстом (устарело) |
| `content_hash` | INTEGER | хеш исходного текста партии (не для идентификации) |

В формате 1.1 колонки `moves_text` в таблице нет; в 1.0 нет `moves_blob` и `notes_blob`.

Индексы:

```
idx_games_active(deleted, id), idx_games_white(white_id, deleted),
idx_games_black(black_id, deleted), idx_games_event(event_id),
idx_games_opening(opening_id), idx_games_year(year), idx_games_result(result),
idx_games_welo(white_elo, id) WHERE deleted = 0,
idx_games_belo(black_elo, id) WHERE deleted = 0,
idx_games_moves(moves_count, id) WHERE deleted = 0
```

Индексы сортировки (`idx_games_welo`, `idx_games_belo`, `idx_games_moves`) — partial
(`WHERE deleted = 0`) с завершающим `id`: запрос `ORDER BY white_elo DESC, id DESC`
обслуживается индексом без сортировки (на 13,5 млн партий — миллисекунды вместо минут).
В `DESC` значения `NULL` (неизвестный Elo) оказываются в конце, в `ASC` — в начале.
При открытии читатель сверяет индексы с эталонным списком и пересоздаёт отличающиеся
(`KbfSchema.ensureIndexes`) — на большой базе это разовая операция.

### GameHeaders — «прочие» теги PGN

```sql
CREATE TABLE GameHeaders (
    game_id INTEGER NOT NULL REFERENCES Games(id) ON DELETE CASCADE,
    ord     INTEGER NOT NULL,
    key     TEXT NOT NULL,
    value   TEXT,
    PRIMARY KEY (game_id, ord)
) WITHOUT ROWID;
```

Сюда попадают теги, для которых нет колонки (Variant, Termination, WhiteTitle, UTCDate,
EventDate, SourceDate, …). `ord` сохраняет относительный порядок.
Служебный тег Kletka `[Deleted]` в базу не пишется (используется колонка `deleted`).

### PositionHashes — задел 2.1.0 (в 2.0.0 всегда пустая)

```sql
CREATE TABLE PositionHashes (
    game_id       INTEGER NOT NULL,
    ply           INTEGER NOT NULL,
    position_hash INTEGER NOT NULL,   -- Polyglot key (Zobrist), 64-bit
    pawn_hash     INTEGER,            -- Zobrist только пешек
    material_sig  INTEGER,            -- опционально
    PRIMARY KEY (game_id, ply)
) WITHOUT ROWID;
CREATE INDEX idx_pos_hash  ON PositionHashes(position_hash, game_id);
CREATE INDEX idx_pawn_hash ON PositionHashes(pawn_hash, game_id);
```

`position_hash` = Polyglot key (совпадает с ключом Polyglot-книги Kletka),
`pawn_hash` = XOR только пешечных piece-square ключей. При несовпадении
`zobrist_version` / `pawn_hash_version` в `kbf_meta` читатель обязан сказать
«постройте позиционный индекс заново» и не использовать таблицу.

## 4. Кодек тела партии (формат 1.1)

Тело партии разбирается на **ходы** (`moves_blob`) и **заметки** (`notes_blob`).
Номера ходов и финальный результат не хранятся — восстанавливаются при чтении
(результат берётся из `Games.result`). Нормализация при записи: `0-0` → `O-O`,
`e8Q` → `e8=Q`, `1.e4` → `1. e4`, `;…`-комментарий остаётся как есть; суффиксы `!?`
уходят в заметки.

### `moves_blob`

```
[u8 version = 1]
далее — записи по 2 байта (little-endian) на полуход; при уточнении — 3 байта.
```

| Бит | Поле | Значение |
|---|---|---|
| 15..13 | piece | 0=P, 1=N, 2=B, 3=R, 4=Q, 5=K, 6=O-O, 7=O-O-O |
| 12..10 | promotion | 0=нет, 1=N, 2=B, 3=R, 4=Q |
| 9 | capture | `x` |
| 8 | check | `+` |
| 7 | mate | `#` |
| 6..4 | to-file | 0..7 (`a`..`h`) |
| 3..1 | to-rank | 0..7 (`1`..`8`) |
| 0 | has-extra | далее 1 байт уточнения |

Байт уточнения: бит 7 = `hasFile`, бит 6 = `hasRank`, биты 5..3 = file, биты 2..0 = rank
(`Nbd2` → file `b`; `R1e2` → rank `1`; `exd5` → file `e`).

Средний размер — 2 байта на полуход (≈4–6 байт SAN-текста + пробел в 1.0).

### `notes_blob`

```
[u8 version = 1]
записи: varint ply (LEB128), u8 kind, varint len, len байт UTF-8
```

| kind | Смысл |
|---|---|
| 1 | комментарий `{…}` или `;…` (вербатим, вместе со скобками) |
| 2 | NAG `$12` |
| 3 | вариант `( … )` целиком (вербатим, с вложенными скобками) |
| 4 | суффикс оценки `!`, `?`, `!!`, `!?` — печатается **без пробела** после предыдущего токена |
| 5 | нераспознанный токен (вербатим) — гарантия, что тело не теряется |

`ply` — число полуходов, уже прошедших к моменту появления заметки: заметка с `ply = k`
печатается перед ходом `k+1`. Заметки в потоке идут в порядке неубывания `ply`.

Восстановление текста: `1. e4 {c} e5!? 2. Nf3 1-0` — токены разделяются одним пробелом,
`kind = 4` приклеивается к предыдущему; результат дописывается из `Games.result`.
Для позиций из FEN, где первым ходят чёрные, нумерация начинается с `1...`.

## 5. Правила конвертации PGN ↔ KBF

### Импорт (PGN → KBF)

- Теги читаются в любом порядке (в PGN порядок не семантичен); дубликат тега — побеждает последний.
- Значения тегов сохраняются как есть (без экранирования); при экспорте `"` заменяется на `'`,
  `\r`/`\n` — на пробел.
- Тело партии — всё после блока заголовков; нормализуются переводы строк (`\r\n` → `\n`)
  и хвостовые пробелы.
- `[Date]` разбирается на `YYYY.MM.DD`; `??` и невалидные части → NULL.
- `WhiteElo`/`BlackElo`: `?`, пусто, нечисло → NULL.
- Кодировка исходника — UTF-8 (после конвертации кодировки).
- Партия без ходов (пустое тело) при импорте пропускается.

### Экспорт (KBF → PGN)

Теги печатаются в каноническом порядке:

```
Event, Site, Date, Round, White, Black, Result        ← Seven Tag Roster (обязателен первым)
Subround, WhiteElo, BlackElo, ECO, Opening, Variation, Annotator, TimeControl,
Source, WhiteTeam, BlackTeam, WhiteFideId, BlackFideId, PlyCount, SetUp, FEN, PositionType
GameHeaders (по ord)
```

Правила:

- отсутствующие обязательные теги печатаются заглушками: Event/Site/Round/White/Black → `?`,
  Date → `????.??.??` (или `1840.??.??` для частичной), Result → `*`;
- NULL в необязательном теге → тег не печатается; `''` → печатается как `""`;
- ECO/Opening/Variation с пустой строкой не печатаются; WhiteElo/BlackElo — только если не NULL;
- PlyCount печатается, если `ply_count > 0`;
- `SetUp "1"` + FEN — если `setup = 1`; PositionType — если не пусто;
- затем пустая строка и тело партии.

Round-trip семантически эквивалентен исходному PGN (набор тегов/значений и тело совпадают);
порядок тегов становится каноническим, а `[Deleted]` не восстанавливается.

## 6. `.kba` — Kletka Base Archive

Контейнер: заголовок 64 байта (little-endian) + поток zstd поверх `.kbf`.
Один архив = одна или несколько **частей** (мультипарт).

| Смещение | Размер | Поле |
|---|---|---|
| 0 | 4 | магия `KBA1` |
| 4 | 4 | `format_version` (int) = 1 |
| 8 | 1 | `transform`: `0 = none` (задел: `1 = moves-v1`) |
| 9 | 1 | `flags`: бит 0 = мультипарт (частей больше одной) |
| 10 | 2 | reserved (0) |
| 12 | 8 | `uncompressed_size` — размер несжатых данных **этой части** |
| 20 | 32 | `sha256` несжатых данных **этой части** |
| 52 | 4 | `part_index` (0 = `base.kba`) |
| 56 | 4 | `part_count` (≥ 1) |
| 60 | 4 | reserved (0) |

### Упаковка

1. `VACUUM INTO` — компактная копия базы (без свободных страниц). **Индексы не снимаются.**
2. Каждая часть сжимается независимо: zstd, один поток (детерминированно);
   Long Distance Matching (long = 27, окно 128 МБ) включается с уровня 20.
3. Часть закрывается, когда СЖАТЫЙ файл подходит к лимиту 2 GiB − 32 MiB.
   Если весь архив влезает — он состоит из одной части (part_count = 1, flags = 0).
   Для больших баз автоматически появляются части base.kba.001, …
4. Имена частей: `base.kba`, `base.kba.001`, `base.kba.002`, …

### Распаковка

- Принимается любая часть (`base.kba.001` → базовой считается `base.kba`).
- Части читаются по порядку `part_index`; каждая проверяется по `uncompressed_size`
  и `sha256`; при расхождении архив считается повреждённым, частичный файл удаляется.
- `transform != 0` или `format_version` больше поддерживаемой → ошибка.

## 7. Совместимость и миграция

- Версия схемы = `PRAGMA user_version`; версия формата = `kbf_meta.format_version`
  (сравнение по сегментам: `1.1.1 < 1.2 < 2.0`; более новый формат не читается).
- Индексы при открытии приводятся к эталонному списку: отсутствующие или с другим SQL
  пересоздаются; `user_version` при этом не меняется.
- Формат 1.0 читается; запись всегда в 1.1. Конвертации старых баз нет — переимпорт PGN.
- Новые колонки/таблицы добавляются миграцией с увеличением `user_version`;
  читатель старой версии обязан отказаться от базы с `user_version` больше своей.
- `Games.id` стабилен: при удалении партия остаётся с `deleted = 1`; id не переиспользуются.
- В 2.1.0 при удалении партии удаляются и её строки в `PositionHashes`.

## 8. Примеры запросов

```sql
-- партии игрока (за белых), активные
SELECT g.id FROM Games g
JOIN Players p ON p.id = g.white_id
WHERE g.deleted = 0 AND p.name = 'Kasparov, Garry';

-- фильтр по Elo, году, результату и ECO-диапазону
SELECT COUNT(*) FROM Games g
JOIN Openings o ON o.id = g.opening_id
WHERE g.deleted = 0 AND g.white_elo >= 2500 AND g.year BETWEEN 1990 AND 2000
  AND g.result = 1 AND o.eco BETWEEN 'B01' AND 'B99';

-- топ-10 дебютов
SELECT o.opening, COUNT(*) AS c FROM Games g JOIN Openings o ON o.id = g.opening_id
WHERE g.deleted = 0 AND o.opening <> '' GROUP BY o.opening ORDER BY c DESC LIMIT 10;

-- многофильтровая выборка: страница id, затем детали по IN (двухфазный запрос)
SELECT g.id FROM Games g
WHERE g.deleted = 0 AND g.year >= 1990 AND g.result = 1
ORDER BY g.id LIMIT 100 OFFSET 0;
```

## 9. CLI

```
Kletka --import <file.pgn>          # конвертация PGN → .kbf (headless, без JavaFX; алиас --convert)
Kletka --pack   <file.kbf> [out.kba]
Kletka --unpack <file.kba> [out.kbf]
```

В GUI то же самое: меню «База» → «Конвертировать PGN в базу .kbf…», «Сжать базу данных…»,
«Распаковать базу…», «Открыть KletkaGigaBase».
«Файл → Открыть…» (`Ctrl+O`) принимает `.pgn`, `.klt`, `.kbf`, `.bin` (Polyglot-книга)
и `.kba` (архив — сразу распаковывается рядом, с вопросом об открытии).

### Имя базы KletkaGigaBase

- Имя файла: `KletkaGigaBase<год>-<квартал римскими>.kbf`, например `KletkaGigaBase2026-IV.kbf`.
- Настройки: `base.gigabase.directory` — папка (по умолчанию `<config>/bases/KletkaGigaBase`),
  `base.gigabase.file` — полный путь к последнему открытому файлу.
- Порядок выбора в «Открыть KletkaGigaBase»:
    1. `base.gigabase.file`, если файл существует;
    2. иначе самый свежий (по времени изменения) `KletkaGigaBase*.kbf` в `base.gigabase.directory`;
    3. иначе любой `.kbf` в этой папке;
    4. если ничего нет — сообщение с путём к папке.
- После открытия выбранный путь записывается в `base.gigabase.file`.

Меню «База»: `Ctrl+I` — конвертация PGN → `.kbf`; `Ctrl+G` — открыть KletkaGigaBase.

## 10. Замеры

| Набор | партий | PGN | `.kbf` | `.kba` |
|---|---|---|---|---|
| TWIC Collection (полный) | 3 634 717 | 3.12 ГБ (900 B/партия) | 2.82 ГБ (812 B/партия), формат 1.0 | 724 МБ zstd-19 (×4.01) |
| синтетика 100k (≈ профиль Gigabase) | 100 000 | 44 МБ (460 B) | 39.6 МБ (415 B), формат 1.0 | — |
| Lumbra Gigabase OTB Complete | 13 479 096 | 12.43 ГБ (922 B/партия) | 12.70 ГБ (942 B/партия), формат 1.0 | ≈3.1–3.3 ГБ zstd-19 |
| Lumbra Gigabase OTB Complete (формат 1.1.1) | 13 479 096 | 12.43 ГБ | 8.06 ГБ (598 B/партия) | — |

Импорт: TWIC — 645 → **10 048 партий/с** (×15.6 после оптимизации: drop indexes, батч
`GameHeaders`, `synchronous = OFF`, явный `id`); Gigabase — 6 979 партий/с (41 мин),
полный цикл с индексами и `ANALYZE` ≈ 1.5 ч. Память импорта — 60–110 МБ (константа).
Открытие базы на 13.5 млн партий — 0.1–0.3 с (счётчики из `kbf_meta`).
`VACUUM` после импорта даёт ~1–3 % размера — по умолчанию не выполняется.

Импорт 13 479 096 партий в формате 1.1.1: 1408 с (**9 575 партий/с**), `.kbf` 8.06 ГБ
(598 B/партия), открытие базы — 16 мс.
Сортировка по Elo без фильтров: первая страница берётся по partial-индексу; повторный
запрос на 13.5 млн партий — 3–5 с (первый после пересоздания индексов дольше).
`.kba` формата 1.1: 1.93 GiB (level 19) / 1.84 GiB (level 22) — ниже лимита 2 GiB
на файл (GitHub Releases); мультипарт остаётся страховкой.