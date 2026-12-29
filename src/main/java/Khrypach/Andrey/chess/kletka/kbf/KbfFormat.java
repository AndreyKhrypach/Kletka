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

import java.nio.file.Path;
import java.util.Locale;

/** Константы формата .kbf (Kletka Base Format). */
public final class KbfFormat {

    private KbfFormat() {
    }

    public static final String EXTENSION = ".kbf";

    /** PRAGMA application_id = "KBF1" */
    public static final int APPLICATION_ID = 0x4B424631;

    /** Версия схемы (PRAGMA user_version): набор таблиц/колонок. Индексы — производная. */
    public static final int USER_VERSION = 1;

    /** Версия формата данных (kbf_meta.format_version). */
    public static final String FORMAT_VERSION_1_0 = "1.0";        // тело партии в moves_text
    public static final String FORMAT_VERSION_1_1 = "1.1";        // moves_blob + notes_blob
    public static final String FORMAT_VERSION_1_1_1 = "1.1.1";    // + partial-индексы сортировки
    public static final String FORMAT_VERSION = FORMAT_VERSION_1_1_1;

    /** Версии хеш-функций (задел 2.1.0). */
    public static final int ZOBRIST_VERSION = 1;
    public static final int PAWN_HASH_VERSION = 1;

    // ========== КОДЫ РЕЗУЛЬТАТА ==========
    public static final int RESULT_UNKNOWN = 0;
    public static final int RESULT_WHITE_WIN = 1;
    public static final int RESULT_BLACK_WIN = 2;
    public static final int RESULT_DRAW = 3;

    public static int encodeResult(String result) {
        if (result == null) return RESULT_UNKNOWN;
        return switch (result.trim()) {
            case "1-0" -> RESULT_WHITE_WIN;
            case "0-1" -> RESULT_BLACK_WIN;
            case "1/2-1/2", "½-½" -> RESULT_DRAW;
            default -> RESULT_UNKNOWN;
        };
    }

    public static String decodeResult(int code) {
        return switch (code) {
            case RESULT_WHITE_WIN -> "1-0";
            case RESULT_BLACK_WIN -> "0-1";
            case RESULT_DRAW -> "1/2-1/2";
            default -> "*";
        };
    }

    public static boolean isKbfPath(Path path) {
        return path != null && path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(EXTENSION);
    }

    /**
     * Сравнение версий формата по числовым сегментам: "1.1.1" < "1.2" < "2.0".
     * Отсутствующие сегменты считаются нулём, поэтому "1.2" == "1.2.0".
     */
    public static int compareFormatVersion(String a, String b) {
        String[] pa = splitVersion(a);
        String[] pb = splitVersion(b);
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int va = i < pa.length ? parseIntSafe(pa[i]) : 0;
            int vb = i < pb.length ? parseIntSafe(pb[i]) : 0;
            if (va != vb) return Integer.compare(va, vb);
        }
        return 0;
    }

    /** Файл создан более новым форматом, чем поддерживаем? */
    public static boolean isNewerFormatVersion(String value) {
        return value != null && !value.isBlank() && compareFormatVersion(value, FORMAT_VERSION) > 0;
    }

    private static String[] splitVersion(String v) {
        return (v == null || v.isBlank()) ? new String[0] : v.trim().split("\\.");
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
