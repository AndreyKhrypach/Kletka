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
 *
 */

package Khrypach.Andrey.chess.kletka.gui.book;

import Khrypach.Andrey.chess.kletka.browser.GameDataSource;
import Khrypach.Andrey.chess.kletka.browser.pgn.PgnFileDataSource;
import Khrypach.Andrey.chess.kletka.gui.book.enums.Outcome;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageManager;
import Khrypach.Andrey.chess.kletka.gui.settings.AppPreferences;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnFileEditor;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnIndexManager;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.BinaryIndexReader;
import Khrypach.Andrey.chess.kletka.pgn.index.model.GameIndexEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.manager.PgnBrowserManager;
import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.move.Move;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BiConsumer;

import static Khrypach.Andrey.chess.kletka.gui.book.PgnToBookConverter.moveToUci;

/**
 * Собирает временную Polyglot-книгу только из выбранных партий PGN-файла.
 * <p>
 * Использует существующий {@link PgnToBookConverter} для накопления статистики
 * и {@link PolyglotBookWriter} для записи.
 * <p>
 * Временный файл называется {@code <base>.MultiGames} (без .bin) и создаётся
 * в папке {@code bases} Kletka — чтобы антивирус не реагировал на расширение .bin.
 */
public final class MultiGameBookBuilder {

    private static final Logger log = LoggerFactory.getLogger(MultiGameBookBuilder.class);
    private static final LanguageManager lang = LanguageManager.getInstance();

    private static final int RESULT_SKIPPED = 0;
    private static final int RESULT_PROCESSED = 1;
    private static final int RESULT_TRUNCATED = 2;

    private MultiGameBookBuilder() {}

    public record BuildResult(
            int gamesRequested,
            int gamesProcessed,
            int gamesSkipped,
            int truncatedByRepetition,   // ← новое
            int entriesWritten,
            long elapsedMs
    ) {
        public boolean isEmpty() {
            return entriesWritten == 0;
        }
    }

    /**
     * Универсальная точка входа: строит книгу из выбранных партий источника.
     * PGN-файл — как раньше (по id через .klt-индекс); .kbf и прочее — через readGame.
     */
    public static BuildResult buildForSource(GameDataSource source,
                                             Collection<GameIndexEntry> selected,
                                             Path outputBook,
                                             PgnToBookConverter.BuildOptions options,
                                             BiConsumer<Double, String> progressCb) throws IOException {
        if (source == null) {
            throw new IllegalArgumentException("No data source");
        }
        if (selected == null || selected.isEmpty()) {
            throw new IllegalArgumentException("No games selected");
        }
        if (selected.size() > PgnBrowserManager.MAX_MULTI_GAME_LOAD) {
            throw new IllegalArgumentException(
                    "Too many games: " + selected.size()
                            + " (max " + PgnBrowserManager.MAX_MULTI_GAME_LOAD + ")");
        }

        if (source instanceof PgnFileDataSource) {
            List<Integer> ids = new ArrayList<>(selected.size());
            for (GameIndexEntry e : selected) {
                if (e != null) ids.add(e.getId());
            }
            return build(source.getSourcePath(), ids, outputBook, options, progressCb);
        }

        return buildFromSource(source, selected, outputBook, options, progressCb);
    }

    /** Строит книгу, читая партии по одной через {@link GameDataSource#readGame}. */
    private static BuildResult buildFromSource(GameDataSource source,
                                               Collection<GameIndexEntry> selected,
                                               Path outputBook,
                                               PgnToBookConverter.BuildOptions options,
                                               BiConsumer<Double, String> progressCb) throws IOException {
        long start = System.currentTimeMillis();

        List<GameIndexEntry> entries = new ArrayList<>(selected.size());
        for (GameIndexEntry e : selected) {
            if (e != null && !e.isDeleted()) entries.add(e);
        }

        int total = entries.size();
        if (total == 0) {
            return new BuildResult(0, 0, 0, 0, 0, System.currentTimeMillis() - start);
        }

        log.info("[MULTI-BOOK] Building from {}: selected={}, out={}",
                source.getTitleTag(), total, outputBook.getFileName());

        Map<Long, Map<String, int[]>> stats = new HashMap<>();
        int processed = 0;
        int skipped = 0;
        int truncatedByRepetition = 0;
        int done = 0;

        for (GameIndexEntry entry : entries) {
            String rawPgn = null;
            try {
                rawPgn = source.readGame(entry);
            } catch (IOException ex) {
                log.debug("[MULTI-BOOK] Read failed for id={}: {}", entry.getId(), ex.getMessage());
            }

            int rc = processOne(rawPgn, options, stats);
            if (rc == RESULT_SKIPPED) {
                skipped++;
            } else {
                processed++;
                if (rc == RESULT_TRUNCATED) truncatedByRepetition++;
            }

            done++;
            if (progressCb != null && done % 100 == 0) {
                progressCb.accept((double) done / total,
                        String.format(lang.get(LanguageKeys.BOOK_BUILD_PROCESSING), done, total));
            }
        }

        List<PolyglotEntry> entriesOut = writeBook(stats, options, outputBook, progressCb);

        long elapsed = System.currentTimeMillis() - start;
        log.info("[MULTI-BOOK] Done from {}: requested={}, processed={}, skipped={}, truncated={}, entries={}, {} ms",
                source.getTitleTag(), total, processed, skipped, truncatedByRepetition,
                entriesOut.size(), elapsed);

        return new BuildResult(total, processed, skipped, truncatedByRepetition,
                entriesOut.size(), elapsed);
    }

