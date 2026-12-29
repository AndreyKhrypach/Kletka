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
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;

/**
 * Вставка PgnRecord в .kbf с кэшем справочников (Players/Events/Sites/Openings).
 * Транзакциями НЕ управляет — commit/rollback на вызывающем.
 */
public final class KbfWriter implements AutoCloseable {

    private final Connection conn;

    /** v1.0: тело в Games.moves_text; 1.1: Games.moves_blob + notes_blob. */
    private final boolean legacyMoves;

    private final Map<String, Integer> players = new HashMap<>();
    private final Map<String, Integer> events = new HashMap<>();
    private final Map<String, Integer> sites = new HashMap<>();
    private final Map<String, Integer> openings = new HashMap<>();
    private boolean loaded;

    private final PreparedStatement insPlayer;
    private final PreparedStatement insEvent;
    private final PreparedStatement insSite;
    private final PreparedStatement insOpening;
    private final PreparedStatement insGame;
    private final PreparedStatement insHeader;

    private long nextGameId = -1;
    private int pendingHeaders;

    public KbfWriter(Connection conn) throws SQLException {
        this.conn = conn;
        this.insPlayer = conn.prepareStatement(
                "INSERT INTO Players(name) VALUES(?)", Statement.RETURN_GENERATED_KEYS);
        this.insEvent = conn.prepareStatement(
                "INSERT INTO Events(name) VALUES(?)", Statement.RETURN_GENERATED_KEYS);
        this.insSite = conn.prepareStatement(
                "INSERT INTO Sites(name) VALUES(?)", Statement.RETURN_GENERATED_KEYS);
        this.insOpening = conn.prepareStatement(
                "INSERT INTO Openings(eco, opening, variation) VALUES(?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS);
        this.legacyMoves = KbfSchema.isLegacyMovesText(conn);

        String movesCols = legacyMoves
                ? "moves_text, content_hash)"
                : "moves_blob, notes_blob, content_hash)";
        String movesVals = legacyMoves ? "?, ?)" : "?, ?, ?)";
        this.insGame = conn.prepareStatement("""
                INSERT INTO Games (id, white_id, black_id, event_id, site_id, opening_id, result,
                                   white_elo, black_elo, year, month, day,
                                   round, subround, annotator, time_control, source,
                                   white_team, black_team, white_fide_id, black_fide_id,
                                   ply_count, moves_count, setup, fen, position_type, deleted,
                """ + movesCols + """
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0,
                """ + movesVals);
        this.insHeader = conn.prepareStatement(
                "INSERT INTO GameHeaders(game_id, ord, key, value) VALUES(?, ?, ?, ?)");
    }

    // ========== СЛОВАРИ ==========

    public void loadDictionaries() throws SQLException {
        if (loaded) return;

        loadSimple("SELECT id, name FROM Players", players, true);
        loadSimple("SELECT id, name FROM Events", events, false);
        loadSimple("SELECT id, name FROM Sites", sites, false);

        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT id, eco, opening, variation FROM Openings")) {
            while (rs.next()) {
                openings.put(openingKey(rs.getString(2), rs.getString(3), rs.getString(4)), rs.getInt(1));
            }
        }
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COALESCE(MAX(id), 0) FROM Games")) {
            rs.next();
            nextGameId = rs.getInt(1) + 1L;
        }
        loaded = true;
    }

    private void loadSimple(String sql, Map<String, Integer> map, boolean lowerKey) throws SQLException {
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                String name = rs.getString(2);
                map.put(lowerKey ? name.toLowerCase() : name, rs.getInt(1));
            }
        }
    }

    // ========== ВСТАВКА ==========

    /** @return id добавленной партии */
    public int insert(PgnRecord rec) throws SQLException {
        if (!loaded) loadDictionaries();

        int whiteId = playerId(rec.white() == null ? "?" : rec.white());
        int blackId = playerId(rec.black() == null ? "?" : rec.black());
        Integer eventId = dictId(events, rec.event(), insEvent);
        Integer siteId = dictId(sites, rec.site(), insSite);
        Integer openingId = openingId(rec.eco(), rec.opening(), rec.variation());

        int i = 1;
        int gameId = (int) nextGameId++;

        insGame.setInt(i++, gameId);              // ← id первым
        insGame.setInt(i++, whiteId);
        insGame.setInt(i++, blackId);
        setIntOrNull(insGame, i++, eventId);
        setIntOrNull(insGame, i++, siteId);
        setIntOrNull(insGame, i++, openingId);
        insGame.setInt(i++, rec.result());
        setIntOrNull(insGame, i++, rec.whiteElo());
        setIntOrNull(insGame, i++, rec.blackElo());
        setIntOrNull(insGame, i++, rec.year());
        setIntOrNull(insGame, i++, rec.month());
        setIntOrNull(insGame, i++, rec.day());
        insGame.setString(i++, rec.round());
        insGame.setString(i++, rec.subround());
        insGame.setString(i++, rec.annotator());
        insGame.setString(i++, rec.timeControl());
        insGame.setString(i++, rec.source());
        insGame.setString(i++, rec.whiteTeam());
        insGame.setString(i++, rec.blackTeam());
        insGame.setString(i++, rec.whiteFideId());
        insGame.setString(i++, rec.blackFideId());
        insGame.setInt(i++, rec.plyCount());
        insGame.setInt(i++, rec.movesCount());
        insGame.setInt(i++, rec.setup());
        insGame.setString(i++, rec.fen());
        insGame.setString(i++, rec.positionType());
        if (legacyMoves) {
            insGame.setString(i++, rec.movesText());
        } else {
            insGame.setBytes(i++, rec.movesBlob());
            if (rec.notesBlob() == null) insGame.setNull(i++, java.sql.Types.BLOB);
            else insGame.setBytes(i++, rec.notesBlob());
        }
        insGame.setInt(i, rec.contentHash());
        insGame.executeUpdate();

        if (!rec.extras().isEmpty()) {
            int ord = 0;
            for (PgnRecord.Header h : rec.extras()) {
                insHeader.setInt(1, gameId);
                insHeader.setInt(2, ord++);
                insHeader.setString(3, h.key());
                insHeader.setString(4, h.value());
                insHeader.addBatch();
                pendingHeaders++;
            }
        }
        return gameId;
    }

    private int playerId(String name) throws SQLException {
        String n = name.trim();
        if (n.isEmpty()) n = "?";
        String key = n.toLowerCase();
        Integer id = players.get(key);
        if (id != null) return id;

        insPlayer.setString(1, n);
        insPlayer.executeUpdate();
        try (ResultSet keys = insPlayer.getGeneratedKeys()) {
            keys.next();
            id = keys.getInt(1);
        }
        players.put(key, id);
        return id;
    }

    private Integer dictId(Map<String, Integer> map, String value, PreparedStatement ins) throws SQLException {
        if (value == null) return null;
        String v = value.trim();
        if (v.isEmpty()) return null;

        Integer id = map.get(v);
        if (id != null) return id;

        ins.setString(1, v);
        ins.executeUpdate();
        try (ResultSet keys = ins.getGeneratedKeys()) {
            keys.next();
            id = keys.getInt(1);
        }
        map.put(v, id);
        return id;
    }

    private Integer openingId(String eco, String opening, String variation) throws SQLException {
        String e = eco == null ? "" : eco.trim();
        String o = opening == null ? "" : opening.trim();
        String v = variation == null ? "" : variation.trim();
        if (e.isEmpty() && o.isEmpty() && v.isEmpty()) return null;

        String key = openingKey(e, o, v);
        Integer id = openings.get(key);
        if (id != null) return id;

        insOpening.setString(1, e);
        insOpening.setString(2, o);
        insOpening.setString(3, v);
        insOpening.executeUpdate();
        try (ResultSet keys = insOpening.getGeneratedKeys()) {
            keys.next();
            id = keys.getInt(1);
        }
        openings.put(key, id);
        return id;
    }

    private static String openingKey(String eco, String opening, String variation) {
        return eco + "\u0000" + opening + "\u0000" + variation;
    }

    private static void setIntOrNull(PreparedStatement ps, int index, Integer value) throws SQLException {
        if (value == null) ps.setNull(index, java.sql.Types.INTEGER);
        else ps.setInt(index, value);
    }

    @Override
    public void close() {
        for (PreparedStatement ps : new PreparedStatement[]{
                insPlayer, insEvent, insSite, insOpening, insGame, insHeader}) {
            if (ps != null) {
                try {
                    ps.close();
                } catch (SQLException ignored) {
                }
            }
        }
    }

    /** Сбросить накопленные GameHeaders (вызывать перед commit). */
    public void flush() throws SQLException {
        if (pendingHeaders == 0) return;
        insHeader.executeBatch();
        insHeader.clearBatch();
        pendingHeaders = 0;
    }
}