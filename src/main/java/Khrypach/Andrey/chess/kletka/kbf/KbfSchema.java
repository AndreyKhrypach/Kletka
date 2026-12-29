/*
 *
 *  * Copyright (c) 2025 Andrey Khrypach
 *  *
 *  * This program is free software: you can redistribute it and/or modify
 *  * it under the terms of the GNU General Public License as published by
 *  * the Free Software Foundation, either version 3 of the License, or
 *  * (at your option) any later version.
 *  *
 *  * This program is distributed in the hope that it will be useful,
 *  * but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 *  * GNU General Public License for more details.
 *  *
 *  * You should have received a copy of the GNU General Public License
 *  * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 *
 */

package Khrypach.Andrey.chess.kletka.kbf;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Схема .kbf v1: kbf_meta, Players, Events, Sites, Openings, Games, GameHeaders,
 * PositionHashes (пустая, задел 2.1.0) + индексы.
 */
public final class KbfSchema {

    private KbfSchema() {
    }

    private static final String[] DDL_V1 = {
            """
            CREATE TABLE kbf_meta (
                key   TEXT PRIMARY KEY,
                value TEXT
            ) WITHOUT ROWID
            """,
            """
            CREATE TABLE Players (
                id   INTEGER PRIMARY KEY,
                name TEXT NOT NULL UNIQUE COLLATE NOCASE
            )
            """,
            """
            CREATE TABLE Events (
                id   INTEGER PRIMARY KEY,
                name TEXT NOT NULL UNIQUE
            )
            """,
            """
            CREATE TABLE Sites (
                id   INTEGER PRIMARY KEY,
                name TEXT NOT NULL UNIQUE
            )
            """,
            """
            CREATE TABLE Openings (
                id        INTEGER PRIMARY KEY,
                eco       TEXT NOT NULL DEFAULT '',
                opening   TEXT NOT NULL DEFAULT '',
                variation TEXT NOT NULL DEFAULT '',
                UNIQUE(eco, opening, variation)
            )
            """,
            """
            CREATE TABLE Games (
                id            INTEGER PRIMARY KEY AUTOINCREMENT,
                white_id      INTEGER NOT NULL REFERENCES Players(id),
                black_id      INTEGER NOT NULL REFERENCES Players(id),
                event_id      INTEGER REFERENCES Events(id),
                site_id       INTEGER REFERENCES Sites(id),
                opening_id    INTEGER REFERENCES Openings(id),
                result        INTEGER NOT NULL DEFAULT 0,
                white_elo     INTEGER,
                black_elo     INTEGER,
                year          INTEGER,
                month         INTEGER,
                day           INTEGER,
                round         TEXT,
                subround      TEXT,
                annotator     TEXT,
                time_control  TEXT,
                source        TEXT,
                white_team    TEXT,
                black_team    TEXT,
                white_fide_id TEXT,
                black_fide_id TEXT,
                ply_count     INTEGER NOT NULL DEFAULT 0,
                moves_count   INTEGER NOT NULL DEFAULT 0,
                setup         INTEGER NOT NULL DEFAULT 0,
                fen           TEXT,
                position_type TEXT,
                deleted       INTEGER NOT NULL DEFAULT 0,
                moves_blob    BLOB NOT NULL,
                notes_blob    BLOB,
                content_hash  INTEGER
            )
            """,
            "CREATE INDEX idx_games_active  ON Games(deleted, id)",
            "CREATE INDEX idx_games_white   ON Games(white_id, deleted)",
            "CREATE INDEX idx_games_black   ON Games(black_id, deleted)",
            "CREATE INDEX idx_games_event   ON Games(event_id)",
            "CREATE INDEX idx_games_opening ON Games(opening_id)",
            "CREATE INDEX idx_games_year    ON Games(year)",
            "CREATE INDEX idx_games_result  ON Games(result)",
            "CREATE INDEX idx_games_welo    ON Games(white_elo, id) WHERE deleted = 0",
            "CREATE INDEX idx_games_belo    ON Games(black_elo, id) WHERE deleted = 0",
            "CREATE INDEX idx_games_moves   ON Games(moves_count, id) WHERE deleted = 0",
            """
            CREATE TABLE GameHeaders (
                game_id INTEGER NOT NULL REFERENCES Games(id) ON DELETE CASCADE,
                ord     INTEGER NOT NULL,
                key     TEXT NOT NULL,
                value   TEXT,
                PRIMARY KEY (game_id, ord)
            ) WITHOUT ROWID
            """,
            """
            CREATE TABLE PositionHashes (
                game_id       INTEGER NOT NULL,
                ply           INTEGER NOT NULL,
                position_hash INTEGER NOT NULL,
                pawn_hash     INTEGER,
                material_sig  INTEGER,
                PRIMARY KEY (game_id, ply)
            ) WITHOUT ROWID
            """,
            "CREATE INDEX idx_pos_hash  ON PositionHashes(position_hash, game_id)",
            "CREATE INDEX idx_pawn_hash ON PositionHashes(pawn_hash, game_id)"
    };

