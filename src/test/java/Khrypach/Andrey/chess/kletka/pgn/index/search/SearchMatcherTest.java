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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.UnaryOperator;

import static Khrypach.Andrey.chess.kletka.pgn.index.search.SearchCriteria.SortDir.ASC;
import static Khrypach.Andrey.chess.kletka.pgn.index.search.SearchCriteria.SortDir.DESC;
import static Khrypach.Andrey.chess.kletka.pgn.index.search.SearchCriteria.SortGroup.ELO;
import static Khrypach.Andrey.chess.kletka.pgn.index.search.SearchCriteria.SortGroup.MOVES;
import static Khrypach.Andrey.chess.kletka.pgn.index.search.SearchCriteria.SortGroup.NAMES;
import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("SearchMatcher - Фильтрация и сортировка записей")
class SearchMatcherTest {

    // ============================================================
    // 1. matches()
    // ============================================================

    @Nested
    @DisplayName("matches() - Фильтрация")
    class MatchesTests {

        @Test
        @DisplayName("Должен возвращать false для null-критериев или null-записи")
        void shouldReturnFalseForNulls() {
            LightGameEntry e = entry(1, "A", "B", "1-0", "2024", "C44", 40, "2700", "2600");

            assertThat(SearchMatcher.matches(null, e)).isFalse();
            assertThat(SearchMatcher.matches(SearchCriteria.empty(), null)).isFalse();
        }

        @Test
        @DisplayName("Удалённая запись отсекается всегда")
        void shouldRejectDeletedEntry() {
            LightGameEntry deleted = new LightGameEntry(
                    1, "Carlsen", "Nakamura", "1-0", "2024", "WCC", "B52", "Sicilian",
                    40, 0L, 0, true, 0, "2830", "2780");

            assertThat(SearchMatcher.matches(SearchCriteria.empty(), deleted)).isFalse();
            assertThat(SearchMatcher.matches(crit(c -> c.white("Carlsen")), deleted)).isFalse();
        }

        @Test
        @DisplayName("Пустые критерии пропускают любую активную запись")
        void emptyCriteriaShouldAcceptActiveEntry() {
            LightGameEntry e = entry(1, "A", "B", "1-0", "2024", "C44", 40, "2700", "2600");

            assertThat(SearchMatcher.matches(SearchCriteria.empty(), e)).isTrue();
        }

        @Test
        @DisplayName("Результат: два слота объединяются по ИЛИ")
        void resultSlotsShouldBeOr() {
            LightGameEntry e = entry(1, "A", "B", "1-0", "2024", "C44", 40, "2700", "2600");

            assertThat(SearchMatcher.matches(crit(c -> c.result1("1-0")), e)).isTrue();
            assertThat(SearchMatcher.matches(crit(c -> c.result2("1-0")), e)).isTrue();
            assertThat(SearchMatcher.matches(crit(c -> c.result1("0-1").result2("1-0")), e)).isTrue();
            assertThat(SearchMatcher.matches(crit(c -> c.result1("0-1")), e)).isFalse();
        }

        @Test
        @DisplayName("Год: диапазон и нераспознанный год")
        void yearFilter() {
            LightGameEntry e = entry(1, "A", "B", "1-0", "2024", "C44", 40, "2700", "2600");
            LightGameEntry unknown = entry(2, "A", "B", "1-0", "????", "C44", 40, "2700", "2600");

            assertThat(SearchMatcher.matches(crit(c -> c.yearFrom(2020).yearTo(2024)), e)).isTrue();
            assertThat(SearchMatcher.matches(crit(c -> c.yearFrom(2025)), e)).isFalse();
            assertThat(SearchMatcher.matches(crit(c -> c.yearTo(2020)), e)).isFalse();
            assertThat(SearchMatcher.matches(crit(c -> c.yearFrom(1900)), unknown)).isFalse();
            assertThat(SearchMatcher.matches(SearchCriteria.empty(), unknown)).isTrue();
        }

