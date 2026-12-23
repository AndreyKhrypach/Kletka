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

package Khrypach.Andrey.chess.kletka.pgn.index.search;

import Khrypach.Andrey.chess.kletka.pgn.index.binary.LightGameEntry;

import java.util.Comparator;
import java.util.function.ToIntFunction;

public final class SearchMatcher {

    private SearchMatcher() {}

    /** Полное соответствие партии критериям. deleted — всегда отсекается. */
    public static boolean matches(SearchCriteria c, LightGameEntry e) {
        if (c == null || e == null) return false;
        if (e.deleted()) return false;

        // result (2 слота = ИЛИ)
        String r1 = trimToNull(c.result1());
        String r2 = trimToNull(c.result2());
        if (r1 != null || r2 != null) {
            String res = e.result() == null ? "" : e.result().trim();
            boolean ok = (r1 != null && r1.equals(res)) || (r2 != null && r2.equals(res));
            if (!ok) return false;
        }

        // year
        if (c.yearFrom() != null || c.yearTo() != null) {
            Integer y = parseYear(e.year());
            if (!inRange(y, c.yearFrom(), c.yearTo())) return false;
        }

        // ECO (строковый диапазон)
        String ecoFrom = trimToNull(c.ecoFrom());
        String ecoTo = trimToNull(c.ecoTo());
        if (ecoFrom != null || ecoTo != null) {
            String eco = e.eco() == null ? "" : e.eco().trim();
            if (eco.isEmpty()) return false;
            if (ecoFrom != null && eco.compareToIgnoreCase(ecoFrom) < 0) return false;
            if (ecoTo != null && eco.compareToIgnoreCase(ecoTo) > 0) return false;
        }

        // moves
        if (c.movesFrom() != null || c.movesTo() != null) {
            int mv = e.moveCount();
            if (mv <= 0) return false;
            if (c.movesFrom() != null && mv < c.movesFrom()) return false;
            if (c.movesTo() != null && mv > c.movesTo()) return false;
        }

        // Elo: если «не учитывать цвет» — диапазоны применяются к любой стороне
        boolean eloFilter = c.whiteEloFrom() != null || c.whiteEloTo() != null
                || c.blackEloFrom() != null || c.blackEloTo() != null;
        if (eloFilter) {
            int w = LightGameEntry.parseElo(e.whiteElo());
            int b = LightGameEntry.parseElo(e.blackElo());

            boolean direct = eloInRange(w, c.whiteEloFrom(), c.whiteEloTo())
                    && eloInRange(b, c.blackEloFrom(), c.blackEloTo());

            boolean ok = direct;
            if (!ok && c.ignoreColours()) {
                ok = eloInRange(b, c.whiteEloFrom(), c.whiteEloTo())
                        && eloInRange(w, c.blackEloFrom(), c.blackEloTo());
            }
            if (!ok) return false;
        }

        // event / opening
        if (trimToNull(c.event()) != null && !containsCI(e.event(), c.event())) return false;
        if (trimToNull(c.opening()) != null && !containsCI(e.opening(), c.opening())) return false;

        // фамилии
        String wq = trimToNull(c.white());
        String bq = trimToNull(c.black());
        if (wq != null || bq != null) {
            if (c.ignoreColours()) {
                String q = (wq != null) ? wq : bq;
                if (!containsCI(e.white(), q) && !containsCI(e.black(), q)) return false;
            } else {
                if (wq != null && !containsCI(e.white(), wq)) return false;
                if (bq != null && !containsCI(e.black(), bq)) return false;
            }
        }

        return true;
    }

    /** Компаратор по критериям; «?»-Elo всегда в конец; tie-breaker — id. */
    public static Comparator<LightGameEntry> comparator(SearchCriteria c) {
        if (c == null || !c.hasSort()) {
            return Comparator.comparingInt(LightGameEntry::id);
        }

        Comparator<LightGameEntry> cmp;
        switch (c.sortGroup()) {
            case NAMES -> {
                Comparator<LightGameEntry> w = byString(LightGameEntry::white, c.whiteDir());
                Comparator<LightGameEntry> b = byString(LightGameEntry::black, c.blackDir());
                cmp = compose(w, b);
            }
            case ELO -> {
                Comparator<LightGameEntry> w = byInt(LightGameEntry::whiteEloValue, c.whiteDir());
                Comparator<LightGameEntry> b = byInt(LightGameEntry::blackEloValue, c.blackDir());
                cmp = compose(w, b);
            }
            case MOVES -> cmp = byInt(LightGameEntry::moveCount, c.movesDir());
            default -> cmp = null;
        }

        if (cmp == null) cmp = Comparator.comparingInt(LightGameEntry::id);
        return cmp.thenComparingInt(LightGameEntry::id);
    }

    // ==================== helpers ====================

    private static Comparator<LightGameEntry> compose(Comparator<LightGameEntry> a,
                                                      Comparator<LightGameEntry> b) {
        if (a != null && b != null) return a.thenComparing(b);
        return (a != null) ? a : b;
    }

    private static Comparator<LightGameEntry> byString(java.util.function.Function<LightGameEntry, String> f,
                                                       SearchCriteria.SortDir dir) {
        if (dir == null || dir == SearchCriteria.SortDir.NONE) return null;
        return (a, b) -> {
            String sa = f.apply(a);
            String sb = f.apply(b);
            boolean ea = sa == null || sa.isEmpty();
            boolean eb = sb == null || sb.isEmpty();
            if (ea || eb) {
                if (ea && eb) return 0;
                return ea ? 1 : -1;                       // пустые всегда в конец
            }
            int r = sa.compareToIgnoreCase(sb);
            return dir == SearchCriteria.SortDir.DESC ? -r : r;
        };
    }

    private static Comparator<LightGameEntry> byInt(ToIntFunction<LightGameEntry> f,
                                                    SearchCriteria.SortDir dir) {
        if (dir == null || dir == SearchCriteria.SortDir.NONE) return null;
        return (a, b) -> {
            int va = f.applyAsInt(a);
            int vb = f.applyAsInt(b);
            boolean ua = va <= 0;
            boolean ub = vb <= 0;
            if (ua || ub) {
                if (ua && ub) return 0;
                return ua ? 1 : -1;                       // "?"-Elo / нули всегда в конец
            }
            int r = Integer.compare(va, vb);
            return dir == SearchCriteria.SortDir.DESC ? -r : r;
        };
    }

    private static boolean eloInRange(int elo, Integer from, Integer to) {
        if (from == null && to == null) return true;
        if (elo <= 0) return false;                       // "?" не проходит
        if (from != null && elo < from) return false;
        if (to != null && elo > to) return false;
        return true;
    }

    private static boolean inRange(Integer v, Integer from, Integer to) {
        if (from == null && to == null) return true;
        if (v == null) return false;
        if (from != null && v < from) return false;
        if (to != null && v > to) return false;
        return true;
    }

    private static Integer parseYear(String year) {
        if (year == null) return null;
        String t = year.trim();
        if (t.isEmpty() || "????".equals(t)) return null;
        try { return Integer.parseInt(t); } catch (NumberFormatException e) { return null; }
    }

    private static boolean containsCI(String field, String query) {
        if (field == null || query == null) return false;
        String q = query.trim();
        if (q.isEmpty()) return true;
        return field.toLowerCase().contains(q.toLowerCase());
    }

    private static String trimToNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