    /**
     * Разбирает одну партию и добавляет статистику в {@code stats}.
     * @return RESULT_SKIPPED / RESULT_PROCESSED / RESULT_TRUNCATED
     */
    private static int processOne(String rawPgn,
                                  PgnToBookConverter.BuildOptions options,
                                  Map<Long, Map<String, int[]>> stats) {
        if (rawPgn == null || rawPgn.isEmpty()) return RESULT_SKIPPED;

        // SetUp/FEN пропускаем — книга исказится
        if (rawPgn.contains("[SetUp \"1\"]")) return RESULT_SKIPPED;

        Outcome winner = PgnToBookConverter.parseOutcome(rawPgn);
        if (winner == Outcome.UNKNOWN) winner = Outcome.DRAW;

        String body = PgnToBookConverter.extractBody(rawPgn);
        List<String> sans = PgnToBookConverter.extractMainLineSans(body);
        if (sans.isEmpty()) return RESULT_SKIPPED;

        Board board = new Board();
        Map<Long, Integer> positionCounts = new HashMap<>();
        int ply = 0;
        boolean truncated = false;

        for (String san : sans) {
            if (ply >= options.maxPly()) break;

            Move move = PgnToBookConverter.sanToMove(board, san);
            if (move == null) break;

            long key = ZobristHasher.calculateWithoutCache(board);

            int count = positionCounts.getOrDefault(key, 0);
            if (count >= 2) {
                truncated = true;
                break;
            }
            positionCounts.put(key, count + 1);

            String uci = moveToUci(move);
            int[] counters = stats
                    .computeIfAbsent(key, k -> new HashMap<>())
                    .computeIfAbsent(uci, u -> new int[3]);

            switch (winner) {
                case WHITE_WIN -> {
                    if (board.getSideToMove() == Side.WHITE) counters[0]++;
                    else counters[1]++;
                }
                case BLACK_WIN -> {
                    if (board.getSideToMove() == Side.BLACK) counters[0]++;
                    else counters[1]++;
                }
                case DRAW -> counters[2]++;
                default -> { /* UNKNOWN уже заменён на DRAW */ }
            }

            board.doMove(move);
            ply++;
        }

        return truncated ? RESULT_TRUNCATED : RESULT_PROCESSED;
    }

    /** Сборка PolyglotEntry + запись файла (общий хвост для обоих источников). */
    private static List<PolyglotEntry> writeBook(Map<Long, Map<String, int[]>> stats,
                                                 PgnToBookConverter.BuildOptions options,
                                                 Path outputBook,
                                                 BiConsumer<Double, String> progressCb) throws IOException {
        if (progressCb != null) {
            progressCb.accept(0.90, lang.get(LanguageKeys.BOOK_BUILD_ASSEMBLING));
        }

        List<PolyglotEntry> entries = PgnToBookConverter.buildEntries(stats, options);

        if (!entries.isEmpty()) {
            if (progressCb != null) {
                progressCb.accept(0.95, lang.get(LanguageKeys.BOOK_BUILD_WRITING));
            }
            PolyglotBookWriter.createBook(outputBook, entries);
        }

        if (progressCb != null) {
            progressCb.accept(1.0, lang.get(LanguageKeys.BOOK_BUILD_DONE));
        }
        return entries;
    }

