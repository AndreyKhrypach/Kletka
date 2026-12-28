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

package Khrypach.Andrey.chess.kletka.browser;

/**
 * Позиционный запрос (задел 2.1.0, в 2.0.0 не выполняется).
 * positionHash — Polyglot key (ZobristHasher), pawnHash — только пешки.
 */
public record PositionQuery(
        long positionHash,
        Long pawnHash,
        Integer materialSig,
        Integer minPly,
        Integer maxPly,
        Integer whiteEloFrom,
        Integer whiteEloTo,
        Integer blackEloFrom,
        Integer blackEloTo,
        Integer yearFrom,
        Integer yearTo
) {
    public static PositionQuery of(long positionHash) {
        return new PositionQuery(positionHash, null, null, null, null,
                null, null, null, null, null, null);
    }

    public static PositionQuery ofPawns(long pawnHash) {
        return new PositionQuery(0L, pawnHash, null, null, null,
                null, null, null, null, null, null);
    }
}