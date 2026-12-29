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

package Khrypach.Andrey.chess.kletka.pgn.index.binary;

import Khrypach.Andrey.chess.kletka.pgn.index.model.GameIndexEntry;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Append-only дозапись записей в .klt + перезапись 48-байтного заголовка. */
public final class IndexAppender implements Closeable {

    private final FileChannel channel;
    private final ByteArrayOutputStream buf = new ByteArrayOutputStream(512);
    private final DataOutputStream entryOut = new DataOutputStream(buf);

    private int entryCount;
    private int activeCount;
    private long dataSize;

    private IndexAppender(FileChannel channel, BinaryIndexHeader header) throws IOException {
        this.channel = channel;
        this.entryCount = header.entryCount();
        this.activeCount = header.activeCount();
        this.dataSize = header.dataSize() > 0 ? header.dataSize()
                : Math.max(0, channel.size() - BinaryIndexConstants.HEADER_SIZE);
        channel.position(BinaryIndexConstants.HEADER_SIZE + dataSize);
    }

    public static IndexAppender open(Path kltPath) throws IOException {
        FileChannel ch = FileChannel.open(kltPath, StandardOpenOption.READ, StandardOpenOption.WRITE);
        try {
            return new IndexAppender(ch, new BinaryIndexReader().readHeader(kltPath));
        } catch (IOException e) {
            try { ch.close(); } catch (IOException ignored) { }
            throw new IOException("Failed to open index appender for " + kltPath + ": " + e.getMessage(), e);
        }
    }

    /** Следующий id (инвариант: id == entryCount после каждого append). */
    public int nextId() {
        return entryCount + 1;
    }

    public void append(GameIndexEntry entry) throws IOException {
        buf.reset();
        BinaryIndexWriter.writeEntry(entryOut, entry);
        entryOut.flush();
        byte[] bytes = buf.toByteArray();

        ByteBuffer bb = ByteBuffer.wrap(bytes);
        long pos = BinaryIndexConstants.HEADER_SIZE + dataSize;
        while (bb.hasRemaining()) {
            pos += channel.write(bb, pos);
        }
        dataSize += bytes.length;
        entryCount++;
        if (!entry.isDeleted()) activeCount++;
    }

    /** Пишет финальный заголовок (fileSize/mtime берёт из PGN) и сбрасывает на диск. */
    public void commit(Path pgnPath) throws IOException {
        long fileSize = Files.size(pgnPath);
        long mtime = Files.getLastModifiedTime(pgnPath).toMillis();

        BinaryIndexHeader header = new BinaryIndexHeader(
                BinaryIndexConstants.MAGIC, BinaryIndexConstants.VERSION,
                entryCount, activeCount, fileSize, "", mtime, dataSize);

        ByteArrayOutputStream hb = new ByteArrayOutputStream(BinaryIndexConstants.HEADER_SIZE);
        DataOutputStream hdos = new DataOutputStream(hb);
        header.write(hdos);
        hdos.flush();

        ByteBuffer hbBuf = ByteBuffer.wrap(hb.toByteArray());
        long pos = 0;
        while (hbBuf.hasRemaining()) {
            pos += channel.write(hbBuf, pos);
        }
        channel.force(false);
    }

    @Override
    public void close() {
        try { if (channel.isOpen()) channel.close(); } catch (IOException ignored) {}
    }
}
