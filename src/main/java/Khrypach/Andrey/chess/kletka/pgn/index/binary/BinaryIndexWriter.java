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
import Khrypach.Andrey.chess.kletka.pgn.index.model.PgnIndex;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.List;

import static Khrypach.Andrey.chess.kletka.pgn.index.binary.LightGameEntry.normalizeElo;

/**
 * Запись бинарного индекса
 */
public class BinaryIndexWriter {

    private static final Logger log = LoggerFactory.getLogger(BinaryIndexWriter.class);

    /**
     * Записывает индекс в бинарный файл
     */
    public void write(PgnIndex index, Path outputPath) throws IOException {
        if (index == null || outputPath == null) throw new IllegalArgumentException("Index/outputPath is null");

        List<GameIndexEntry> entries = index.getEntries();
        if (entries == null) throw new IllegalArgumentException("Index entries cannot be null");

        int entryCount = entries.size();
        int activeCount = index.getActiveCount();

        Path target = outputPath.toAbsolutePath().normalize();
        Files.createDirectories(target.getParent());          // у абсолютного пути parent всегда есть; no-op если существует
        Path tempPath = target.resolveSibling(target.getFileName() + ".tmp");

        try (FileOutputStream fos = new FileOutputStream(tempPath.toFile());
             BufferedOutputStream bos = new BufferedOutputStream(fos, 1 << 20);
             DataOutputStream dos = new DataOutputStream(bos)) {

            dos.write(new byte[BinaryIndexConstants.HEADER_SIZE]);       // заглушка заголовка

            for (int i = 0; i < entryCount; i++) {
                writeEntry(dos, entries.get(i));
            }
            dos.flush();

            long dataSize = dos.size() - BinaryIndexConstants.HEADER_SIZE;

            BinaryIndexHeader header = new BinaryIndexHeader(
                    BinaryIndexConstants.MAGIC, BinaryIndexConstants.VERSION,
                    entryCount, activeCount, index.getFileSize(),
                    index.getFileHash() == null ? "" : index.getFileHash(),
                    System.currentTimeMillis(), dataSize);

            ByteArrayOutputStream hb = new ByteArrayOutputStream(BinaryIndexConstants.HEADER_SIZE);
            DataOutputStream hdos = new DataOutputStream(hb);
            header.write(hdos);
            hdos.flush();

            FileChannel channel = fos.getChannel();
            channel.position(0);
            writeFully(channel, ByteBuffer.wrap(hb.toByteArray()));
            channel.force(false);

        } catch (IOException e) {
            Files.deleteIfExists(tempPath);
            throw e;
        }

        // ========== АТОМАРНАЯ ЗАМЕНА ==========
        // ATOMIC_MOVE + REPLACE_EXISTING: на POSIX и Windows работает атомарно,
        // нет окна, когда файла нет. Если ФС не поддерживает — фолбэк.
        try {
            Files.move(tempPath, target,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            log.warn("Atomic move not supported, falling back: {}", e.getMessage());
            Files.move(tempPath, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (AccessDeniedException e) {
            log.warn("Atomic move denied (file likely in use), trying delete+move: {}", e.getMessage());
            try {
                Files.deleteIfExists(target);
            } catch (AccessDeniedException ex) {
                Files.deleteIfExists(tempPath);
                throw new IOException(
                        "Cannot replace index file because it is still in use: " + target +
                                ". Close the PGN browser for this file and retry.", ex);
            }
            Files.move(tempPath, target, StandardCopyOption.REPLACE_EXISTING);
        }

        log.debug("Binary index written: {} bytes", Files.size(target));
    }

    /**
     * Записывает одну запись в поток
     */
    public static void writeEntry(DataOutputStream dos, GameIndexEntry entry) throws IOException {
        dos.writeInt(entry.getId());
        dos.writeLong(entry.getOffset());
        dos.writeInt(entry.getLength());
        dos.writeInt(entry.getVersion());
        dos.writeByte(entry.isDeleted() ? 1 : 0);
        dos.writeInt(entry.getHash());

        writeString(dos, entry.getWhite());
        writeString(dos, entry.getBlack());
        writeString(dos, entry.getEco());
        writeString(dos, entry.getResult());
        writeString(dos, entry.getYear());
        writeString(dos, entry.getEvent());
        writeString(dos, entry.getSite());
        writeString(dos, entry.getOpening());
        writeString(dos, entry.getVariation());

        dos.writeInt(entry.getPlyCount());

        writeString(dos, normalizeElo(entry.getWhiteElo()));
        writeString(dos, normalizeElo(entry.getBlackElo()));
    }

    /** Пишет весь буфер в канал (FileChannel.write может записать меньше). */
    public static void writeFully(FileChannel channel, ByteBuffer buffer) throws IOException {
        while (buffer.hasRemaining()) {
            int written = channel.write(buffer);
            if (written < 0) {
                throw new IOException("Unexpected EOF while writing index");
            }
            if (written == 0) {
                // крайне редко, но disk-канал может вернуть 0 — не спин-лупим вслепую
                Thread.onSpinWait();
            }
        }
    }

    /**
     * Записывает строку как short длина + UTF-8 байты
     */
    private static void writeString(DataOutputStream dos, String value) throws IOException {
        if (value == null) {
            dos.writeShort(0);
            return;
        }

        byte[] bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (bytes.length > 0xFFFF) {
            throw new IOException("String too long: " + bytes.length);
        }
        dos.writeShort(bytes.length);   // DataOutputStream.writeShort пишет младшие 16 бит
        dos.write(bytes);
    }
}