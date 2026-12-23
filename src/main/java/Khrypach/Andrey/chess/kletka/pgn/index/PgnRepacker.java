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

package Khrypach.Andrey.chess.kletka.pgn.index;

import Khrypach.Andrey.chess.kletka.gui.languages.LanguageManager;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.BinaryIndexConstants;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.BinaryIndexHeader;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.BinaryIndexReader;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.BinaryIndexWriter;
import Khrypach.Andrey.chess.kletka.pgn.index.model.GameIndexEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.model.IndexingProgress;
import Khrypach.Andrey.chess.kletka.pgn.index.model.PgnIndex;
import Khrypach.Andrey.chess.kletka.pgn.index.util.HashUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.zip.CRC32;

import static Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys.*;

/**
 * Перепаковщик PGN-файла.
 * Удаляет мёртвые версии партий, создаёт новый файл и перестраивает индекс.
 */
public class PgnRepacker {
    private static final Logger log = LoggerFactory.getLogger(PgnRepacker.class);
    private final LanguageManager lang = LanguageManager.getInstance();

    private final PgnIndexManager indexManager;

    public PgnRepacker() {
        this.indexManager = new PgnIndexManager();
    }

    /**
     * Выполняет перепаковку PGN-файла.
     */
    public PgnIndex repack(Path pgnPath, PgnIndex index, Consumer<IndexingProgress> progressCallback) throws IOException {
        log.info("Starting repack of: {}", pgnPath);
        if (!Files.exists(pgnPath)) throw new IOException("PGN file not found: " + pgnPath);

        Path oldIndexPath = indexManager.getIndexPath(pgnPath);
        if (!Files.exists(oldIndexPath)) throw new IOException("Index not found: " + oldIndexPath);

        BinaryIndexReader reader = new BinaryIndexReader();
        BinaryIndexHeader header = reader.readHeader(oldIndexPath);

        int deletedCount = header.entryCount() - header.activeCount();
        int totalActive = header.activeCount();

        if (deletedCount <= 0) {
            if (progressCallback != null) {
                progressCallback.accept(IndexingProgress.builder()
                        .status(lang.get(REPACK_STATUS_NO_DELETED))
                        .totalGames(totalActive).processedGames(totalActive).build());
            }
            return index;
        }
        if (totalActive == 0) { log.warn("No active games"); return index; }

        Path tempPgn = pgnPath.resolveSibling(pgnPath.getFileName() + ".repack.tmp");
        Path tempIndexPath = indexManager.getIndexPath(tempPgn);   // ...pgn.repack.klt

        CRC32 crc = new CRC32();
        final int[] newCount = {0};
        final long[] pgnPos = {0};
        final String[] hashOut = {""};

        if (progressCallback != null) {
            progressCallback.accept(IndexingProgress.builder()
                    .totalGames(totalActive)
                    .processedGames(totalActive)
                    .status(lang.get(REPACK_STATUS_WRITING))
                    .build());
        }

        try (RandomAccessFile src = new RandomAccessFile(pgnPath.toFile(), "r");
             FileOutputStream pgnFos = new FileOutputStream(tempPgn.toFile());
             BufferedOutputStream pgnOut = new BufferedOutputStream(pgnFos, 1 << 20);
             FileOutputStream kltFos = new FileOutputStream(tempIndexPath.toFile());
             DataOutputStream kltOut = new DataOutputStream(new BufferedOutputStream(kltFos, 1 << 20))) {

            kltOut.write(new byte[BinaryIndexConstants.HEADER_SIZE]);

            reader.streamEntries(oldIndexPath, (relOffset, entry) -> {
                if (entry.isDeleted()) return;

                byte[] gameBytes = new byte[entry.getLength()];
                src.seek(entry.getOffset());
                src.readFully(gameBytes);
                String gameContent = new String(gameBytes, StandardCharsets.UTF_8);

                String cleaned = ensureDeletedFalse(gameContent);
                String trimmed = cleaned.replaceAll("\\s+$", "");
                byte[] out = (trimmed + "\n").getBytes(StandardCharsets.UTF_8);

                if (newCount[0] > 0) {
                    pgnOut.write('\n');
                    crc.update('\n');
                    pgnPos[0]++;
                }

                long gameOffset = pgnPos[0];
                pgnOut.write(out);
                crc.update(out);
                pgnPos[0] += out.length;

                GameIndexEntry ne = GameIndexEntry.builder()
                        .id(entry.getId())
                        .offset(gameOffset)
                        .length(out.length)
                        .version(1)
                        .deleted(false)
                        .hash(HashUtils.hashString(cleaned))
                        .white(entry.getWhite()).black(entry.getBlack())
                        .eco(entry.getEco()).result(entry.getResult())
                        .year(entry.getYear()).event(entry.getEvent())
                        .site(entry.getSite()).opening(entry.getOpening())
                        .variation(entry.getVariation()).plyCount(entry.getPlyCount())
                        .whiteElo(entry.getWhiteElo()).blackElo(entry.getBlackElo())
                        .build();

                BinaryIndexWriter.writeEntry(kltOut, ne);
                newCount[0]++;

                if (progressCallback != null && newCount[0] % 500 == 0) {
                    progressCallback.accept(IndexingProgress.builder()
                            .totalGames(totalActive).processedGames(newCount[0])
                            .status(String.format(lang.get(REPACK_STATUS_PROCESSED), newCount[0], totalActive))
                            .build());
                }
            });

            pgnOut.flush();
            kltOut.flush();

            long dataSize = kltOut.size() - BinaryIndexConstants.HEADER_SIZE;
            String hash = String.format("%08x", crc.getValue());
            hashOut[0] = hash;
            long pgnSize = Files.size(tempPgn);
            long mtime = Files.getLastModifiedTime(tempPgn).toMillis();

            BinaryIndexHeader newHeader = new BinaryIndexHeader(
                    BinaryIndexConstants.MAGIC, BinaryIndexConstants.VERSION,
                    newCount[0], newCount[0], pgnSize, hash, mtime, dataSize);

            ByteArrayOutputStream hb = new ByteArrayOutputStream(BinaryIndexConstants.HEADER_SIZE);
            DataOutputStream hdos = new DataOutputStream(hb);
            newHeader.write(hdos);
            hdos.flush();

            FileChannel ch = kltFos.getChannel();
            ch.position(0);
            BinaryIndexWriter.writeFully(ch, ByteBuffer.wrap(hb.toByteArray()));
            ch.force(false);
        }

        // ========== ИСПРАВЛЕНО: ИСПОЛЬЗУЕМ .klt ДЛЯ БЭКАПОВ ==========
        Path backupPgnPath = pgnPath.getParent().resolve(pgnPath.getFileName() + ".repack.bak.pgn");
        Path backupIndexPath = pgnPath.getParent().resolve(pgnPath.getFileName() + ".repack.bak.klt");  // было .idx

        try {
            log.info("Creating backups...");

            if (Files.exists(pgnPath)) {
                Files.move(pgnPath, backupPgnPath, StandardCopyOption.REPLACE_EXISTING);
                log.info("Backed up PGN to: {}", backupPgnPath);
            }

            if (Files.exists(oldIndexPath)) {
                Files.move(oldIndexPath, backupIndexPath, StandardCopyOption.REPLACE_EXISTING);
                log.info("Backed up index to: {}", backupIndexPath);
            }

            log.info("Moving temp files to final locations...");

            Files.move(tempPgn, pgnPath, StandardCopyOption.REPLACE_EXISTING);
            log.info("Moved temp PGN to: {}", pgnPath);

            if (Files.exists(tempIndexPath)) {
                Files.move(tempIndexPath, oldIndexPath, StandardCopyOption.REPLACE_EXISTING);
                log.info("Moved temp index to: {}", oldIndexPath);
            } else {
                log.error("Temp index file not found: {}", tempIndexPath);
                if (Files.exists(backupPgnPath)) {
                    Files.move(backupPgnPath, pgnPath, StandardCopyOption.REPLACE_EXISTING);
                }
                if (Files.exists(backupIndexPath)) {
                    Files.move(backupIndexPath, oldIndexPath, StandardCopyOption.REPLACE_EXISTING);
                }
                throw new IOException("Temp index file not found: " + tempIndexPath);
            }

            try {
                Files.deleteIfExists(backupPgnPath);
                Files.deleteIfExists(backupIndexPath);
                log.info("Deleted backups");
            } catch (IOException e) {
                log.warn("Failed to delete backups: {}", e.getMessage());
            }

        } catch (IOException e) {
            log.error("Failed to replace files", e);
            try {
                if (Files.exists(backupPgnPath)) {
                    Files.move(backupPgnPath, pgnPath, StandardCopyOption.REPLACE_EXISTING);
                    log.info("Restored PGN from backup");
                }
                if (Files.exists(backupIndexPath)) {
                    Files.move(backupIndexPath, oldIndexPath, StandardCopyOption.REPLACE_EXISTING);
                    log.info("Restored index from backup");
                }
            } catch (IOException restoreError) {
                log.error("Failed to restore from backups", restoreError);
                throw new IOException("Failed to replace files and restore from backup: " + e.getMessage(), e);
            }
            throw e;
        }

        if (!Files.exists(pgnPath) || !Files.exists(oldIndexPath)) {
            log.error("Files missing after repack!");
            throw new IOException("Files missing after repack");
        }

        log.info("Repack completed successfully!");
        log.info("New file size: {} bytes", Files.size(pgnPath));

        if (progressCallback != null) {
            progressCallback.accept(IndexingProgress.builder()
                    .totalGames(totalActive)
                    .processedGames(totalActive)
                    .status(String.format(lang.get(REPACK_STATUS_COMPLETE),
                            totalActive, Files.size(pgnPath) / 1024.0))
                    .build());
        }

        return PgnIndex.builder()
                .version(PgnIndex.FORMAT_VERSION)
                .gameCount(newCount[0])
                .activeCount(newCount[0])
                .fileSize(Files.size(pgnPath))
                .fileHash(hashOut[0])
                .entries(new ArrayList<>())
                .build();
    }