        @Test
        @DisplayName("ECO: строковый диапазон, регистронезависимо")
        void ecoFilter() {
            LightGameEntry e = entry(1, "A", "B", "1-0", "2024", "C44", 40, "2700", "2600");
            LightGameEntry noEco = entry(2, "A", "B", "1-0", "2024", "", 40, "2700", "2600");

            assertThat(SearchMatcher.matches(crit(c -> c.ecoFrom("C00").ecoTo("C99")), e)).isTrue();
            assertThat(SearchMatcher.matches(crit(c -> c.ecoFrom("c44").ecoTo("c44")), e)).isTrue();
            assertThat(SearchMatcher.matches(crit(c -> c.ecoTo("C43")), e)).isFalse();
            assertThat(SearchMatcher.matches(crit(c -> c.ecoFrom("A00")), noEco)).isFalse();
        }

        @Test
        @DisplayName("Ходы: диапазон по moveCount, нулевые не проходят фильтр")
        void movesFilter() {
            LightGameEntry e = entry(1, "A", "B", "1-0", "2024", "C44", 40, "2700", "2600"); // 20 ходов
            LightGameEntry noMoves = entry(2, "A", "B", "1-0", "2024", "C44", 0, "2700", "2600");

            assertThat(SearchMatcher.matches(crit(c -> c.movesFrom(20).movesTo(20)), e)).isTrue();
            assertThat(SearchMatcher.matches(crit(c -> c.movesFrom(21)), e)).isFalse();
            assertThat(SearchMatcher.matches(crit(c -> c.movesFrom(1)), noMoves)).isFalse();
        }

        @Test
        @DisplayName("Elo: прямая проверка и перестановка при ignoreColours")
        void eloFilter() {
            LightGameEntry e = entry(1, "A", "B", "1-0", "2024", "C44", 40, "2700", "2600");
            LightGameEntry unknownElo = entry(2, "A", "B", "1-0", "2024", "C44", 40, null, null);

            assertThat(SearchMatcher.matches(crit(c -> c.wEloFrom(2700).wEloTo(2700)), e)).isTrue();
            assertThat(SearchMatcher.matches(crit(c -> c.wEloFrom(2800)), e)).isFalse();

            // без ignoreColours 2600 в слоте white не совпадает с белым (2700)
            assertThat(SearchMatcher.matches(crit(c -> c.wEloFrom(2600).wEloTo(2600)), e)).isFalse();
            // с ignoreColours — совпадает по чёрным
            assertThat(SearchMatcher.matches(
                    crit(c -> c.ignoreColours(true).wEloFrom(2600).wEloTo(2600)), e)).isTrue();

            // "?" не проходит фильтр по Elo
            assertThat(SearchMatcher.matches(crit(c -> c.wEloFrom(1000)), unknownElo)).isFalse();
        }


        @Test
        @DisplayName("Elo: фильтр по рейтингу чёрных и перестановка при ignoreColours")
        void blackEloFilter() {
            LightGameEntry e = entry(1, "A", "B", "1-0", "2024", "C44", 40, "2700", "2600");

            assertThat(SearchMatcher.matches(
                    crit(c -> c.bEloFrom(2600).bEloTo(2600)), e)).isTrue();
            assertThat(SearchMatcher.matches(crit(c -> c.bEloFrom(2700)), e)).isFalse();

            // без ignoreColours белый рейтинг в слот black не подходит
            assertThat(SearchMatcher.matches(
                    crit(c -> c.bEloFrom(2700).bEloTo(2700)), e)).isFalse();
            // с ignoreColours — совпадает по белым
            assertThat(SearchMatcher.matches(
                    crit(c -> c.ignoreColours(true).bEloFrom(2700).bEloTo(2700)), e)).isTrue();

            // оба слота заданы: белый обязан попасть в 2700, чёрный — в 2600
            assertThat(SearchMatcher.matches(
                    crit(c -> c.wEloFrom(2700).wEloTo(2700).bEloFrom(2600).bEloTo(2600)), e)).isTrue();
            assertThat(SearchMatcher.matches(
                    crit(c -> c.wEloFrom(2600).wEloTo(2600).bEloFrom(2700).bEloTo(2700)), e)).isFalse();
        }

