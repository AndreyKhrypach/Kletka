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

import Khrypach.Andrey.chess.kletka.database.model.GameData;
import Khrypach.Andrey.chess.kletka.pgn.index.model.GameIndexEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.model.IndexingProgress;
import Khrypach.Andrey.chess.kletka.pgn.index.search.SearchCriteria;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Абстракция источника партий для браузера: PGN-файл (.klt) или база .kbf (SQLite).
 * UI не знает, откуда данные.
 */
public interface GameDataSource extends AutoCloseable {

    // ========== МЕТАДАННЫЕ ==========

    Path getSourcePath();

    default String getDisplayName() {
        Path p = getSourcePath();
        return p == null ? "" : p.getFileName().toString();
    }

    /** Тег формата в заголовке окна: "[PGN]" / "[DB]". */
    default String getTitleTag() {
        return "[PGN]";
    }

    /** "[PGN] file.pgn" / "[DB] file.kbf" */
    default String getWindowTitle() {
        return getTitleTag() + " " + getDisplayName();
    }

    int getGameCount();

    int getActiveCount();

    /** Все активные записи. Для источников, не помещающихся в память, — не использовать. */
    List<GameIndexEntry> getActiveGames();

    /** Перечитать индекс/состояние источника (после внешних операций). */
    void reload() throws IOException;

    // ========== ЧТЕНИЕ / УДАЛЕНИЕ ==========

    String readGame(GameIndexEntry entry) throws IOException;

    /** Пакетное чтение; progress — количество обработанных партий. */
    List<String> readGames(List<GameIndexEntry> entries, Consumer<Integer> progress) throws IOException;

    void deleteGame(GameIndexEntry entry) throws IOException;

    /** Пакетное удаление; progress — процент 0..100. Возвращает число удалённых. */
    default int deleteGames(List<GameIndexEntry> entries, Consumer<Integer> progress) throws IOException {
        int total = entries == null ? 0 : entries.size();
        int done = 0;
        for (GameIndexEntry e : entries) {
            deleteGame(e);
            done++;
            if (progress != null && total > 0) {
                progress.accept(done * 100 / total);
            }
        }
        return done;
    }

    /** Уведомить источник о записи, дописанной в обход него (например BrowserController → .klt). */
    default void notifyAppended(GameIndexEntry entry) {
    }

    /** Можно ли собрать из выборки временную Polyglot-книгу (нужен .klt + PGN). */
    default boolean supportsBookBuild() {
        return false;
    }

    // ========== ЗАПИСЬ ==========

    /** Дописать партию в конец источника, вернуть её запись. */
    GameIndexEntry appendGame(String pgnContent) throws IOException;

    GameIndexEntry duplicateGame(GameIndexEntry entry) throws IOException;

    default boolean supportsHeaderEdit() {
        return false;
    }

    default GameIndexEntry updateGameHeaders(GameIndexEntry entry, GameData updated) throws IOException {
        throw new UnsupportedOperationException("Header edit is not supported: " + getClass().getSimpleName());
    }

    default boolean supportsPaste() {
        return false;
    }

    default void pasteGames(List<String> pgnContents, Consumer<Integer> progress) throws IOException {
        throw new UnsupportedOperationException("Paste is not supported: " + getClass().getSimpleName());
    }

    // ========== ВЫБОРКА ==========

    /** Страница выборки: фильтр + одна активная сортировка + пагинация. */
    List<GameIndexEntry> query(SearchCriteria criteria, int offset, int limit);

    /** Количество партий, прошедших фильтр (без пагинации). */
    int count(SearchCriteria criteria);

    /** Статистика по активным партиям («Информация о базе / статистика дебютов»). */
    SourceStats stats(int limit);

    record SourceStats(int total,
                       List<Map.Entry<String, Integer>> topEco,
                       List<Map.Entry<String, Integer>> topOpenings) {
    }

    // ========== ИНФОРМАЦИЯ О ФОРМАТЕ ==========

    default int getFormatVersion() {
        return 1;
    }

    default boolean needsRepack() {
        return false;
    }

    default double getGrowthRatio() {
        return 1.0;
    }

    default boolean supportsRepack() {
        return false;
    }

    default void repack(Consumer<IndexingProgress> progress) throws IOException {
        throw new UnsupportedOperationException("Repack is not supported: " + getClass().getSimpleName());
    }

    // ========== ЗАДЕЛ 2.1.0: ПОЗИЦИОННЫЙ ПОИСК ==========

    default boolean supportsPositionSearch() {
        return false;
    }

    default List<GameIndexEntry> findByPosition(PositionQuery query, int offset, int limit) {
        throw new UnsupportedOperationException("Position search is not supported: " + getClass().getSimpleName());
    }

    default int countByPosition(PositionQuery query) {
        throw new UnsupportedOperationException("Position search is not supported: " + getClass().getSimpleName());
    }

    @Override
    default void close() {
    }
}
