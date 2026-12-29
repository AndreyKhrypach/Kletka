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

import Khrypach.Andrey.chess.kletka.pgn.index.util.HashUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Разобранная PGN-партия: нормализованные заголовки + тело ходов.
 * NULL в полях = тег отсутствовал; "" = тег присутствовал с пустым значением.
 */
public record PgnRecord(
        String white, String black,
        String event, String site,
        String eco, String opening, String variation,
        int result,
        Integer whiteElo, Integer blackElo,
        Integer year, Integer month, Integer day,
        String round, String subround, String annotator, String timeControl,
        String source, String whiteTeam, String blackTeam,
        String whiteFideId, String blackFideId,
        int plyCount, int movesCount,
        int setup, String fen, String positionType,
        String movesText,
        List<Header> extras,
        int contentHash,
        byte[] movesBlob,
        byte[] notesBlob
) {

    public record Header(String key, String value) {
    }

    public static final Set<String> KNOWN_TAGS = Set.of(
            "Event", "Site", "Date", "Round", "White", "Black", "Result",
            "Subround", "WhiteElo", "BlackElo", "ECO", "Opening", "Variation",
            "Annotator", "TimeControl", "Source", "WhiteTeam", "BlackTeam",
            "WhiteFideId", "BlackFideId", "PlyCount", "SetUp", "FEN", "PositionType",
            "Deleted");

    private static final Pattern COMMENT_BRACE = Pattern.compile("\\{[^}]*}");
    private static final Pattern COMMENT_SEMI = Pattern.compile(";[^\\n]*");
    private static final Pattern NAG = Pattern.compile("\\$\\d+");
    private static final Pattern VARIATION = Pattern.compile("\\([^()]*\\)");
    private static final Pattern MOVE_NUMBER = Pattern.compile("\\d+\\.+");
    private static final Pattern SUFFIX = Pattern.compile("[!?]+$");

    public static PgnRecord parse(String pgn) {
        String text = pgn == null ? "" : pgn.replace("\r\n", "\n").replace('\r', '\n');

        Map<String, String> known = new LinkedHashMap<>();
        Map<String, String> extras = new LinkedHashMap<>();
        for (String[] h : scanHeadersOrdered(text)) {
            if (KNOWN_TAGS.contains(h[0])) {
                known.put(h[0], h[1]);        // дубликат — побеждает последний
            } else {
                extras.put(h[0], h[1]);
            }
        }

        List<Header> extraList = new ArrayList<>(extras.size());
        for (Map.Entry<String, String> e : extras.entrySet()) {
            extraList.add(new Header(e.getKey(), e.getValue()));
        }

        int[] date = parseDate(known.get("Date"));
        String movesText = extractBody(text);
        KbfMovesCodec.Encoded encoded = KbfMovesCodec.encode(movesText);

        int ply = parseInt(known.get("PlyCount"), 0);
        if (ply <= 0) {
            ply = countPlies(movesText);
        }

        return new PgnRecord(
                known.get("White"),
                known.get("Black"),
                known.get("Event"),
                known.get("Site"),
                known.get("ECO"),
                known.get("Opening"),
                known.get("Variation"),
                KbfFormat.encodeResult(known.get("Result")),
                parseElo(known.get("WhiteElo")),
                parseElo(known.get("BlackElo")),
                date[0] > 0 ? date[0] : null,
                date[1] > 0 ? date[1] : null,
                date[2] > 0 ? date[2] : null,
                known.get("Round"),
                known.get("Subround"),
                known.get("Annotator"),
                known.get("TimeControl"),
                known.get("Source"),
                known.get("WhiteTeam"),
                known.get("BlackTeam"),
                known.get("WhiteFideId"),
                known.get("BlackFideId"),
                ply,
                ply > 0 ? (ply + 1) / 2 : 0,
                "1".equals(known.get("SetUp")) ? 1 : 0,
                known.get("FEN"),
                known.get("PositionType"),
                movesText,
                List.copyOf(extraList),
                HashUtils.hashString(text),
                encoded.moves(),
                encoded.notes());
    }

    // ========== ЗАГОЛОВКИ ==========

    /** Заголовки в порядке появления (без токенизации: идём по строкам-тегам). */
    public static List<String[]> scanHeadersOrdered(String pgn) {
        List<String[]> headers = new ArrayList<>();
        if (pgn == null || pgn.isEmpty()) return headers;

        int pos = 0, n = pgn.length();
        while (pos < n) {
            int lineEnd = pgn.indexOf('\n', pos);
            if (lineEnd < 0) lineEnd = n;

            int s = pos;
            while (s < lineEnd) {
                char c = pgn.charAt(s);
                if (c == ' ' || c == '\t' || c == '\r') s++;
                else break;
            }
            if (s >= lineEnd || pgn.charAt(s) != '[') break;

            int close = pgn.indexOf(']', s);
            if (close < 0 || close > lineEnd) break;

            int q1 = pgn.indexOf('"', s);
            if (q1 > 0 && q1 < close) {
                int q2 = pgn.indexOf('"', q1 + 1);
                if (q2 > q1 && q2 <= close) {
                    headers.add(new String[]{
                            pgn.substring(s + 1, q1).trim(),
                            pgn.substring(q1 + 1, q2)});
                }
            }
            pos = lineEnd + 1;
        }
        return headers;
    }

    /** Тело партии: после последнего заголовка и пустой строки (или сразу после ']'), с trim хвоста. */
    public static String extractBody(String fullPgn) {
        if (fullPgn == null || fullPgn.isEmpty()) return "";
        int lastBracket = fullPgn.lastIndexOf(']');
        if (lastBracket < 0) return fullPgn.strip();

        int bodyStart = -1;
        for (int i = lastBracket + 1; i < fullPgn.length() - 1; i++) {
            if (fullPgn.charAt(i) == '\n' && fullPgn.charAt(i + 1) == '\n') {
                bodyStart = i + 2;
                break;
            }
        }
        if (bodyStart < 0) {
            String after = fullPgn.substring(lastBracket + 1);
            if (!after.isBlank() && !after.stripLeading().startsWith("[")) return after.strip();
            return "";
        }
        return fullPgn.substring(bodyStart).strip();
    }

    // ========== РАЗБОР ЗНАЧЕНИЙ ==========

    /** "2024.05.01" → {2024, 5, 1}; "1840.??.??" → {1840, 0, 0}; мусор → {0, 0, 0}. */
    static int[] parseDate(String date) {
        int[] out = {0, 0, 0};
        if (date == null) return out;
        String[] parts = date.trim().split("\\.");
        if (parts.length == 0) return out;
        out[0] = parseInt(parts[0], 0);
        if (out[0] <= 0 || out[0] > 9999) {
            out[0] = 0;
            return out;
        }
        if (parts.length > 1) {
            int m = parseInt(parts[1], 0);
            if (m >= 1 && m <= 12) out[1] = m;
        }
        if (parts.length > 2) {
            int d = parseInt(parts[2], 0);
            if (d >= 1 && d <= 31) out[2] = d;
        }
        return out;
    }

    static Integer parseElo(String value) {
        if (value == null) return null;
        String v = value.trim();
        if (v.isEmpty() || "?".equals(v) || "-".equals(v)) return null;
        int elo = parseInt(v, 0);
        return elo > 0 ? elo : null;
    }

    private static int parseInt(String value, int fallback) {
        if (value == null) return fallback;
        String v = value.trim();
        if (v.isEmpty() || "?".equals(v)) return fallback;
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** Кол-во полуходов по телу партии (без комментариев/вариантов/NAG/номеров ходов). */
    static int countPlies(String body) {
        if (body == null || body.isBlank()) return 0;

        String s = COMMENT_BRACE.matcher(body).replaceAll(" ");
        s = COMMENT_SEMI.matcher(s).replaceAll(" ");
        s = NAG.matcher(s).replaceAll(" ");
        while (true) {
            String next = VARIATION.matcher(s).replaceAll(" ");
            if (next.equals(s)) break;
            s = next;
        }
        s = MOVE_NUMBER.matcher(s).replaceAll(" ");

        int plies = 0;
        for (String token : s.split("\\s+")) {
            if (token.isEmpty()) continue;
            if ("1-0".equals(token) || "0-1".equals(token) || "1/2-1/2".equals(token) || "*".equals(token)) {
                continue;
            }
            String t = SUFFIX.matcher(token).replaceAll("");
            if (t.isEmpty()) continue;
            char c = t.charAt(0);
            if ((c >= 'a' && c <= 'h') || c == 'K' || c == 'Q' || c == 'R' || c == 'B' || c == 'N' || c == 'O' || c == '0') {
                plies++;
            }
        }
        return plies;
    }
}
