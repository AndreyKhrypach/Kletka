/*
 * Copyright (c) 2025 Andrey Khrypach
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package Khrypach.Andrey.chess.kletka.pgn.index.binary;

import Khrypach.Andrey.chess.kletka.pgn.index.model.GameIndexEntry;

/**
 * Лёгкая запись для быстрого отображения в таблице.
 * Содержит только поля, необходимые для отображения и поиска.
 *
 * @param offset Смещение в файле для загрузки полной записи
 * @param length Длина для загрузки полной записи
 */
public record LightGameEntry(int id, String white, String black, String result, String year, String event, String eco,
                             String opening, int plyCount, long offset, int length, boolean deleted, int hash,
                             String whiteElo, String blackElo) {

    public LightGameEntry(int id, String white, String black, String result,
                          String year, String event, String eco, String opening, int plyCount,
                          long offset, int length, boolean deleted, int hash, String whiteElo, String blackElo) {
        this.id = id;
        this.white = white != null ? white : "";
        this.black = black != null ? black : "";
        this.result = result != null ? result : "*";
        this.year = year != null ? year : "";
        this.event = event != null ? event : "";
        this.eco = eco != null ? eco : "";
        this.opening = opening != null ? opening : "";
        this.plyCount = Math.max(0, plyCount);
        this.offset = offset;
        this.length = length;
        this.deleted = deleted;
        this.hash = hash;
        this.whiteElo = normalizeElo(whiteElo);
        this.blackElo = normalizeElo(blackElo);
    }

    /**
     * Количество полных ходов (из полуходов plyCount)
     */
    public int moveCount() {
        return (plyCount + 1) / 2;
    }

    public static LightGameEntry fromFull(GameIndexEntry entry) {
        return new LightGameEntry(
                entry.getId(),
                entry.getWhite(),
                entry.getBlack(),
                entry.getResult(),
                entry.getYear(),
                entry.getEvent(),
                entry.getEco(),
                entry.getOpening(),
                entry.getPlyCount(),
                entry.getOffset(),
                entry.getLength(),
                entry.isDeleted(),
                entry.getHash(),
                LightGameEntry.normalizeElo(entry.getWhiteElo()),
                LightGameEntry.normalizeElo(entry.getBlackElo())
        );
    }

    public static String normalizeElo(String value) {
        if (value == null) return "?";
        String v = value.trim();
        return v.isEmpty() ? "?" : v;
    }

    /** Числовой рейтинг для сортировки: "?"/мусор → -1 (ниже всех реальных). */
    public int whiteEloValue() { return parseElo(whiteElo); }
    public int blackEloValue() { return parseElo(blackElo); }

    public static int parseElo(String elo) {
        if (elo == null) return -1;
        String v = elo.trim();
        if (v.isEmpty() || "?".equals(v) || "-".equals(v) || "0".equals(v)) return -1;
        try { return Integer.parseInt(v); } catch (NumberFormatException e) { return -1; }
    }

    /**
     * Проверяет, соответствует ли запись поисковому запросу
     */
    public boolean matches(String query) {
        if (query == null || query.isBlank()) return true;
        String lowerQuery = query.toLowerCase();
        return white.toLowerCase().contains(lowerQuery) ||
                black.toLowerCase().contains(lowerQuery) ||
                result.toLowerCase().contains(lowerQuery) ||
                year.toLowerCase().contains(lowerQuery) ||
                event.toLowerCase().contains(lowerQuery) ||
                eco.toLowerCase().contains(lowerQuery) ||
                opening.toLowerCase().contains(lowerQuery);
    }

    @Override
    public String toString() {
        return String.format("LightEntry{id=%d, %s vs %s, %s}", id, white, black, result);
    }
}