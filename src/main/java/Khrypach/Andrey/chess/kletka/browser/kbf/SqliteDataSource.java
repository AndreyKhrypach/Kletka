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

package Khrypach.Andrey.chess.kletka.browser.kbf;

import Khrypach.Andrey.chess.kletka.browser.GameDataSource;
import Khrypach.Andrey.chess.kletka.kbf.*;
import Khrypach.Andrey.chess.kletka.pgn.index.model.GameIndexEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.search.SearchCriteria;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sqlite.Function;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Источник данных поверх базы .kbf (SQLite). */
public class SqliteDataSource implements GameDataSource {

    private static final Logger log = LoggerFactory.getLogger(SqliteDataSource.class);

    private static final String SELECT_BASE = """
            SELECT g.id, pw.name AS white, pb.name AS black,
                   ev.name AS event, si.name AS site,
                   o.eco AS eco, o.opening AS opening, o.variation AS variation,
                   g.result, g.white_elo, g.black_elo, g.year, g.ply_count,
                   g.deleted, g.content_hash
            FROM Games g
            JOIN Players pw ON pw.id = g.white_id
            JOIN Players pb ON pb.id = g.black_id
            LEFT JOIN Events ev ON ev.id = g.event_id
            LEFT JOIN Sites si ON si.id = g.site_id
            LEFT JOIN Openings o ON o.id = g.opening_id
            """;

    private static final String SELECT_PGN_COLS = """
            SELECT pw.name AS white, pb.name AS black, ev.name AS event, si.name AS site,
                   o.eco AS eco, o.opening AS opening, o.variation AS variation,
                   g.result, g.white_elo, g.black_elo, g.year, g.month, g.day,
                   g.round, g.subround, g.annotator, g.time_control, g.source,
                   g.white_team, g.black_team, g.white_fide_id, g.black_fide_id,
                   g.ply_count, g.setup, g.fen, g.position_type,
            """;

    private static final String SELECT_PGN_TAIL = """
            FROM Games g
            JOIN Players pw ON pw.id = g.white_id
            JOIN Players pb ON pb.id = g.black_id
            LEFT JOIN Events ev ON ev.id = g.event_id
            LEFT JOIN Sites si ON si.id = g.site_id
            LEFT JOIN Openings o ON o.id = g.opening_id
            WHERE g.id = ? AND g.deleted = 0
            """;
    private KbfWriter writer;
    private final Path dbPath;
    private final Object lock = new Object();
    private Connection conn;
    /** v1.0: тело в Games.moves_text; 1.1: Games.moves_blob + notes_blob. */
    private boolean legacyMoves;
    private String selectPgn;

    private int gameCount;
    private int activeCount;

    // ========== ОТКРЫТИЕ / СОЗДАНИЕ ==========

    public SqliteDataSource(Path dbPath) throws IOException {
        this.dbPath = dbPath;
        long t0 = System.currentTimeMillis();
        try {
            this.conn = DriverManager.getConnection("jdbc:sqlite:" + dbPath.toAbsolutePath());
            KbfSchema.applyOpenPragmas(conn);

            if (!KbfSchema.isKbf(conn)) {
                close();
                throw new IOException("Файл не является базой Kletka (KBF): " + dbPath.getFileName());
            }
            KbfSchema.apply(conn);                      // ветка миграции
            checkFormatVersion(conn);
            registerFunctions(conn);
            this.legacyMoves = KbfSchema.isLegacyMovesText(conn);
            this.selectPgn = SELECT_PGN_COLS
                    + (legacyMoves ? "g.moves_text " : "g.moves_blob, g.notes_blob ")
                    + SELECT_PGN_TAIL;

            long t1 = System.currentTimeMillis();
            loadCounters();
            long t2 = System.currentTimeMillis();
            this.writer = new KbfWriter(conn);
            log.info("SqliteDataSource opened in {} ms (connect+schema={} ms, counters={} ms, writer={} ms): {}",
                    System.currentTimeMillis() - t0, t1 - t0, t2 - t1,
                    System.currentTimeMillis() - t2, dbPath.getFileName());
        } catch (SQLException e) {
            close();
            throw new IOException("Не удалось открыть базу " + dbPath.getFileName() + ": " + e.getMessage(), e);
        }
    }