    /**
     * Возвращает путь для временного файла мультикниги:
     * {@code <bases>/<filename>.MultiGames} (без .bin).
     */
    public static Path buildTempPath(Path sourcePgn) {
        String base = sourcePgn.getFileName().toString();
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);

        Path tempDir = AppPreferences.getBasesDirectory();
        try {
            if (!Files.exists(tempDir)) {
                Files.createDirectories(tempDir);
            }
        } catch (IOException e) {
            log.warn("Failed to create bases dir: {}", e.getMessage());
        }
        return tempDir.resolve(base + ".MultiGames");
    }

    /**
     * Строит Polyglot-книгу ТОЛЬКО из выбранных партий.
     *
     * @param pgnPath    PGN-файл (должен быть проиндексирован)
     * @param selectedIds id выбранных партий (из LightGameEntry.id())
     * @param outputBook путь к выходному файлу (может не иметь .bin)
     * @param options    параметры (maxPly, minGames)
     * @param progressCb колбэк прогресса (0.0..1.0, текст)
     */
    public static BuildResult build(
            Path pgnPath,
            Collection<Integer> selectedIds,
            Path outputBook,
            PgnToBookConverter.BuildOptions options,
            BiConsumer<Double, String> progressCb) throws IOException {

        long start = System.currentTimeMillis();

        if (selectedIds == null || selectedIds.isEmpty()) {
            throw new IllegalArgumentException("No games selected");
        }
        if (selectedIds.size() > PgnBrowserManager.MAX_MULTI_GAME_LOAD) {
            throw new IllegalArgumentException(
                    "Too many games: " + selectedIds.size() +
                            " (max " + PgnBrowserManager.MAX_MULTI_GAME_LOAD + ")");
        }
        if (pgnPath == null || !Files.exists(pgnPath)) {
            throw new IOException("PGN file not found: " + pgnPath);
        }

        log.info("[MULTI-BOOK] Building book: pgn={}, selected={}, out={}",
                pgnPath.getFileName(), selectedIds.size(), outputBook.getFileName());

        // 1. Не грузим индекс целиком: берём из .klt только выбранные записи (потоково)
        PgnIndexManager indexManager = new PgnIndexManager();
        Path kltPath = indexManager.getIndexPath(pgnPath);
        if (!Files.exists(kltPath)) {
            throw new IOException("Index not found for: " + pgnPath);
        }

        Set<Integer> idSet = new HashSet<>();
        for (Integer id : selectedIds) {
            if (id != null) idSet.add(id);
        }
        List<BinaryIndexReader.EntryRef> refs = new BinaryIndexReader().findEntries(kltPath, idSet);

        // 2. Статистика: key -> uci -> [wins, losses, draws]
        Map<Long, Map<String, int[]>> stats = new HashMap<>();

        int total = selectedIds.size();
        int processed = 0;
        int skipped = Math.max(0, total - refs.size());   // выбранные, но отсутствующие в индексе
        int truncatedByRepetition = 0;

        // 3. Один RandomAccessFile на весь цикл
        try (PgnFileEditor editor = new PgnFileEditor(pgnPath, null).batch()) {
            for (BinaryIndexReader.EntryRef ref : refs) {
                processed++;

                try {
                    GameIndexEntry fullEntry = ref.entry();
                    if (fullEntry == null || fullEntry.isDeleted()) {
                        skipped++;
                        continue;
                    }

                    int rc = processOne(editor.readGame(fullEntry), options, stats);
                    if (rc == RESULT_SKIPPED) skipped++;
                    else if (rc == RESULT_TRUNCATED) truncatedByRepetition++;

                } catch (Exception e) {
                    log.debug("[MULTI-BOOK] Failed to process game {}: {}",
                            ref.entry() != null ? ref.entry().getId() : -1, e.getMessage());
                    skipped++;
                }

                // Прогресс каждые 100 игр
                if (progressCb != null && processed % 100 == 0) {
                    progressCb.accept((double) processed / total,
                            String.format(lang.get(LanguageKeys.BOOK_BUILD_PROCESSING ), processed, total));
                }
            }
        }

        List<PolyglotEntry> entries = writeBook(stats, options, outputBook, progressCb);

        long elapsed = System.currentTimeMillis() - start;
        log.debug("[MULTI-BOOK] Done: requested={}, processed={}, skipped={}, truncatedByRepetition={}, entries={}, elapsed={}ms",
                total, processed - skipped, skipped, truncatedByRepetition, entries.size(), elapsed);

        return new BuildResult(total, processed - skipped, skipped, truncatedByRepetition, entries.size(), elapsed);
    }


}