        @Test
        @DisplayName("Турнир и дебют: поиск подстроки без учёта регистра")
        void eventAndOpeningFilter() {
            LightGameEntry e = new LightGameEntry(1, "Carlsen", "Nakamura", "1-0", "2024",
                    "WCC 2024", "B52", "Sicilian Defense Najdorf",
                    40, 0L, 0, false, 0, "2830", "2780");

            assertThat(SearchMatcher.matches(crit(c -> c.event("wcc")), e)).isTrue();
            assertThat(SearchMatcher.matches(crit(c -> c.event("Moscow")), e)).isFalse();
            assertThat(SearchMatcher.matches(crit(c -> c.opening("najdorf")), e)).isTrue();
            assertThat(SearchMatcher.matches(crit(c -> c.opening("Ruy Lopez")), e)).isFalse();
        }

        @Test
        @DisplayName("Фамилии: слоты white/black и ignoreColours")
        void namesFilter() {
            LightGameEntry e = entry(1, "Carlsen", "Nakamura", "1-0", "2024", "C44", 40, "2700", "2600");

            assertThat(SearchMatcher.matches(crit(c -> c.white("carl")), e)).isTrue();
            assertThat(SearchMatcher.matches(crit(c -> c.black("naka")), e)).isTrue();
            assertThat(SearchMatcher.matches(crit(c -> c.white("Nakamura")), e)).isFalse();

            assertThat(SearchMatcher.matches(crit(c -> c.ignoreColours(true).white("Nakamura")), e)).isTrue();
            assertThat(SearchMatcher.matches(crit(c -> c.ignoreColours(true).black("Carlsen")), e)).isTrue();
            assertThat(SearchMatcher.matches(crit(c -> c.ignoreColours(true).white("Kasparov")), e)).isFalse();
        }

        @Test
        @DisplayName("Несколько фильтров объединяются по И")
        void filtersShouldBeAndCombined() {
            LightGameEntry e = entry(1, "Carlsen", "Nakamura", "1-0", "2024", "C44", 40, "2700", "2600");

            assertThat(SearchMatcher.matches(
                    crit(c -> c.white("Carl").event("Event").yearFrom(2024).yearTo(2024)), e)).isTrue();
            assertThat(SearchMatcher.matches(
                    crit(c -> c.white("Carl").event("Moscow")), e)).isFalse();
        }

        @Test
        @DisplayName("Пробельные запросы игнорируются")
        void blankQueriesAreIgnored() {
            LightGameEntry e = entry(1, "A", "B", "1-0", "2024", "C44", 40, "2700", "2600");

            assertThat(SearchMatcher.matches(crit(c -> c.white("   ").event("\t")), e)).isTrue();
        }
    }

    // ============================================================
    // 2. comparator()
    // ============================================================

    @Nested
    @DisplayName("comparator() - Сортировка")
    class ComparatorTests {

        @Test
        @DisplayName("Без критериев сортирует по id")
        void withoutCriteriaShouldSortById() {
            LightGameEntry e3 = entry(3, "C", "X", "1-0", "2024", "A00", 40, "?", "?");
            LightGameEntry e1 = entry(1, "A", "X", "1-0", "2024", "A00", 40, "?", "?");
            LightGameEntry e2 = entry(2, "B", "X", "1-0", "2024", "A00", 40, "?", "?");

            assertThat(sortBy(SearchMatcher.comparator(null), e3, e1, e2))
                    .extracting(LightGameEntry::id).containsExactly(1, 2, 3);
            assertThat(sortBy(SearchMatcher.comparator(SearchCriteria.empty()), e3, e1, e2))
                    .extracting(LightGameEntry::id).containsExactly(1, 2, 3);
        }

