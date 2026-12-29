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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("SearchCriteria - Критерии поиска")
class SearchCriteriaTest {

    @Test
    @DisplayName("empty() не должен содержать ни фильтра, ни сортировки")
    void emptyShouldHaveNoFilterAndNoSort() {
        SearchCriteria c = SearchCriteria.empty();

        assertThat(c.hasFilter()).isFalse();
        assertThat(c.hasSort()).isFalse();
        assertThat(c.ignoreColours()).isFalse();
        assertThat(c.sortGroup()).isEqualTo(SearchCriteria.SortGroup.NONE);
        assertThat(c.white()).isNull();
        assertThat(c.yearFrom()).isNull();
        assertThat(c.whiteEloFrom()).isNull();
        assertThat(c.result1()).isNull();
    }

    @Test
    @DisplayName("hasFilter() должен реагировать на каждое поле фильтра")
    void hasFilterShouldDetectEverySingleFilterField() {
        assertThat(filter(f -> f.white("Carlsen")).hasFilter()).isTrue();
        assertThat(filter(f -> f.black("Nakamura")).hasFilter()).isTrue();
        assertThat(filter(f -> f.event("WCC")).hasFilter()).isTrue();
        assertThat(filter(f -> f.opening("Sicilian")).hasFilter()).isTrue();
        assertThat(filter(f -> f.ecoFrom("A00")).hasFilter()).isTrue();
        assertThat(filter(f -> f.ecoTo("E99")).hasFilter()).isTrue();
        assertThat(filter(f -> f.yearFrom(2000)).hasFilter()).isTrue();
        assertThat(filter(f -> f.yearTo(2024)).hasFilter()).isTrue();
        assertThat(filter(f -> f.movesFrom(10)).hasFilter()).isTrue();
        assertThat(filter(f -> f.movesTo(40)).hasFilter()).isTrue();
        assertThat(filter(f -> f.whiteEloFrom(2500)).hasFilter()).isTrue();
        assertThat(filter(f -> f.whiteEloTo(2800)).hasFilter()).isTrue();
        assertThat(filter(f -> f.blackEloFrom(2500)).hasFilter()).isTrue();
        assertThat(filter(f -> f.blackEloTo(2800)).hasFilter()).isTrue();
        assertThat(filter(f -> f.result1("1-0")).hasFilter()).isTrue();
        assertThat(filter(f -> f.result2("1/2-1/2")).hasFilter()).isTrue();
    }

    @Test
    @DisplayName("hasFilter() должен игнорировать пустые и пробельные строки")
    void hasFilterShouldIgnoreBlankStrings() {
        assertThat(filter(f -> f.white("")).hasFilter()).isFalse();
        assertThat(filter(f -> f.black("   ")).hasFilter()).isFalse();
        assertThat(filter(f -> f.event("\t")).hasFilter()).isFalse();
    }

    @Test
    @DisplayName("ignoreColours сам по себе не является фильтром")
    void ignoreColoursAloneIsNotAFilter() {
        SearchCriteria c = new SearchCriteria(
                null, null, true, null, null, null, null,
                null, null, null, null,
                null, null, null, null,
                null, null,
                SearchCriteria.SortGroup.NONE,
                SearchCriteria.SortDir.NONE, SearchCriteria.SortDir.NONE, SearchCriteria.SortDir.NONE);

        assertThat(c.hasFilter()).isFalse();
        assertThat(c.hasSort()).isFalse();
    }

    @Test
    @DisplayName("hasSort() зависит только от sortGroup")
    void hasSortShouldDependOnSortGroupOnly() {
        assertThat(withSort(SearchCriteria.SortGroup.NONE)).isFalse();
        assertThat(withSort(SearchCriteria.SortGroup.NAMES)).isTrue();
        assertThat(withSort(SearchCriteria.SortGroup.ELO)).isTrue();
        assertThat(withSort(SearchCriteria.SortGroup.MOVES)).isTrue();
        assertThat(withSort(null)).isFalse();
    }

