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

package Khrypach.Andrey.chess.kletka.pgn.index;

import Khrypach.Andrey.chess.kletka.pgn.index.binary.*;
import Khrypach.Andrey.chess.kletka.pgn.index.model.GameIndexEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.model.IndexStatus;
import Khrypach.Andrey.chess.kletka.pgn.index.model.PgnIndex;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.zip.CRC32;

/**
 * Менеджер PGN индекса (бинарный формат)
 */
public class PgnIndexManager {
    private static final Logger log = LoggerFactory.getLogger(PgnIndexManager.class);

    private final BinaryIndexReader reader = new BinaryIndexReader();
    private final BinaryIndexWriter writer = new BinaryIndexWriter();

    /**
     * Получает путь к индексному файлу для PGN-файла
     */
    public Path getIndexPath(Path pgnPath) {
        String fileName = pgnPath.getFileName().toString();
        int dotIndex = fileName.lastIndexOf('.');
        String baseName = dotIndex > 0 ? fileName.substring(0, dotIndex) : fileName;
        return pgnPath.getParent().resolve(baseName + BinaryIndexConstants.INDEX_EXTENSION);
    }

    /**
     * Проверяет состояние индекса для PGN-файла
     */
    public IndexStatus checkIndex(Path pgnPath) {
        log.info("Checking index for: {}", pgnPath);
        if (!Files.exists(pgnPath)) return IndexStatus.FILE_MISSING;

        Path indexPath = getIndexPath(pgnPath);
        if (!Files.exists(indexPath)) return IndexStatus.NO_INDEX;

        try {
            BinaryIndexHeader header = reader.readHeader(indexPath);

            if (header.version() != BinaryIndexConstants.VERSION) {
                log.warn("Unsupported index version: {}, expected: {}", header.version(), BinaryIndexConstants.VERSION);
                return IndexStatus.UNSUPPORTED_VERSION;
            }
            // старый v2 с таблицей смещений: dataSize == 0 при entryCount > 0
            if (header.entryCount() > 0 && header.dataSize() <= 0) {
                log.warn("Old index layout (offset table) — reindex required");
                return IndexStatus.UNSUPPORTED_VERSION;
            }

            long currentSize = Files.size(pgnPath);
            long currentMtime = Files.getLastModifiedTime(pgnPath).toMillis();

            if (header.fileSize() == currentSize && header.timestamp() == currentMtime) {
                log.info("Index is valid (fast path)");
                return IndexStatus.OK;
            }

            if (header.fileSize() == currentSize
                    && !header.fileHash().isEmpty()
                    && header.fileHash().equals(computeFileHash(pgnPath))) {
                log.info("Index is valid (hash match)");
                return IndexStatus.OK;
            }

            log.warn("File changed: size {}/{}, mtime {}/{}",
                    header.fileSize(), currentSize, header.timestamp(), currentMtime);
            return IndexStatus.FILE_CHANGED;

        } catch (IOException e) {
            log.error("Error checking index: {}", e.getMessage(), e);
            return IndexStatus.INDEX_CORRUPTED;
        }
    }

    /** Следующий id = entryCount + 1 (инвариант append-only). */
    public int nextId(Path pgnPath) throws IOException {
        return reader.readHeader(getIndexPath(pgnPath)).entryCount() + 1;
    }

    /** Дописать одну запись в .klt (O(1)). */
    public void appendEntry(Path pgnPath, GameIndexEntry entry) throws IOException {
        Path kltPath = getIndexPath(pgnPath);
        try (IndexAppender appender = IndexAppender.open(kltPath)) {
            appender.append(entry);
            appender.commit(pgnPath);
        }
    }

    /**
     * Пакетная пометка deleted по относительным смещениям (из BinaryIndexReader.findEntries).
     * Один проход записи: патчим байты, затем один раз переписываем заголовок.
     */
    public void markDeletedBatch(Path pgnPath, java.util.List<Long> relOffsets) throws IOException {
        if (relOffsets == null || relOffsets.isEmpty()) return;

        Path kltPath = getIndexPath(pgnPath);
        try (FileChannel ch = FileChannel.open(kltPath,
                StandardOpenOption.READ, StandardOpenOption.WRITE)) {

            BinaryIndexHeader header = reader.readHeader(kltPath);

            ByteBuffer one = ByteBuffer.allocate(1);
            ByteBuffer four = ByteBuffer.allocate(Integer.BYTES);
            int newlyDeleted = 0;

            for (long rel : relOffsets) {
                long delPos = BinaryIndexConstants.HEADER_SIZE + rel + 20;   // deleted
                long verPos = BinaryIndexConstants.HEADER_SIZE + rel + 16;   // version

                // 1) уже удалена? — не трогаем (version не инкрементируем)
                ByteBuffer del = ByteBuffer.allocate(1);
                readFully(ch, del, delPos);
                if (del.get(0) == 1) continue;

                // 2) version + 1
                four.clear();
                readFully(ch, four, verPos);
                int version = four.flip().getInt();
                four.clear();
                four.putInt(version + 1);
                four.flip();
                writeFully(ch, four, verPos);

                // 3) deleted = 1
                one.clear();
                one.put((byte) 1);
                one.flip();
                writeFully(ch, one, delPos);

                newlyDeleted++;
            }

            int newActive = Math.max(0, header.activeCount() - newlyDeleted);
            long fileSize = Files.size(pgnPath);
            long mtime = Files.getLastModifiedTime(pgnPath).toMillis();

            BinaryIndexHeader newHeader = new BinaryIndexHeader(
                    BinaryIndexConstants.MAGIC, BinaryIndexConstants.VERSION,
                    header.entryCount(), newActive, fileSize, "", mtime, header.dataSize());

            ByteArrayOutputStream hb = new ByteArrayOutputStream(BinaryIndexConstants.HEADER_SIZE);
            DataOutputStream hdos = new DataOutputStream(hb);
            newHeader.write(hdos);
            hdos.flush();

            ByteBuffer hbBuf = ByteBuffer.wrap(hb.toByteArray());
            long pos = 0;
            while (hbBuf.hasRemaining()) {
                pos += ch.write(hbBuf, pos);
            }
            ch.force(false);
        }
    }