        @Test
        @DisplayName("NAMES: пустая фамилия всегда в конце (ASC и DESC)")
        void namesSortEmptyLast() {
            LightGameEntry aronian = entry(1, "Aronian", "X", "1-0", "2024", "A00", 40, "?", "?");
            LightGameEntry carlsen = entry(2, "Carlsen", "X", "1-0", "2024", "A00", 40, "?", "?");
            LightGameEntry empty = entry(3, "", "X", "1-0", "2024", "A00", 40, "?", "?");

            assertThat(sortBy(SearchMatcher.comparator(crit(c -> c.group(NAMES).wDir(ASC))),
                    carlsen, empty, aronian))
                    .extracting(LightGameEntry::id).containsExactly(1, 2, 3);

            assertThat(sortBy(SearchMatcher.comparator(crit(c -> c.group(NAMES).wDir(DESC))),
                    aronian, empty, carlsen))
                    .extracting(LightGameEntry::id).containsExactly(2, 1, 3);
        }

        @Test
        @DisplayName("NAMES: второй уровень — фамилия чёрных")
        void namesSortByBlackAsSecondary() {
            LightGameEntry alpha = entry(10, "Carlsen", "Alpha", "1-0", "2024", "A00", 40, "?", "?");
            LightGameEntry zeta = entry(11, "Carlsen", "Zeta", "1-0", "2024", "A00", 40, "?", "?");

            assertThat(sortBy(SearchMatcher.comparator(
                    crit(c -> c.group(NAMES).wDir(ASC).bDir(ASC))), zeta, alpha))
                    .extracting(LightGameEntry::id).containsExactly(10, 11);
        }

        @Test
        @DisplayName("ELO: \"?\" всегда в конце, независимо от направления")
        void eloSortUnknownLast() {
            LightGameEntry e1 = entry(1, "A", "B", "1-0", "2024", "A00", 40, "2700", "?");
            LightGameEntry e2 = entry(2, "A", "B", "1-0", "2024", "A00", 40, "2850", "?");
            LightGameEntry e3 = entry(3, "A", "B", "1-0", "2024", "A00", 40, null, null);

            assertThat(sortBy(SearchMatcher.comparator(crit(c -> c.group(ELO).wDir(ASC))), e2, e3, e1))
                    .extracting(LightGameEntry::id).containsExactly(1, 2, 3);
            assertThat(sortBy(SearchMatcher.comparator(crit(c -> c.group(ELO).wDir(DESC))), e1, e3, e2))
                    .extracting(LightGameEntry::id).containsExactly(2, 1, 3);
        }

        @Test
        @DisplayName("MOVES: нулевые ходы в конце")
        void movesSortZeroLast() {
            LightGameEntry m1 = entry(1, "A", "B", "1-0", "2024", "A00", 40, "?", "?"); // 20
            LightGameEntry m2 = entry(2, "A", "B", "1-0", "2024", "A00", 60, "?", "?"); // 30
            LightGameEntry m3 = entry(3, "A", "B", "1-0", "2024", "A00", 0, "?", "?");  // 0

            assertThat(sortBy(SearchMatcher.comparator(crit(c -> c.group(MOVES).movesDir(ASC))), m2, m3, m1))
                    .extracting(LightGameEntry::id).containsExactly(1, 2, 3);
            assertThat(sortBy(SearchMatcher.comparator(crit(c -> c.group(MOVES).movesDir(DESC))), m1, m3, m2))
                    .extracting(LightGameEntry::id).containsExactly(2, 1, 3);
        }

        @Test
        @DisplayName("При равенстве ключей порядок определяется по id")
        void tieBreakerShouldBeId() {
            LightGameEntry t1 = entry(5, "Same", "B", "1-0", "2024", "A00", 40, "?", "?");
            LightGameEntry t2 = entry(2, "Same", "B", "1-0", "2024", "A00", 40, "?", "?");

            assertThat(sortBy(SearchMatcher.comparator(crit(c -> c.group(NAMES).wDir(ASC))), t1, t2))
                    .extracting(LightGameEntry::id).containsExactly(2, 5);
        }

