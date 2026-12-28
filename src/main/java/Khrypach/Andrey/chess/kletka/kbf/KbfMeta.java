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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

/** Метаданные .kbf — таблица kbf_meta (key/value). */
public record KbfMeta(
        String created,
        String kletkaVersion,
        String name,
        String author,
        String description,
        String formatVersion,
        int zobristVersion,
        int pawnHashVersion
) {

    public static final String K_CREATED = "created";
    public static final String K_KLETKA_VERSION = "kletka_version";
    public static final String K_NAME = "name";
    public static final String K_AUTHOR = "author";
    public static final String K_DESCRIPTION = "description";
    public static final String K_FORMAT_VERSION = "format_version";
    public static final String K_ZOBRIST_VERSION = "zobrist_version";
    public static final String K_PAWN_HASH_VERSION = "pawn_hash_version";
    public static final String K_GAMES_TOTAL = "games_total";
    public static final String K_GAMES_ACTIVE = "games_active";

    public static KbfMeta defaultMeta(String kletkaVersion, String name) {
        return new KbfMeta(
                Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(),
                kletkaVersion,
                name,
                null,
                null,
                KbfFormat.FORMAT_VERSION,
                KbfFormat.ZOBRIST_VERSION,
                KbfFormat.PAWN_HASH_VERSION);
    }

    public static void write(Connection conn, KbfMeta meta) throws SQLException {
        Map<String, String> values = new LinkedHashMap<>();
        values.put(K_CREATED, meta.created());
        values.put(K_KLETKA_VERSION, meta.kletkaVersion());
        values.put(K_NAME, meta.name());
        values.put(K_AUTHOR, meta.author());
        values.put(K_DESCRIPTION, meta.description());
        values.put(K_FORMAT_VERSION,
                meta.formatVersion() == null || meta.formatVersion().isBlank()
                        ? KbfFormat.FORMAT_VERSION : meta.formatVersion());
        values.put(K_ZOBRIST_VERSION, String.valueOf(meta.zobristVersion()));
        values.put(K_PAWN_HASH_VERSION, String.valueOf(meta.pawnHashVersion()));

        String sql = "INSERT INTO kbf_meta(key, value) VALUES(?, ?) "
                + "ON CONFLICT(key) DO UPDATE SET value = excluded.value";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (Map.Entry<String, String> e : values.entrySet()) {
                ps.setString(1, e.getKey());
                ps.setString(2, e.getValue());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    public static KbfMeta read(Connection conn) throws SQLException {
        Map<String, String> values = new LinkedHashMap<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT key, value FROM kbf_meta")) {
            while (rs.next()) {
                values.put(rs.getString(1), rs.getString(2));
            }
        }
        return new KbfMeta(
                values.get(K_CREATED),
                values.get(K_KLETKA_VERSION),
                values.get(K_NAME),
                values.get(K_AUTHOR),
                values.get(K_DESCRIPTION),
                strOrDefault(values.get(K_FORMAT_VERSION), KbfFormat.FORMAT_VERSION),
                parseInt(values.get(K_ZOBRIST_VERSION), KbfFormat.ZOBRIST_VERSION),
                parseInt(values.get(K_PAWN_HASH_VERSION), KbfFormat.PAWN_HASH_VERSION));
    }

    private static String strOrDefault(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private static int parseInt(String value, int fallback) {
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static Long getLongOrNull(Connection conn, String key) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT value FROM kbf_meta WHERE key = ?")) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                String v = rs.getString(1);
                if (v == null) return null;
                try {
                    return Long.parseLong(v.trim());
                } catch (NumberFormatException e) {
                    return null;
                }
            }
        }
    }

    public static void setLong(Connection conn, String key, long value) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO kbf_meta(key, value) VALUES(?, ?) "
                        + "ON CONFLICT(key) DO UPDATE SET value = excluded.value")) {
            ps.setString(1, key);
            ps.setString(2, Long.toString(value));
            ps.executeUpdate();
        }
    }
}