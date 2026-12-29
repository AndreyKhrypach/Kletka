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

package Khrypach.Andrey.chess.kletka.pgn.index.operation;

import Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageManager;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnFileEditor;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnIndexManager;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.BinaryIndexReader;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.IndexAppender;
import Khrypach.Andrey.chess.kletka.pgn.index.model.GameIndexEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.model.PgnIndex;
import Khrypach.Andrey.chess.kletka.pgn.index.util.HashUtils;
import lombok.Getter;
import lombok.Setter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

public class PgnBatchOperation {
    // Константы для пакетной обработки
    public static final int BATCH_SIZE = 1000;          // было 500 — подняли
    public static final int MAX_BATCH_GAMES = 100000;

    private static final Logger log = LoggerFactory.getLogger(PgnBatchOperation.class);
    private final LanguageManager lang = LanguageManager.getInstance();

    private final Path pgnPath;
    @Getter
    @Setter
    private PgnIndex index;
    private final PgnIndexManager indexManager;

    public PgnBatchOperation(Path pgnPath, PgnIndex index) {
        this.pgnPath = pgnPath;
        this.index = index;
        this.indexManager = new PgnIndexManager();
    }

    /**
     * Пакетное удаление партий по списку записей индекса.
     * Индекс сохраняется ОДИН раз в конце (было — каждые 500).
     */
    public BatchOperationResult deleteGamesBatch(List<GameIndexEntry> entries,
                                                 Consumer<Integer> progressCallback) throws IOException {
        int total = entries.size();
        if (total > MAX_BATCH_GAMES) throw new IllegalArgumentException(
                String.format(lang.get(LanguageKeys.PGN_BATCH_EXCEPTION_LIMIT), total));

        Set<Integer> ids = new HashSet<>();
        for (GameIndexEntry e : entries) if (e != null) ids.add(e.getId());

        Path kltPath = indexManager.getIndexPath(pgnPath);
        BinaryIndexReader reader = new BinaryIndexReader();
        List<BinaryIndexReader.EntryRef> refs = reader.findEntries(kltPath, ids);

        int successful = 0, failed = 0;
        List<Integer> failedIds = new ArrayList<>();
        List<Long> deletedOffsets = new ArrayList<>();

        try (PgnFileEditor batchEditor = new PgnFileEditor(pgnPath, null).batch()) {
            int done = 0;
            for (BinaryIndexReader.EntryRef ref : refs) {
                done++;
                GameIndexEntry entry = ref.entry();
                try {
                    if (entry.isDeleted()) {
                        failed++; failedIds.add(entry.getId());
                    } else {
                        String pgnContent = batchEditor.readGame(entry);
                        String updated = replaceDeletedTag(pgnContent);
                        if (batchEditor.replaceGameInPlace(entry, updated)) {
                            deletedOffsets.add(ref.relOffset());
                            successful++;
                        } else {
                            log.warn("In-place replace failed for id={}", entry.getId());
                            failed++; failedIds.add(entry.getId());
                        }
                    }
                } catch (Exception ex) {
                    log.error("Failed to delete {}: {}", entry.getId(), ex.getMessage());
                    failed++; failedIds.add(entry.getId());
                }
                if (progressCallback != null) progressCallback.accept(done * 100 / Math.max(total, 1));
            }
        }

        // Записи, которых нет в индексе: в failed + отдаём их id наружу
        Set<Integer> foundIds = new HashSet<>();
        for (BinaryIndexReader.EntryRef ref : refs) foundIds.add(ref.entry().getId());
        for (Integer id : ids) {
            if (!foundIds.contains(id)) {
                failed++;
                failedIds.add(id);
            }
        }

        if (!deletedOffsets.isEmpty()) {
            indexManager.markDeletedBatch(pgnPath, deletedOffsets);
        }

        String message = String.format(lang.get(LanguageKeys.PGN_BROWSER_DELETE_PARTIAL),
                successful, entries.size(), failed);
        return new BatchOperationResult(entries.size(), successful, failed, failedIds, message);
    }

    /**
     * Пакетная вставка партий из буфера.
     * Индекс сохраняется ОДИН раз в конце (было — каждые 500).
     */
    public BatchOperationResult pasteGamesBatch(List<String> pgnContents,
                                                Consumer<Integer> progressCallback) throws IOException {
        if (pgnContents.size() > MAX_BATCH_GAMES) throw new IllegalArgumentException(
                String.format(lang.get(LanguageKeys.PGN_BATCH_EXCEPTION_LIMIT), pgnContents.size()));

        int successful = 0, failed = 0;
        List<Integer> failedIds = new ArrayList<>();

        Path kltPath = indexManager.getIndexPath(pgnPath);
        IndexAppender appender = IndexAppender.open(kltPath);
        try {
            try (PgnFileEditor batchEditor = new PgnFileEditor(pgnPath, null).batch()) {
                for (int i = 0; i < pgnContents.size(); i++) {
                    try {
                        String pgnContent = pgnContents.get(i);
                        if (pgnContent == null || !isValidPgn(pgnContent))
                            throw new IllegalArgumentException("Invalid PGN");

                        int newId = appender.nextId();
                        GameIndexEntry newEntry = batchEditor.appendGame(pgnContent, newId);
                        updateHeaders(newEntry, pgnContent);
                        appender.append(newEntry);
                        successful++;
                    } catch (Exception e) {
                        log.error("Failed to paste game at index {}: {}", i, e.getMessage());
                        failed++; failedIds.add(i);
                    }
                    if (progressCallback != null) progressCallback.accept(i + 1);
                }
            }
            appender.commit(pgnPath);
        } finally {
            appender.close();
        }

        String message = String.format(lang.get(LanguageKeys.PGN_BROWSER_PASTE_PARTIAL),
                successful, pgnContents.size(), failed);
        return new BatchOperationResult(pgnContents.size(), successful, failed, failedIds, message);
    }