    /** Создать новую пустую базу .kbf. */
    public static SqliteDataSource create(Path dbPath, KbfMeta meta) throws IOException {
        if (Files.exists(dbPath)) {
            throw new IOException("Файл уже существует: " + dbPath);
        }
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dbPath.toAbsolutePath())) {
            KbfSchema.apply(c);                         // user_version = 0 → createV1
            KbfMeta.write(c, meta);
        } catch (SQLException e) {
            throw new IOException("Не удалось создать базу " + dbPath.getFileName() + ": " + e.getMessage(), e);
        }
        return new SqliteDataSource(dbPath);
    }

    private static void registerFunctions(Connection conn) throws SQLException {
        Function.create(conn, "kcontains", new Function() {
            @Override
            protected void xFunc() throws SQLException {
                String haystack = value_text(0);
                String needle = value_text(1);
                if (haystack == null || needle == null) {
                    result(0);
                    return;
                }
                result(haystack.toLowerCase().contains(needle.toLowerCase()) ? 1 : 0);
            }
        });
    }

    /** Файл записан более новым форматом KBF — читать не умеем. */
    private static void checkFormatVersion(Connection conn) throws SQLException, IOException {
        String fileVersion = KbfMeta.read(conn).formatVersion();
        if (KbfFormat.isNewerFormatVersion(fileVersion)) {
            throw new IOException("База создана более новой версией Kletka: формат " + fileVersion
                    + ", поддерживается до " + KbfFormat.FORMAT_VERSION);
        }
    }

    @Override
    public void close() {
        synchronized (lock) {
            if (writer != null) {
                writer.close();
                writer = null;
            }
            if (conn != null) {
                try {
                    conn.close();
                } catch (SQLException e) {
                    log.warn("close: {}", e.getMessage());
                }
                conn = null;
            }
        }
    }

    /**
     * Счётчики партий: из kbf_meta (O(1)). Если ключей нет (база старого образца) —
     * считаем по покрывающему индексу idx_games_active и сохраняем в kbf_meta.
     */
    private void loadCounters() throws SQLException {
        Long total = KbfMeta.getLongOrNull(conn, KbfMeta.K_GAMES_TOTAL);
        Long active = KbfMeta.getLongOrNull(conn, KbfMeta.K_GAMES_ACTIVE);

        if (total == null || active == null) {
            long tc = System.currentTimeMillis();
            try (Statement st = conn.createStatement()) {
                try (ResultSet rs = st.executeQuery(
                        "SELECT COUNT(*) FROM Games WHERE deleted = 0")) {
                    rs.next();
                    active = rs.getLong(1);
                }
                try (ResultSet rs = st.executeQuery(
                        "SELECT COUNT(*) FROM Games WHERE deleted = 1")) {
                    rs.next();
                    total = active + rs.getLong(1);
                }
            }
            KbfMeta.setLong(conn, KbfMeta.K_GAMES_TOTAL, total);
            KbfMeta.setLong(conn, KbfMeta.K_GAMES_ACTIVE, active);
            log.info("Counters computed in {} ms: total={}, active={}",
                    System.currentTimeMillis() - tc, total, active);
        }

        gameCount = (int) (long) total;
        activeCount = (int) (long) active;
    }

    private void saveCounters() throws SQLException {
        KbfMeta.setLong(conn, KbfMeta.K_GAMES_TOTAL, gameCount);
        KbfMeta.setLong(conn, KbfMeta.K_GAMES_ACTIVE, activeCount);
    }

    // ========== МЕТАДАННЫЕ ==========

    @Override
    public Path getSourcePath() {
        return dbPath;
    }

    @Override
    public String getTitleTag() {
        return "[DB]";
    }

    @Override
    public int getGameCount() {
        synchronized (lock) {
            return gameCount;
        }
    }

    @Override
    public int getActiveCount() {
        synchronized (lock) {
            return activeCount;
        }
    }

    @Override
    public void reload() throws IOException {
        synchronized (lock) {
            try {
                loadCounters();
            } catch (SQLException e) {
                throw new IOException("Не удалось перечитать базу: " + e.getMessage(), e);
            }
        }
    }

    @Override
    public int getFormatVersion() {
        synchronized (lock) {
            try {
                return KbfSchema.userVersion(conn);
            } catch (SQLException e) {
                return 0;
            }
        }
    }

    @Override
    public List<GameIndexEntry> getActiveGames() {
        return query(SearchCriteria.empty(), 0, Integer.MAX_VALUE);
    }

    // ========== ВЫБОРКА ==========

    @Override
    public List<GameIndexEntry> query(SearchCriteria criteria, int offset, int limit) {
        SearchCriteria c = (criteria == null) ? SearchCriteria.empty() : criteria;
        if (offset < 0) offset = 0;
        if (limit <= 0) return List.of();

        synchronized (lock) {
            List<Integer> ids = queryPageIds(c, offset, limit);
            List<GameIndexEntry> out = new ArrayList<>(ids.size());
            for (int from = 0; from < ids.size(); from += 500) {
                int to = Math.min(from + 500, ids.size());
                out.addAll(fetchByIds(ids.subList(from, to)));
            }
            return out;
        }
    }

    /** Страница только из id: без join-ов (кроме сортировки по именам), планировщик не путается. */
    private List<Integer> queryPageIds(SearchCriteria c, int offset, int limit) {
        SqlWhere where = buildWhere(c);
        String order = buildOrderBy(c);
        boolean namesSort = c.hasSort() && c.sortGroup() == SearchCriteria.SortGroup.NAMES;

        String from = namesSort
                ? "SELECT g.id FROM Games g JOIN Players pw ON pw.id = g.white_id "
                + "JOIN Players pb ON pb.id = g.black_id"
                : "SELECT g.id FROM Games g";

        String sql = from + where.sql() + " ORDER BY " + order + " LIMIT ? OFFSET ?";

        List<Integer> ids = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            int i = bind(ps, where.params(), 1);
            ps.setInt(i++, limit);
            ps.setInt(i, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) ids.add(rs.getInt(1));
            }
            return ids;
        } catch (SQLException e) {
            throw new UncheckedIOException(new IOException("Ошибка выборки id: " + e.getMessage(), e));
        }
    }

    /** Детали для набора id (порядок сохраняется). */
    private List<GameIndexEntry> fetchByIds(List<Integer> ids) {
        if (ids.isEmpty()) return List.of();

        String sql = SELECT_BASE + " WHERE g.id IN (" + placeholders(ids.size()) + ")";
        Map<Integer, GameIndexEntry> byId = new HashMap<>(ids.size() * 2);

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < ids.size(); i++) {
                ps.setInt(i + 1, ids.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    GameIndexEntry e = mapEntry(rs);
                    byId.put(e.getId(), e);
                }
            }
        } catch (SQLException e) {
            throw new UncheckedIOException(new IOException("Ошибка чтения страницы: " + e.getMessage(), e));
        }

        List<GameIndexEntry> out = new ArrayList<>(ids.size());
        for (Integer id : ids) {
            GameIndexEntry e = byId.get(id);
            if (e != null) out.add(e);
        }
        return out;
    }

    @Override
    public int count(SearchCriteria criteria) {
        SearchCriteria c = (criteria == null) ? SearchCriteria.empty() : criteria;

        if (!c.hasFilter()) {                       // только сортировка/пагинация — все активные
            synchronized (lock) {
                return activeCount;
            }
        }

        synchronized (lock) {
            SqlWhere where = buildWhere(c);
            String sql = "SELECT COUNT(*) FROM Games g" + where.sql();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                bind(ps, where.params(), 1);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            } catch (SQLException e) {
                throw new UncheckedIOException(new IOException("Ошибка подсчёта: " + e.getMessage(), e));
            }
        }
    }

    @Override
    public SourceStats stats(int limit) {
        synchronized (lock) {
            try {
                List<Map.Entry<String, Integer>> eco = topBy(
                        "SELECT o.eco AS k, COUNT(*) AS c FROM Games g "
                                + "JOIN Openings o ON o.id = g.opening_id "
                                + "WHERE g.deleted = 0 AND o.eco <> '' AND o.eco <> '?' "
                                + "GROUP BY o.eco ORDER BY c DESC LIMIT ?", limit);

                List<Map.Entry<String, Integer>> openings = topBy(
                        "SELECT o.opening AS k, COUNT(*) AS c FROM Games g "
                                + "JOIN Openings o ON o.id = g.opening_id "
                                + "WHERE g.deleted = 0 AND o.opening <> '' AND o.opening <> '?' "
                                + "GROUP BY o.opening ORDER BY c DESC LIMIT ?", limit);

                return new SourceStats(activeCount, eco, openings);
            } catch (SQLException e) {
                throw new UncheckedIOException(new IOException("Ошибка статистики: " + e.getMessage(), e));
            }
        }
    }

    private List<Map.Entry<String, Integer>> topBy(String sql, int limit) throws SQLException {
        List<Map.Entry<String, Integer>> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(Map.entry(rs.getString(1), rs.getInt(2)));
                }
            }
        }
        return out;
    }

    // ========== ЧТЕНИЕ ==========

    @Override
    public String readGame(GameIndexEntry entry) throws IOException {
        synchronized (lock) {
            try (PreparedStatement ps = conn.prepareStatement(selectPgn)) {
                ps.setInt(1, entry.getId());
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        throw new IOException("Партия не найдена или удалена: id=" + entry.getId());
                    }
                    return buildPgn(entry.getId(), rs);
                }
            } catch (SQLException | RuntimeException e) {
                throw new IOException("Не удалось прочитать партию id=" + entry.getId() + ": " + e.getMessage(), e);
            }
        }
    }

    @Override
    public List<String> readGames(List<GameIndexEntry> entries, Consumer<Integer> progress) throws IOException {
        List<String> out = new ArrayList<>(entries == null ? 0 : entries.size());
        if (entries == null) return out;

        int done = 0;
        for (GameIndexEntry e : entries) {
            if (e != null && !e.isDeleted()) {
                try {
                    out.add(readGame(e));
                } catch (IOException ex) {
                    log.debug("readGames: id={} — {}", e.getId(), ex.getMessage());
                }
            }
            done++;
            if (progress != null) progress.accept(done);
        }
        return out;
    }

    // ========== УДАЛЕНИЕ ==========

    @Override
    public void deleteGame(GameIndexEntry entry) throws IOException {
        deleteGames(entry == null ? List.of() : List.of(entry), null);
    }

    @Override
    public int deleteGames(List<GameIndexEntry> entries, Consumer<Integer> progress) throws IOException {
        if (entries == null || entries.isEmpty()) return 0;

        synchronized (lock) {
            int total = entries.size();
            int done = 0;
            int changed = 0;

            try {
                conn.setAutoCommit(false);
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE Games SET deleted = 1 WHERE id = ? AND deleted = 0")) {
                    for (GameIndexEntry e : entries) {
                        if (e != null) {
                            ps.setInt(1, e.getId());
                            changed += ps.executeUpdate();
                        }
                        done++;
                        if (progress != null) progress.accept(done * 100 / total);
                    }
                    conn.commit();
                } catch (SQLException ex) {
                    conn.rollback();
                    throw ex;
                } finally {
                    conn.setAutoCommit(true);
                }
                activeCount = Math.max(0, activeCount - changed);
                saveCounters();
                return changed;
            } catch (SQLException e) {
                throw new IOException("Не удалось удалить партии: " + e.getMessage(), e);
            }
        }
    }

    // ========== ЗАПИСЬ ==========

    @Override
    public GameIndexEntry appendGame(String pgnContent) throws IOException {
        PgnRecord rec = PgnRecord.parse(pgnContent);

        synchronized (lock) {
            try {
                conn.setAutoCommit(false);
                int id;
                try {
                    id = insertRecord(rec);
                    conn.commit();
                } catch (SQLException ex) {
                    conn.rollback();
                    throw ex;
                } finally {
                    conn.setAutoCommit(true);
                }
                gameCount++;
                activeCount++;
                saveCounters();
                return getEntry(id);
            } catch (SQLException e) {
                throw new IOException("Не удалось добавить партию: " + e.getMessage(), e);
            }
        }
    }

    @Override
    public GameIndexEntry duplicateGame(GameIndexEntry entry) throws IOException {
        return appendGame(readGame(entry));
    }

    @Override
    public boolean supportsPaste() {
        return true;
    }

    /**
     * Вставка партий из буфера обмена (PGN-тексты): одна транзакция на всё,
     * счётчики kbf_meta обновляются один раз, id выдаются в конец базы.
     *
     * @param progress процент выполнения 0..100 (может быть null)
     */
    @Override
    public void pasteGames(List<String> pgnContents, Consumer<Integer> progress) throws IOException {
        if (pgnContents == null || pgnContents.isEmpty()) return;

        synchronized (lock) {
            int total = pgnContents.size();
            int done = 0;
            int inserted = 0;

            try {
                conn.setAutoCommit(false);
                try {
                    for (String pgn : pgnContents) {
                        if (pgn != null && !pgn.isBlank()) {
                            PgnRecord rec = PgnRecord.parse(pgn);
                            if (!rec.movesText().isEmpty()) {
                                insertRecord(rec);
                                inserted++;
                            }
                        }
                        done++;
                        if (progress != null) progress.accept(done * 100 / total);
                    }
                    conn.commit();
                } catch (SQLException ex) {
                    conn.rollback();
                    throw ex;
                } finally {
                    conn.setAutoCommit(true);
                }
            } catch (SQLException e) {
                throw new IOException("Не удалось вставить партии: " + e.getMessage(), e);
            }

            if (inserted == 0) return;

            gameCount += inserted;
            activeCount += inserted;
            try {
                saveCounters();
            } catch (SQLException e) {
                throw new IOException("Не удалось сохранить счётчики: " + e.getMessage(), e);
            }

            log.debug("pasteGames: вставлено {} партий (всего {}, активных {})",
                    inserted, gameCount, activeCount);
        }
    }

    @Override
    public boolean supportsRepack() {
        return false;
    }

    @Override
    public boolean supportsBookBuild() {
        return true;
    }

    // ========== ВСТАВКА ==========

    private int insertRecord(PgnRecord rec) throws SQLException {
        int id = writer.insert(rec);
        writer.flush();
        return id;
    }

    private GameIndexEntry getEntry(int id) throws SQLException, IOException {
        try (PreparedStatement ps = conn.prepareStatement(SELECT_BASE + " WHERE g.id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new IOException("Запись не найдена: id=" + id);
                return mapEntry(rs);
            }
        }
    }

    // ========== ПОСТРОЕНИЕ PGN ==========

    private String buildPgn(int gameId, ResultSet rs) throws SQLException {
        StringBuilder sb = new StringBuilder(1024);

        // 7 STR
        appendTag(sb, "Event", str(rs.getString("event"), "?"));
        appendTag(sb, "Site", str(rs.getString("site"), "?"));
        appendTag(sb, "Date", formatDate(rs));
        appendTag(sb, "Round", str(rs.getString("round"), "?"));
        appendTag(sb, "White", str(rs.getString("white"), "?"));
        appendTag(sb, "Black", str(rs.getString("black"), "?"));
        appendTag(sb, "Result", KbfFormat.decodeResult(rs.getInt("result")));

        // наши теги
        appendOptional(sb, "Subround", rs.getString("subround"));

        Integer welo = nullableInt(rs, "white_elo");
        if (welo != null) appendTag(sb, "WhiteElo", String.valueOf(welo));
        Integer belo = nullableInt(rs, "black_elo");
        if (belo != null) appendTag(sb, "BlackElo", String.valueOf(belo));

        appendIfNotEmpty(sb, "ECO", rs.getString("eco"));
        appendIfNotEmpty(sb, "Opening", rs.getString("opening"));
        appendIfNotEmpty(sb, "Variation", rs.getString("variation"));

        appendOptional(sb, "Annotator", rs.getString("annotator"));
        appendOptional(sb, "TimeControl", rs.getString("time_control"));
        appendOptional(sb, "Source", rs.getString("source"));
        appendOptional(sb, "WhiteTeam", rs.getString("white_team"));
        appendOptional(sb, "BlackTeam", rs.getString("black_team"));
        appendOptional(sb, "WhiteFideId", rs.getString("white_fide_id"));
        appendOptional(sb, "BlackFideId", rs.getString("black_fide_id"));

        int ply = rs.getInt("ply_count");
        if (ply > 0) appendTag(sb, "PlyCount", String.valueOf(ply));

        if (rs.getInt("setup") != 0) {
            appendTag(sb, "SetUp", "1");
            appendIfNotEmpty(sb, "FEN", rs.getString("fen"));
        } else {
            appendIfNotEmpty(sb, "FEN", rs.getString("fen"));
        }
        appendIfNotEmpty(sb, "PositionType", rs.getString("position_type"));

        // прочие заголовки — в исходном порядке
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT key, value FROM GameHeaders WHERE game_id = ? ORDER BY ord")) {
            ps.setInt(1, gameId);
            try (ResultSet hrs = ps.executeQuery()) {
                while (hrs.next()) {
                    appendOptional(sb, hrs.getString(1), hrs.getString(2));
                }
            }
        }

        sb.append('\n');

        String moves = legacyMoves
                ? rs.getString("moves_text")
                : KbfMovesCodec.decode(rs.getBytes("moves_blob"), rs.getBytes("notes_blob"),
                rs.getInt("result"), startsWithBlack(rs));
        if (moves != null && !moves.isEmpty()) {
            sb.append(moves);
            if (!moves.endsWith("\n")) sb.append('\n');
        }
        return sb.toString();
    }

    private static void appendTag(StringBuilder sb, String key, String value) {
        sb.append('[').append(key).append(" \"")
                .append(sanitize(value == null ? "" : value)).append("\"]\n");
    }

    /** NULL → тег не пишется; "" и любое значение → пишется как есть. */
    private static void appendOptional(StringBuilder sb, String key, String value) {
        if (value == null) return;
        appendTag(sb, key, value);
    }

    private static void appendIfNotEmpty(StringBuilder sb, String key, String value) {
        if (value == null || value.isBlank()) return;
        appendTag(sb, key, value);
    }

    private static String sanitize(String value) {
        return value.replace('"', '\'').replace('\n', ' ').replace('\r', ' ');
    }

    private static String str(String value, String fallback) {
        return value == null ? fallback : value;
    }

    private static String formatDate(ResultSet rs) throws SQLException {
        Integer year = nullableInt(rs, "year");
        Integer month = nullableInt(rs, "month");
        Integer day = nullableInt(rs, "day");
        if (year == null) return "????.??.??";
        String m = (month == null) ? "??" : String.format("%02d", month);
        String d = (day == null) ? "??" : String.format("%02d", day);
        return String.format("%04d.%s.%s", year, m, d);
    }

    private static boolean startsWithBlack(ResultSet rs) throws SQLException {
        String fen = rs.getString("fen");
        if (fen == null || fen.isBlank()) return false;
        String[] parts = fen.trim().split("\\s+");
        return parts.length > 1 && "b".equals(parts[1]);
    }

    // ========== WHERE / ORDER BY ==========

    private record SqlWhere(String sql, List<Object> params) {
    }

    private static String placeholders(int n) {
        return String.join(", ", java.util.Collections.nCopies(n, "?"));
    }

    private SqlWhere buildWhere(SearchCriteria c) {
        StringBuilder sb = new StringBuilder(" WHERE g.deleted = 0");
        List<Object> params = new ArrayList<>();

        // result
        String r1 = trimToNull(c.result1());
        String r2 = trimToNull(c.result2());
        if (r1 != null || r2 != null) {
            Integer code1 = canonicalResultCode(r1);
            Integer code2 = canonicalResultCode(r2);
            List<Integer> codes = new ArrayList<>();
            if (code1 != null) codes.add(code1);
            if (code2 != null && !codes.contains(code2)) codes.add(code2);
            if (codes.isEmpty()) {
                sb.append(" AND 0 = 1");
            } else {
                sb.append(" AND g.result IN (").append(placeholders(codes.size())).append(")");
                params.addAll(codes);
            }
        }

        // год
        if (c.yearFrom() != null) {
            sb.append(" AND g.year >= ?");
            params.add(c.yearFrom());
        }
        if (c.yearTo() != null) {
            sb.append(" AND g.year <= ?");
            params.add(c.yearTo());
        }

        // ECO диапазон
        String ecoFrom = trimToNull(c.ecoFrom());
        String ecoTo = trimToNull(c.ecoTo());
        if (ecoFrom != null || ecoTo != null) {
            sb.append(" AND g.opening_id IN (SELECT o.id FROM Openings o WHERE trim(o.eco) <> ''");
            if (ecoFrom != null) {
                sb.append(" AND o.eco >= ? COLLATE NOCASE");
                params.add(ecoFrom);
            }
            if (ecoTo != null) {
                sb.append(" AND o.eco <= ? COLLATE NOCASE");
                params.add(ecoTo);
            }
            sb.append(")");
        }

        // ходы
        if (c.movesFrom() != null || c.movesTo() != null) {
            sb.append(" AND g.moves_count > 0");
            if (c.movesFrom() != null) {
                sb.append(" AND g.moves_count >= ?");
                params.add(c.movesFrom());
            }
            if (c.movesTo() != null) {
                sb.append(" AND g.moves_count <= ?");
                params.add(c.movesTo());
            }
        }

        // Elo
        boolean eloFilter = c.whiteEloFrom() != null || c.whiteEloTo() != null
                || c.blackEloFrom() != null || c.blackEloTo() != null;
        if (eloFilter) {
            List<Object> directParams = new ArrayList<>();
            String direct = eloCond("g.white_elo", c.whiteEloFrom(), c.whiteEloTo(), directParams)
                    + " AND " + eloCond("g.black_elo", c.blackEloFrom(), c.blackEloTo(), directParams);

            if (c.ignoreColours()) {
                List<Object> swapParams = new ArrayList<>();
                String swap = eloCond("g.white_elo", c.blackEloFrom(), c.blackEloTo(), swapParams)
                        + " AND " + eloCond("g.black_elo", c.whiteEloFrom(), c.whiteEloTo(), swapParams);

                sb.append(" AND ((").append(direct).append(") OR (").append(swap).append("))");
                params.addAll(directParams);
                params.addAll(swapParams);
            } else {
                sb.append(" AND ").append(direct);
                params.addAll(directParams);
            }
        }

        // event / opening
        if (trimToNull(c.event()) != null) {
            sb.append(" AND g.event_id IN (SELECT e.id FROM Events e WHERE kcontains(e.name, ?))");
            params.add(c.event().trim());
        }
        if (trimToNull(c.opening()) != null) {
            sb.append(" AND g.opening_id IN (SELECT o.id FROM Openings o WHERE kcontains(o.opening, ?))");
            params.add(c.opening().trim());
        }

        // фамилии
        String wq = trimToNull(c.white());
        String bq = trimToNull(c.black());
        if (wq != null || bq != null) {
            if (c.ignoreColours()) {
                String q = (wq != null) ? wq : bq;
                sb.append(" AND (g.white_id IN (SELECT id FROM Players WHERE kcontains(name, ?))")
                        .append(" OR g.black_id IN (SELECT id FROM Players WHERE kcontains(name, ?)))");
                params.add(q);
                params.add(q);
            } else {
                if (wq != null) {
                    sb.append(" AND g.white_id IN (SELECT id FROM Players WHERE kcontains(name, ?))");
                    params.add(wq);
                }
                if (bq != null) {
                    sb.append(" AND g.black_id IN (SELECT id FROM Players WHERE kcontains(name, ?))");
                    params.add(bq);
                }
            }
        }

        return new SqlWhere(sb.toString(), params);
    }

    private static String eloCond(String col, Integer from, Integer to, List<Object> out) {
        if (from == null && to == null) return "1 = 1";
        StringBuilder sb = new StringBuilder(col + " IS NOT NULL AND " + col + " > 0");
        if (from != null) {
            sb.append(" AND ").append(col).append(" >= ?");
            out.add(from);
        }
        if (to != null) {
            sb.append(" AND ").append(col).append(" <= ?");
            out.add(to);
        }
        return sb.toString();
    }

    private String buildOrderBy(SearchCriteria c) {
        if (c == null || !c.hasSort()) return "g.id ASC";

        List<String> parts = new ArrayList<>();
        switch (c.sortGroup()) {
            case NAMES -> {
                if (isDir(c.whiteDir())) parts.add(strSort("pw.name", c.whiteDir()));
                if (isDir(c.blackDir())) parts.add(strSort("pb.name", c.blackDir()));
            }
            case ELO -> {
                if (isDir(c.whiteDir())) parts.add(intSort("g.white_elo", c.whiteDir()));
                if (isDir(c.blackDir())) parts.add(intSort("g.black_elo", c.blackDir()));
            }
            case MOVES -> {
                if (isDir(c.movesDir())) parts.add(intSort("g.moves_count", c.movesDir()));
            }
            default -> {
            }
        }
        if (parts.isEmpty()) return "g.id ASC";
        parts.add("g.id ASC");
        return String.join(", ", parts);
    }

    private static boolean isDir(SearchCriteria.SortDir dir) {
        return dir != null && dir != SearchCriteria.SortDir.NONE;
    }

    private static String strSort(String col, SearchCriteria.SortDir dir) {
        String d = dir == SearchCriteria.SortDir.DESC ? "DESC" : "ASC";
        return "CASE WHEN " + col + " IS NULL OR " + col + " = '' THEN 1 ELSE 0 END, "
                + col + " COLLATE NOCASE " + d;
    }

    private static String intSort(String col, SearchCriteria.SortDir dir) {
        String d = dir == SearchCriteria.SortDir.DESC ? "DESC" : "ASC";
        return "CASE WHEN " + col + " IS NULL OR " + col + " <= 0 THEN 1 ELSE 0 END, "
                + col + " " + d;
    }

    // ========== MAPPING ==========

    private static GameIndexEntry mapEntry(ResultSet rs) throws SQLException {
        Integer year = nullableInt(rs, "year");
        Integer welo = nullableInt(rs, "white_elo");
        Integer belo = nullableInt(rs, "black_elo");

        return GameIndexEntry.builder()
                .id(rs.getInt("id"))
                .white(nvl(rs.getString("white")))
                .black(nvl(rs.getString("black")))
                .event(nvl(rs.getString("event")))
                .site(nvl(rs.getString("site")))
                .eco(nvl(rs.getString("eco")))
                .opening(nvl(rs.getString("opening")))
                .variation(nvl(rs.getString("variation")))
                .result(KbfFormat.decodeResult(rs.getInt("result")))
                .year(year == null ? "" : String.valueOf(year))
                .plyCount(rs.getInt("ply_count"))
                .whiteElo(welo == null ? "?" : String.valueOf(welo))
                .blackElo(belo == null ? "?" : String.valueOf(belo))
                .deleted(rs.getInt("deleted") != 0)
                .hash(rs.getInt("content_hash"))
                .version(1)
                .offset(0)
                .length(0)
                .build();
    }

    private static String nvl(String value) {
        return value == null ? "" : value;
    }

    private static Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    private static void setIntOrNull(PreparedStatement ps, int index, Integer value) throws SQLException {
        if (value == null) ps.setNull(index, java.sql.Types.INTEGER);
        else ps.setInt(index, value);
    }

    private static int bind(PreparedStatement ps, List<Object> params, int start) throws SQLException {
        int i = start;
        for (Object p : params) {
            if (p instanceof Integer n) ps.setInt(i++, n);
            else if (p instanceof Long l) ps.setLong(i++, l);
            else if (p instanceof String s) ps.setString(i++, s);
            else ps.setObject(i++, p);
        }
        return i;
    }

    private static Integer canonicalResultCode(String value) {
        if (value == null) return null;
        return switch (value.trim()) {
            case "*" -> KbfFormat.RESULT_UNKNOWN;
            case "1-0" -> KbfFormat.RESULT_WHITE_WIN;
            case "0-1" -> KbfFormat.RESULT_BLACK_WIN;
            case "1/2-1/2" -> KbfFormat.RESULT_DRAW;
            default -> null;
        };
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String t = value.trim();
        return t.isEmpty() ? null : t;
    }
}