        @Test
        @DisplayName("GROUP задан, направления NONE — сортировка по id")
        void noneDirectionsFallBackToId() {
            LightGameEntry e2 = entry(2, "B", "X", "1-0", "2024", "A00", 40, "?", "?");
            LightGameEntry e1 = entry(1, "A", "X", "1-0", "2024", "A00", 40, "?", "?");

            assertThat(sortBy(SearchMatcher.comparator(crit(c -> c.group(NAMES))), e2, e1))
                    .extracting(LightGameEntry::id).containsExactly(1, 2);
        }
    }

    // ============================================================
    // ХЕЛПЕРЫ
    // ============================================================
    @SuppressWarnings("SameParameterValue")
    private static LightGameEntry entry(int id, String white, String black, String result, String year,
                                        String eco, int plyCount, String whiteElo, String blackElo) {
        return new LightGameEntry(id, white, black, result, year, "Event", eco, "Opening",
                plyCount, 0L, 0, false, 0, whiteElo, blackElo);
    }

    private static List<LightGameEntry> sortBy(Comparator<LightGameEntry> cmp, LightGameEntry... entries) {
        List<LightGameEntry> list = new ArrayList<>(List.of(entries));
        list.sort(cmp);
        return list;
    }

    private static SearchCriteria crit(UnaryOperator<C> cfg) {
        C c = cfg.apply(new C());
        return new SearchCriteria(
                c.white, c.black, c.ignoreColours, c.event, c.opening, c.ecoFrom, c.ecoTo,
                c.yearFrom, c.yearTo, c.movesFrom, c.movesTo,
                c.wEloFrom, c.wEloTo, c.bEloFrom, c.bEloTo,
                c.result1, c.result2,
                c.group, c.wDir, c.bDir, c.movesDir);
    }

    @SuppressWarnings("SameParameterValue")
    private static final class C {
        String white, black, event, opening, ecoFrom, ecoTo, result1, result2;
        boolean ignoreColours;
        Integer yearFrom, yearTo, movesFrom, movesTo;
        Integer wEloFrom, wEloTo, bEloFrom, bEloTo;
        SearchCriteria.SortGroup group = SearchCriteria.SortGroup.NONE;
        SearchCriteria.SortDir wDir = SearchCriteria.SortDir.NONE;
        SearchCriteria.SortDir bDir = SearchCriteria.SortDir.NONE;
        SearchCriteria.SortDir movesDir = SearchCriteria.SortDir.NONE;

        C white(String v) { white = v; return this; }
        C black(String v) { black = v; return this; }
        C ignoreColours(boolean v) { ignoreColours = v; return this; }
        C event(String v) { event = v; return this; }
        C opening(String v) { opening = v; return this; }
        C ecoFrom(String v) { ecoFrom = v; return this; }
        C ecoTo(String v) { ecoTo = v; return this; }
        C yearFrom(Integer v) { yearFrom = v; return this; }
        C yearTo(Integer v) { yearTo = v; return this; }
        C movesFrom(Integer v) { movesFrom = v; return this; }
        C movesTo(Integer v) { movesTo = v; return this; }
        C wEloFrom(Integer v) { wEloFrom = v; return this; }
        C wEloTo(Integer v) { wEloTo = v; return this; }
        C bEloFrom(Integer v) { bEloFrom = v; return this; }
        C bEloTo(Integer v) { bEloTo = v; return this; }
        C result1(String v) { result1 = v; return this; }
        C result2(String v) { result2 = v; return this; }
        C group(SearchCriteria.SortGroup v) { group = v; return this; }
        C wDir(SearchCriteria.SortDir v) { wDir = v; return this; }
        C bDir(SearchCriteria.SortDir v) { bDir = v; return this; }
        C movesDir(SearchCriteria.SortDir v) { movesDir = v; return this; }
    }
}