    private static void readFully(FileChannel ch, ByteBuffer buf, long pos) throws IOException {
        while (buf.hasRemaining()) {
            int n = ch.read(buf, pos);
            if (n < 0) throw new IOException("Unexpected EOF while reading index at pos " + pos);
            pos += n;
        }
    }

    private static void writeFully(FileChannel ch, ByteBuffer buf, long pos) throws IOException {
        while (buf.hasRemaining()) {
            pos += ch.write(buf, pos);
        }
    }

    /**
     * Загружает бинарный индекс из файла
     */
    public PgnIndex loadIndex(Path pgnPath) throws IOException {
        Path indexPath = getIndexPath(pgnPath);
        log.info("Loading binary index from: {}", indexPath);

        if (!Files.exists(indexPath)) {
            throw new FileNotFoundException("Index file not found: " + indexPath);
        }

        return reader.read(indexPath);
    }

    /**
     * Загружает ЛЁГКИЙ индекс (для быстрого отображения)
     */
    public LazyPgnIndex loadLazyIndex(Path pgnPath) throws IOException {
        Path indexPath = getIndexPath(pgnPath);
        log.info("Loading lazy binary index from: {}", indexPath);

        if (!Files.exists(indexPath)) {
            throw new FileNotFoundException("Index file not found: " + indexPath);
        }

        BinaryIndexReader reader = new BinaryIndexReader();
        return reader.readLazy(indexPath);
    }

    /**
     * Сохраняет индекс в бинарный файл (полный — с пересчётом hash).
     * Поведение по умолчанию: как раньше.
     */
    public void saveIndex(Path pgnPath, PgnIndex index) throws IOException {
        saveIndex(pgnPath, index, false);
    }

    /**
     * Сохраняет индекс в бинарный файл.
     *
     * @param skipHash если true — НЕ пересчитывает hash PGN-файла (быстрее).
     *                 Использовать только для промежуточных/батчевых сохранений,
     *                 когда PGN-файл ещё будет меняться. Финальное сохранение
     *                 должно идти с skipHash=false, чтобы checkIndex работал.
     */
    public void saveIndex(Path pgnPath, PgnIndex index, boolean skipHash) throws IOException {
        log.info("Saving binary index for: {} (skipHash={})", pgnPath, skipHash);

        // Обновляем метаданные
        index.setFileSize(Files.size(pgnPath));
        if (!skipHash) {
            index.setFileHash(computeFileHash(pgnPath));
        }

        writer.write(index, getIndexPath(pgnPath));

        Path oldJsonIndex = pgnPath.getParent().resolve(
                pgnPath.getFileName().toString().replaceAll("\\.[^.]+$", "") + ".idx"
        );
        if (Files.exists(oldJsonIndex)) {
            log.info("Old JSON index found: {}. User can delete it manually if not needed.", oldJsonIndex);
        }
    }

    /**
     * Удаляет индексный файл
     */
    public void deleteIndex(Path pgnPath) throws IOException {
        Path indexPath = getIndexPath(pgnPath);
        log.info("Deleting index: {}", indexPath);
        Files.deleteIfExists(indexPath);
    }

    /**
     * Вычисляет хеш PGN-файла
     */
    public String computeFileHash(Path pgnPath) throws IOException {
        CRC32 crc = new CRC32();
        byte[] buffer = new byte[8192];

        try (java.io.InputStream is = Files.newInputStream(pgnPath)) {
            int bytesRead;
            while ((bytesRead = is.read(buffer)) != -1) {
                crc.update(buffer, 0, bytesRead);
            }
        }

        return String.format("%08x", crc.getValue());
    }

    /**
     * Создает новый индекс из списка записей
     */
    public PgnIndex createIndex(Path pgnPath, java.util.List<GameIndexEntry> entries) throws IOException {
        log.info("Creating new index with {} entries", entries.size());

        long fileSize = Files.size(pgnPath);
        String fileHash = computeFileHash(pgnPath);

        int activeCount = (int) entries.stream()
                .filter(e -> !e.isDeleted())
                .count();

        return PgnIndex.builder()
                .version(PgnIndex.FORMAT_VERSION)
                .fileHash(fileHash)
                .fileSize(fileSize)
                .gameCount(entries.size())
                .activeCount(activeCount)
                .entries(new ArrayList<>(entries))
                .build();
    }

    /**
     * Обновляет индекс после операции (добавление, редактирование, удаление)
     */
    public void updateIndex(Path pgnPath, PgnIndex index, GameIndexEntry entry) throws IOException {
        log.info("Updating index with entry: {}", entry);

        GameIndexEntry existing = index.getEntryById(entry.getId());
        if (existing != null) {
            index.updateEntry(entry);
        } else {
            index.addEntry(entry);
        }

        saveIndex(pgnPath, index);
    }
}