    /**
     * Проверяет, является ли строка валидным PGN
     */
    private boolean isValidPgn(String pgnContent) {
        if (pgnContent == null || pgnContent.trim().isEmpty()) {
            return false;
        }

        boolean hasEvent = pgnContent.contains("[Event");
        boolean hasWhite = pgnContent.contains("[White");
        boolean hasBlack = pgnContent.contains("[Black");
        boolean hasResult = pgnContent.contains("[Result");
        boolean hasMoves = pgnContent.matches("(?s).*\\d+\\..*");

        return hasEvent && hasWhite && hasBlack && hasResult && hasMoves;
    }

    /**
     * Заменяет тег [Deleted] в PGN-строке
     */
    private String replaceDeletedTag(String pgnContent) {
        String newValue = " true";
        String newTag = "[Deleted \"" + newValue + "\"]";

        int deletedIndex = pgnContent.indexOf("[Deleted");
        if (deletedIndex >= 0) {
            int endIndex = pgnContent.indexOf(']', deletedIndex);
            if (endIndex > deletedIndex) {
                return pgnContent.substring(0, deletedIndex) + newTag +
                        pgnContent.substring(endIndex + 1);
            }
        }

        int resultIndex = pgnContent.indexOf("[Result");
        if (resultIndex >= 0) {
            int endIndex = pgnContent.indexOf(']', resultIndex);
            if (endIndex > resultIndex) {
                return pgnContent.substring(0, endIndex + 1) + "\n" + newTag +
                        pgnContent.substring(endIndex + 1);
            }
        }

        int firstBracket = pgnContent.indexOf('[');
        if (firstBracket >= 0) {
            return pgnContent.substring(0, firstBracket) + newTag + "\n" +
                    pgnContent.substring(firstBracket);
        }

        return newTag + "\n" + pgnContent;
    }

    private void updateHeaders(GameIndexEntry entry, String pgnContent) {
        try {
            String[] lines = pgnContent.split("\n");
            String white = "?", black = "?", result = "*", event = "Kletka Game";
            String eco = "?", opening = "?", variation = "?", site = "?";
            String year = "";
            String whiteElo = "?", blackElo = "?";

            for (String line : lines) {
                if (line.startsWith("[White \"")) {
                    white = extractValue(line);
                } else if (line.startsWith("[Black \"")) {
                    black = extractValue(line);
                } else if (line.startsWith("[Result \"")) {
                    result = extractValue(line);
                } else if (line.startsWith("[Event \"")) {
                    event = extractValue(line);
                } else if (line.startsWith("[Site \"")) {
                    site = extractValue(line);
                } else if (line.startsWith("[ECO \"")) {
                    eco = extractValue(line);
                } else if (line.startsWith("[Opening \"")) {
                    opening = extractValue(line);
                } else if (line.startsWith("[Variation \"")) {
                    variation = extractValue(line);
                } else if (line.startsWith("[Date \"")) {
                    String dateStr = extractValue(line);
                    if (dateStr.length() >= 4) {
                        year = dateStr.substring(0, 4);
                    }
                }else if(line.startsWith("[WhiteElo \"")){
                    whiteElo = extractValue(line);
                }else if(line.startsWith("[BlackElo \"")){
                    blackElo = extractValue(line);
                }
            }

            entry.setWhite(white);
            entry.setBlack(black);
            entry.setResult(result);
            entry.setEvent(event);
            entry.setSite(site);
            entry.setEco(eco);
            entry.setOpening(opening);
            entry.setVariation(variation);
            entry.setYear(year);
            entry.setWhiteElo(whiteElo);
            entry.setBlackElo(blackElo);
            entry.setHash(HashUtils.hashString(pgnContent));
        } catch (Exception e) {
            log.warn("Failed to parse headers: {}", e.getMessage());
        }
    }

    private String extractValue(String line) {
        int start = line.indexOf('"');
        int end = line.lastIndexOf('"');
        if (start >= 0 && end > start) {
            return line.substring(start + 1, end);
        }
        return "?";
    }
}