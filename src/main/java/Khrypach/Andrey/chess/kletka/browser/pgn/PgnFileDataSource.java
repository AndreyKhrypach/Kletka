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

package Khrypach.Andrey.chess.kletka.browser.pgn;

import Khrypach.Andrey.chess.kletka.browser.GameDataSource;
import Khrypach.Andrey.chess.kletka.database.model.GameData;
import Khrypach.Andrey.chess.kletka.database.parser.HeaderParser;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnFileEditor;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnIndexManager;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnRepacker;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.BinaryIndexReader;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.LazyPgnIndex;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.LightGameEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.model.GameIndexEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.model.IndexingProgress;
import Khrypach.Andrey.chess.kletka.pgn.index.operation.BatchOperationResult;
import Khrypach.Andrey.chess.kletka.pgn.index.operation.PgnBatchOperation;
import Khrypach.Andrey.chess.kletka.pgn.index.operation.PgnGameOperation;
import Khrypach.Andrey.chess.kletka.pgn.index.search.SearchCriteria;
import Khrypach.Andrey.chess.kletka.pgn.index.search.SearchMatcher;
import Khrypach.Andrey.chess.kletka.pgn.index.util.HashUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Источник данных поверх PGN-файла и его индекса .klt.
 * Вся логика .klt (LazyPgnIndex, PgnFileEditor, PgnBatchOperation, PgnGameOperation, PgnRepacker) — здесь.
 */
public class PgnFileDataSource implements GameDataSource {

    private static final Logger log = LoggerFactory.getLogger(PgnFileDataSource.class);

    private final Path pgnPath;
    private final PgnIndexManager indexManager = new PgnIndexManager();
    private final PgnRepacker repacker = new PgnRepacker();

    private LazyPgnIndex lazyIndex;
    /** Активные лёгкие записи (источник фильтра/сортировки). */
    private List<LightGameEntry> active = new ArrayList<>();

    private SearchCriteria cachedCriteria;
    private List<LightGameEntry> cachedResult = new ArrayList<>();

    public PgnFileDataSource(Path pgnPath) {
        this.pgnPath = pgnPath;
    }

    @Override
    public Path getSourcePath() {
        return pgnPath;
    }

    @Override
    public String getTitleTag() {
        return "[PGN]";
    }

    // ========== ЗАГРУЗКА / СБРОС ==========

    @Override
    public void reload() throws IOException {
        if (lazyIndex != null) {
            lazyIndex.close();
            lazyIndex = null;
        }
        lazyIndex = indexManager.loadLazyIndex(pgnPath);
        active = lazyIndex.getActiveLightEntries();
        cachedCriteria = null;
        cachedResult = new ArrayList<>();
    }

    private LazyPgnIndex index() throws IOException {
        if (lazyIndex == null) {
            reload();
        }
        return lazyIndex;
    }