    /** Прагмы для НОВОГО файла: page_size задаётся до создания таблиц. */
    public static void applyCreatePragmas(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA page_size = 8192");
            st.execute("PRAGMA journal_mode = DELETE");
            st.execute("PRAGMA foreign_keys = ON");
        }
    }

    /** Прагмы для открытого соединения. */
    public static void applyOpenPragmas(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA foreign_keys = ON");
            st.execute("PRAGMA busy_timeout = 5000");
        }
    }

    /** Создаёт схему v1, ставит application_id и user_version. */
    public static void createV1(Connection conn) throws SQLException {
        applyCreatePragmas(conn);
        inTransaction(conn, () -> {
            try (Statement st = conn.createStatement()) {
                for (String ddl : DDL_V1) {
                    st.execute(ddl);
                }
                st.execute("PRAGMA application_id = 0x4B424631");
                st.execute("PRAGMA user_version = " + KbfFormat.USER_VERSION);
            }
        });
    }

    /**
     * Ветка открытия: свежая база → createV1; существующая — сверяем индексы с DDL
     * (состав таблиц/колонок при этом не меняется, user_version остаётся 1).
     */
    public static void apply(Connection conn) throws SQLException {
        int version = userVersion(conn);

        if (version > KbfFormat.USER_VERSION) {
            throw new SQLException("База создана более новой версией Kletka: user_version="
                    + version + ", поддерживается до " + KbfFormat.USER_VERSION);
        }
        if (version == 0) {
            createV1(conn);
            return;
        }
        ensureIndexes(conn);
    }
    /**
     * Приводит индексы к виду из {@link #DDL_V1}: чего нет или чей SQL не совпадает —
     * пересоздаёт. Лечит базы, созданные до смены набора индексов (partial-индексы
     * сортировки Elo/ходов). Версию схемы не поднимает — состав таблиц тот же.
     */
    public static void ensureIndexes(Connection conn) throws SQLException {
        java.util.Map<String, String> expected = new java.util.LinkedHashMap<>();
        for (String ddl : indexDdl()) {
            expected.put(indexName(ddl), normalizeSql(ddl));
        }

        java.util.Map<String, String> current = new java.util.HashMap<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT name, sql FROM sqlite_master WHERE type='index' AND sql IS NOT NULL")) {
            while (rs.next()) {
                current.put(rs.getString(1), normalizeSql(rs.getString(2)));
            }
        }

        java.util.List<String> stale = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, String> e : expected.entrySet()) {
            if (!e.getValue().equals(current.get(e.getKey()))) {
                stale.add(e.getKey());
            }
        }
        if (stale.isEmpty()) return;

        try (Statement st = conn.createStatement()) {
            for (String name : stale) {
                st.execute("DROP INDEX IF EXISTS \"" + name + "\"");
            }
            for (String ddl : indexDdl()) {
                if (stale.contains(indexName(ddl))) {
                    st.execute(ddl);
                }
            }
        }
    }

    /** lower + схлопнутые пробелы + пробелы у скобок/запятых — для сравнения DDL. */
    private static String normalizeSql(String sql) {
        if (sql == null) return "";
        return sql.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("\\s+", " ")
                .replaceAll("\\s*([(),])\\s*", "$1")
                .trim();
    }

    public static int userVersion(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("PRAGMA user_version")) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    public static int applicationId(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("PRAGMA application_id")) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    /** Файл — наша база? (conn должен быть уже открыт) */
    public static boolean isKbf(Connection conn) throws SQLException {
        return applicationId(conn) == KbfFormat.APPLICATION_ID;
    }

    /** Есть ли колонка в таблице (PRAGMA table_info). */
    public static boolean hasColumn(Connection conn, String table, String column) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (rs.next()) {
                if (column.equalsIgnoreCase(rs.getString("name"))) return true;
            }
        }
        return false;
    }

    /** Формат 1.0: тело партии лежит текстом в Games.moves_text. */
    public static boolean isLegacyMovesText(Connection conn) throws SQLException {
        return hasColumn(conn, "Games", "moves_text");
    }

    private static void inTransaction(Connection conn, SqlRunnable body) throws SQLException {
        boolean autoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            body.run();
            conn.commit();
        } catch (SQLException | RuntimeException e) {
            try {
                conn.rollback();
            } catch (SQLException ignored) {
            }
            throw e;
        } finally {
            conn.setAutoCommit(autoCommit);
        }
    }

    @FunctionalInterface
    private interface SqlRunnable {
        void run() throws SQLException;
    }

    /** Только DDL индексов. */
    public static java.util.List<String> indexDdl() {
        return java.util.Arrays.stream(DDL_V1)
                .filter(s -> s.startsWith("CREATE INDEX"))
                .toList();
    }

    /** Удалить все явные индексы (перед массовым импортом). */
    public static void dropIndexes(Connection conn) throws SQLException {
        java.util.List<String> names = new java.util.ArrayList<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT name FROM sqlite_master WHERE type='index' AND sql IS NOT NULL")) {
            while (rs.next()) names.add(rs.getString(1));
        }
        if (names.isEmpty()) return;
        try (Statement st = conn.createStatement()) {
            for (String n : names) {
                st.execute("DROP INDEX IF EXISTS \"" + n + "\"");
            }
        }
    }

    /** Колбэк перед созданием каждого индекса: (номер с 0, всего, имя). */
    @FunctionalInterface
    public interface IndexListener {
        void onIndex(int index, int total, String name);
    }

    /** Создать все индексы (после импорта). */
    public static void createIndexes(Connection conn) throws SQLException {
        createIndexes(conn, null);
    }

    /** Создать все индексы с уведомлением о каждом шаге (12 индексов → 12 шагов прогресса). */
    public static void createIndexes(Connection conn, IndexListener listener) throws SQLException {
        java.util.List<String> ddl = indexDdl();
        try (Statement st = conn.createStatement()) {
            for (int i = 0; i < ddl.size(); i++) {
                String sql = ddl.get(i);
                if (listener != null) {
                    listener.onIndex(i, ddl.size(), indexName(sql));
                }
                st.execute(sql);
            }
        }
    }

    /** "CREATE INDEX idx_games_active ON Games(...)" → "idx_games_active". */
    private static String indexName(String ddl) {
        String up = ddl.toUpperCase(java.util.Locale.ROOT);
        int on = up.indexOf(" ON ");
        if (on < 0) return ddl.trim();
        int id = up.indexOf("INDEX");
        return (id >= 0 && id < on) ? ddl.substring(id + 5, on).trim() : ddl.substring(0, on).trim();
    }
}
