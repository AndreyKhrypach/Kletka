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

public record SearchCriteria(
        String white,
        String black,
        boolean ignoreColours,
        String event,
        String opening,
        String ecoFrom,
        String ecoTo,
        Integer yearFrom,
        Integer yearTo,
        Integer movesFrom,
        Integer movesTo,
        Integer whiteEloFrom,
        Integer whiteEloTo,
        Integer blackEloFrom,
        Integer blackEloTo,
        String result1,
        String result2,
        SortGroup sortGroup,
        SortDir whiteDir,
        SortDir blackDir,
        SortDir movesDir
) {
    public enum SortGroup { NONE, NAMES, ELO, MOVES }
    public enum SortDir { NONE, ASC, DESC }

    public static SearchCriteria empty() {
        return new SearchCriteria(
                null, null, false, null, null, null, null,
                null, null, null, null,
                null, null, null, null,
                null, null,
                SortGroup.NONE, SortDir.NONE, SortDir.NONE, SortDir.NONE);
    }

    public boolean hasFilter() {
        return notEmpty(white) || notEmpty(black)
                || notEmpty(event) || notEmpty(opening)
                || notEmpty(ecoFrom) || notEmpty(ecoTo)
                || yearFrom != null || yearTo != null
                || movesFrom != null || movesTo != null
                || whiteEloFrom != null || whiteEloTo != null
                || blackEloFrom != null || blackEloTo != null
                || notEmpty(result1) || notEmpty(result2);
    }

    public boolean hasSort() {
        return sortGroup != null && sortGroup != SortGroup.NONE;
    }

    private static boolean notEmpty(String s) {
        return s != null && !s.isBlank();
    }
}