    /**
     * Гарантирует, что тег [Deleted] установлен в "false"
     */
    static String ensureDeletedFalse(String content) {
        if (content == null || content.isEmpty()) {
            return content;
        }

        if (content.contains("[Deleted")) {
            return content.replaceAll(
                    "\\[Deleted\\s+\"[^\"]*\"]",
                    "[Deleted \"false\"]"
            );
        }

        int resultIndex = content.indexOf("[Result");
        if (resultIndex >= 0) {
            int endIndex = content.indexOf(']', resultIndex);
            if (endIndex > resultIndex) {
                return content.substring(0, endIndex + 1) + "\n[Deleted \"false\"]" +
                        content.substring(endIndex + 1);
            }
        }

        int firstBracket = content.indexOf('[');
        if (firstBracket >= 0) {
            return content.substring(0, firstBracket) + "[Deleted \"false\"]\n" +
                    content.substring(firstBracket);
        }

        return "[Deleted \"false\"]\n" + content;
    }

    // ========== МЕТОДЫ ДЛЯ ПРОВЕРКИ ==========

    public boolean hasDeletedGames(PgnIndex index) {
        if (index == null) return false;
        return index.hasDeletedGames(index);
    }

    public double getGrowthRatio(PgnIndex index) {
        return index != null ? index.getGrowthRatio() : 1.0;
    }