    @Test
    @DisplayName("hasSort() == false если направления заданы, а группа NONE")
    void directionsWithoutGroupAreNotSort() {
        SearchCriteria c = new SearchCriteria(
                null, null, false, null, null, null, null,
                null, null, null, null,
                null, null, null, null,
                null, null,
                SearchCriteria.SortGroup.NONE,
                SearchCriteria.SortDir.ASC, SearchCriteria.SortDir.DESC, SearchCriteria.SortDir.ASC);

        assertThat(c.hasSort()).isFalse();
    }

    @Test
    @DisplayName("Фильтр и сортировка независимы")
    void filterAndSortAreIndependent() {
        SearchCriteria c = new SearchCriteria(
                "Carlsen", null, false, null, null, null, null,
                null, null, null, null,
                null, null, null, null,
                null, null,
                SearchCriteria.SortGroup.ELO,
                SearchCriteria.SortDir.DESC, SearchCriteria.SortDir.DESC, SearchCriteria.SortDir.NONE);

        assertThat(c.hasFilter()).isTrue();
        assertThat(c.hasSort()).isTrue();
    }

    @Test
    @DisplayName("hasFilter() при комбинации нескольких полей")
    void hasFilterShouldSupportChaining() {
        SearchCriteria c = filter(f -> f.white("Carlsen").black("Nakamura").yearFrom(2020).yearTo(2024));

        assertThat(c.white()).isEqualTo("Carlsen");
        assertThat(c.black()).isEqualTo("Nakamura");
        assertThat(c.yearFrom()).isEqualTo(2020);
        assertThat(c.yearTo()).isEqualTo(2024);
        assertThat(c.hasFilter()).isTrue();
    }

    // ============================================================
    // ХЕЛПЕРЫ (record без билдера — собираем канонический конструктор)
    // ============================================================

    private static SearchCriteria filter(UnaryOperator<FilterFields> config) {
        FilterFields f = config.apply(new FilterFields());
        return new SearchCriteria(
                f.white, f.black, false, f.event, f.opening, f.ecoFrom, f.ecoTo,
                f.yearFrom, f.yearTo, f.movesFrom, f.movesTo,
                f.whiteEloFrom, f.whiteEloTo, f.blackEloFrom, f.blackEloTo,
                f.result1, f.result2,
                SearchCriteria.SortGroup.NONE,
                SearchCriteria.SortDir.NONE, SearchCriteria.SortDir.NONE, SearchCriteria.SortDir.NONE);
    }

    private static boolean withSort(SearchCriteria.SortGroup group) {
        return new SearchCriteria(
                null, null, false, null, null, null, null,
                null, null, null, null,
                null, null, null, null,
                null, null,
                group,
                SearchCriteria.SortDir.NONE, SearchCriteria.SortDir.NONE, SearchCriteria.SortDir.NONE)
                .hasSort();
    }

    @SuppressWarnings("SameParameterValue")
    private static final class FilterFields {
        String white, black, event, opening, ecoFrom, ecoTo, result1, result2;
        Integer yearFrom, yearTo, movesFrom, movesTo;
        Integer whiteEloFrom, whiteEloTo, blackEloFrom, blackEloTo;

        FilterFields white(String v) { white = v; return this; }
        FilterFields black(String v) { black = v; return this; }
        FilterFields event(String v) { event = v; return this; }
        FilterFields opening(String v) { opening = v; return this; }
        FilterFields ecoFrom(String v) { ecoFrom = v; return this; }
        FilterFields ecoTo(String v) { ecoTo = v; return this; }
        FilterFields yearFrom(Integer v) { yearFrom = v; return this; }
        FilterFields yearTo(Integer v) { yearTo = v; return this; }
        FilterFields movesFrom(Integer v) { movesFrom = v; return this; }
        FilterFields movesTo(Integer v) { movesTo = v; return this; }
        FilterFields whiteEloFrom(Integer v) { whiteEloFrom = v; return this; }
        FilterFields whiteEloTo(Integer v) { whiteEloTo = v; return this; }
        FilterFields blackEloFrom(Integer v) { blackEloFrom = v; return this; }
        FilterFields blackEloTo(Integer v) { blackEloTo = v; return this; }
        FilterFields result1(String v) { result1 = v; return this; }
        FilterFields result2(String v) { result2 = v; return this; }
    }
}