    private void ensureLoaded() {
        try {
            index();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void close() {
        if (lazyIndex != null) {
            lazyIndex.close();
            lazyIndex = null;
        }
        active = new ArrayList<>();
        cachedCriteria = null;
        cachedResult = new ArrayList<>();
    }

    // ========== СЧЁТЧИКИ ==========

    @Override
    public int getGameCount() {
        if (lazyIndex != null) return lazyIndex.getGameCount();
        return headerValue(true);
    }

    @Override
    public int getActiveCount() {
        if (lazyIndex != null) return lazyIndex.getActiveCount();
        return headerValue(false);
    }

    private int headerValue(boolean entryCount) {
        try {
            var h = new BinaryIndexReader().readHeader(indexManager.getIndexPath(pgnPath));
            return entryCount ? h.entryCount() : h.activeCount();
        } catch (IOException e) {
            return 0;
        }
    }

    @Override
    public List<GameIndexEntry> getActiveGames() {
        ensureLoaded();
        List<GameIndexEntry> out = new ArrayList<>(active.size());
        for (LightGameEntry l : active) {
            out.add(fullEntry(l));
        }
        return out;
    }

    @Override
    public int getFormatVersion() {
        ensureLoaded();
        return lazyIndex.getVersion();
    }

    @Override
    public boolean needsRepack() {
        ensureLoaded();
        return lazyIndex.needsRepack();
    }

    @Override
    public double getGrowthRatio() {
        ensureLoaded();
        return lazyIndex.getGrowthRatio();
    }

    // ========== ВЫБОРКА ==========

    @Override
    public List<GameIndexEntry> query(SearchCriteria criteria, int offset, int limit) {
        List<LightGameEntry> result = results(criteria);
        if (offset < 0) offset = 0;
        if (offset >= result.size() || limit <= 0) return List.of();

        int end = Math.min(offset + limit, result.size());
        List<GameIndexEntry> page = new ArrayList<>(end - offset);
        for (int i = offset; i < end; i++) {
            page.add(fullEntry(result.get(i)));
        }
        return page;
    }

    @Override
    public int count(SearchCriteria criteria) {
        return results(criteria).size();
    }

    /**
     * Результат фильтра+сортировки кэшируется по критериям: пагинация не пересчитывает выборку.
     * Полный скан выполняется заново только при смене критериев или после reload().
     */
    private List<LightGameEntry> results(SearchCriteria criteria) {
        ensureLoaded();

        SearchCriteria c = (criteria == null) ? SearchCriteria.empty() : criteria;
        if (c.equals(cachedCriteria)) {
            return cachedResult;
        }

        List<LightGameEntry> result;
        if (!c.hasFilter()) {
            result = new ArrayList<>(active);
        } else {
            result = new ArrayList<>();
            for (LightGameEntry e : active) {
                if (SearchMatcher.matches(c, e)) {
                    result.add(e);
                }
            }
        }

        if (c.hasSort()) {
            result.sort(SearchMatcher.comparator(c));
        }

        cachedCriteria = c;
        cachedResult = result;
        return result;
    }

    @Override
    public SourceStats stats(int limit) {
        ensureLoaded();

        Map<String, Integer> eco = new HashMap<>();
        Map<String, Integer> openings = new HashMap<>();
        for (LightGameEntry e : active) {
            String ec = e.eco();
            if (ec != null && !ec.isEmpty() && !"?".equals(ec)) {
                eco.merge(ec, 1, Integer::sum);
            }
            String op = e.opening();
            if (op != null && !op.isEmpty() && !"?".equals(op)) {
                openings.merge(op, 1, Integer::sum);
            }
        }

        return new SourceStats(active.size(), top(eco, limit), top(openings, limit));
    }

    private static List<Map.Entry<String, Integer>> top(Map<String, Integer> map, int limit) {
        return map.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()))
                .limit(limit)
                .toList();
    }

    // ========== ЧТЕНИЕ ==========

    @Override
    public String readGame(GameIndexEntry entry) throws IOException {
        try (PgnFileEditor editor = new PgnFileEditor(pgnPath, lazyIndex)) {
            return editor.readGame(entry);
        }
    }

    @Override
    public List<String> readGames(List<GameIndexEntry> entries, Consumer<Integer> progress) throws IOException {
        List<String> out = new ArrayList<>(entries.size());
        try (PgnFileEditor editor = new PgnFileEditor(pgnPath, lazyIndex).batch()) {
            int done = 0;
            for (GameIndexEntry e : entries) {
                if (e != null && !e.isDeleted()) {
                    try {
                        String pgn = editor.readGame(e);
                        if (pgn != null && !pgn.isEmpty()) {
                            out.add(pgn);
                        }
                    } catch (Exception ex) {
                        log.warn("readGames: failed for id {}: {}", e.getId(), ex.getMessage());
                    }
                }
                done++;
                if (progress != null) progress.accept(done);
            }
        }
        return out;
    }

    // ========== УДАЛЕНИЕ ==========

    @Override
    public void deleteGame(GameIndexEntry entry) throws IOException {
        deleteGames(List.of(entry), null);
    }

    @Override
    public int deleteGames(List<GameIndexEntry> entries, Consumer<Integer> progress) throws IOException {
        if (entries == null || entries.isEmpty()) return 0;

        PgnBatchOperation op = new PgnBatchOperation(pgnPath, index());
        BatchOperationResult result = op.deleteGamesBatch(entries, progress);
        if (!result.isComplete()) {
            log.warn("deleteGames: {}/{} failed", result.failed(), result.totalRequested());
        }
        return result.successful();
    }

    // ========== ЗАПИСЬ ==========

    @Override
    public GameIndexEntry appendGame(String pgnContent) throws IOException {
        LazyPgnIndex idx = index();

        int newId = indexManager.nextId(pgnPath);

        GameIndexEntry entry;
        try (PgnFileEditor editor = new PgnFileEditor(pgnPath, null)) {
            entry = editor.appendGame(pgnContent, newId);
        }

        applyHeadersFromPgn(entry, pgnContent);
        indexManager.appendEntry(pgnPath, entry);

        notifyAppended(entry);
        return entry;
    }