    public int getDeletedCount(PgnIndex index) {
        if (index == null) return 0;
        return index.getGameCount() - index.getActiveCount();
    }

    public RepackStatus getRepackStatus(PgnIndex index) {
        if (index == null || index.getActiveCount() == 0) {
            return new RepackStatus(RepackLevel.OK, 0.0, lang.get(REPACK_DESC_NO_GAMES), false, 0);
        }

        double ratio = getGrowthRatio(index);
        int deletedCount = getDeletedCount(index);
        boolean hasDeleted = deletedCount > 0;

        RepackLevel level;
        String description;

        if (!hasDeleted) {
            level = RepackLevel.OK;
            description = lang.get(REPACK_DESC_NO_DELETED);
        } else if (ratio < 1.2) {
            level = RepackLevel.OK;
            description = String.format(lang.get(REPACK_DESC_HAS_DELETED), ratio);
        } else if (ratio < 1.5) {
            level = RepackLevel.WARNING;
            description = String.format(lang.get(REPACK_DESC_WARNING), ratio);
        } else {
            level = RepackLevel.CRITICAL;
            description = String.format(lang.get(REPACK_DESC_CRITICAL), ratio);
        }

        if (deletedCount > 0) {
            description += String.format(lang.get(REPACK_DESC_DELETED_COUNT), deletedCount);
        }

        return new RepackStatus(level, ratio, description, hasDeleted, deletedCount);
    }

    // ========== ВНУТРЕННИЙ КЛАСС СТАТУСА ==========

    public enum RepackLevel {
        OK,
        WARNING,
        CRITICAL
    }

    public record RepackStatus(RepackLevel level, double ratio, String description, boolean hasDeleted,
                               int deletedCount) {

        @Override
            public String toString() {
                return description;
            }
        }
}