    @Override
    public void notifyAppended(GameIndexEntry entry) {
        if (entry == null) return;
        if (lazyIndex != null) {
            lazyIndex.addEntry(entry);
            active.add(LightGameEntry.fromFull(entry));
        }
        cachedCriteria = null;
    }

    @Override
    public boolean supportsBookBuild() {
        return true;
    }

    @Override
    public GameIndexEntry duplicateGame(GameIndexEntry entry) throws IOException {
        PgnGameOperation op = new PgnGameOperation(pgnPath, index());
        PgnGameOperation.OperationResult result = op.duplicateGame(entry.getId());
        return result.newEntry();
    }

    @Override
    public boolean supportsHeaderEdit() {
        return true;
    }

    /** Правка заголовков в .klt-модели = удалить старую версию + дописать новую (как было в браузере). */
    @Override
    public GameIndexEntry updateGameHeaders(GameIndexEntry entry, GameData updated) throws IOException {
        PgnGameOperation op = new PgnGameOperation(pgnPath, index());
        op.deleteGame(entry.getId());
        PgnGameOperation.OperationResult add = op.addGame(updated.pgn());
        return add.newEntry();
    }

    @Override
    public boolean supportsPaste() {
        return true;
    }

    @Override
    public void pasteGames(List<String> pgnContents, Consumer<Integer> progress) throws IOException {
        if (pgnContents == null || pgnContents.isEmpty()) return;

        PgnBatchOperation op = new PgnBatchOperation(pgnPath, index());
        BatchOperationResult result = op.pasteGamesBatch(pgnContents, progress);
        if (!result.isComplete()) {
            log.warn("pasteGames: {}/{} failed", result.failed(), result.totalRequested());
        }
    }

    @Override
    public boolean supportsRepack() {
        return true;
    }

    @Override
    public void repack(Consumer<IndexingProgress> progress) throws IOException {
        repacker.repack(pgnPath, index(), progress);
    }

    // ========== ВСПОМОГАТЕЛЬНОЕ ==========
    /** Проекция light-записи; offset здесь — позиция в .klt, для чтения партии не годится. */
    private static GameIndexEntry toEntry(LightGameEntry l) {
        return GameIndexEntry.builder()
                .id(l.id())
                .offset(l.offset())
                .length(l.length())
                .deleted(l.deleted())
                .hash(l.hash())
                .white(l.white())
                .black(l.black())
                .eco(l.eco())
                .result(l.result())
                .year(l.year())
                .event(l.event())
                .site("")
                .opening(l.opening())
                .variation("")
                .plyCount(l.plyCount())
                .whiteElo(l.whiteElo())
                .blackElo(l.blackElo())
                .build();
    }

    /** Полная запись с реальными offset/length в .pgn (из .klt, с кэшем LazyPgnIndex). */
    private GameIndexEntry fullEntry(LightGameEntry light) {
        GameIndexEntry full = (lazyIndex != null) ? lazyIndex.getFullEntry(light.id()) : null;
        return full != null ? full : toEntry(light);
    }

    private static void applyHeadersFromPgn(GameIndexEntry entry, String pgnContent) {
        Map<String, String> h = HeaderParser.scanHeaders(pgnContent);
        entry.setWhite(h.getOrDefault("White", "?"));
        entry.setBlack(h.getOrDefault("Black", "?"));
        entry.setResult(h.getOrDefault("Result", "*"));
        entry.setEvent(h.getOrDefault("Event", "?"));
        entry.setSite(h.getOrDefault("Site", "?"));
        entry.setEco(h.getOrDefault("ECO", "?"));
        entry.setOpening(h.getOrDefault("Opening", "?"));
        entry.setVariation(h.getOrDefault("Variation", "?"));
        entry.setWhiteElo(LightGameEntry.normalizeElo(h.get("WhiteElo")));
        entry.setBlackElo(LightGameEntry.normalizeElo(h.get("BlackElo")));

        String date = h.get("Date");
        entry.setYear(date != null && date.length() >= 4 ? date.substring(0, 4) : "");

        String ply = h.get("PlyCount");
        int plyCount = 0;
        if (ply != null && !ply.isBlank() && !"?".equals(ply.trim())) {
            try {
                plyCount = Integer.parseInt(ply.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        entry.setPlyCount(plyCount);
        entry.setHash(HashUtils.hashString(pgnContent));
    }
}
