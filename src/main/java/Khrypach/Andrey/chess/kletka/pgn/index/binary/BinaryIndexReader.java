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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class BinaryIndexReader {

    private static final int HEADER_RESERVED_BYTES = 3;

    private static final Logger log = LoggerFactory.getLogger(BinaryIndexReader.class);

    public interface EntrySink {
        void accept(long relOffset, GameIndexEntry entry) throws IOException;
    }

    public record EntryRef(long relOffset, GameIndexEntry entry) {
    }

    // ==================== FULL READ ====================

    public PgnIndex read(Path inputPath) throws IOException {
        log.debug("Reading full binary index from: {}", inputPath);
        byte[] fileBytes = readAllBytes(inputPath);
        ByteBuffer buffer = ByteBuffer.wrap(fileBytes);
        BinaryIndexHeader header = parseHeader(buffer);

        List<GameIndexEntry> entries = new ArrayList<>(header.entryCount());
        for (int i = 0; i < header.entryCount(); i++) {
            entries.add(readEntryFromBuffer(buffer));
        }

        PgnIndex index = PgnIndex.builder()
                .version(PgnIndex.FORMAT_VERSION)
                .fileHash(header.fileHash())
                .fileSize(header.fileSize())
                .gameCount(header.entryCount())
                .activeCount(header.activeCount())
                .entries(entries)
                .build();
        index.refreshCache();
        return index;
    }

    // ==================== LAZY ====================

    public LazyPgnIndex readLazy(Path inputPath) throws IOException {
        log.debug("Reading lazy binary index from: {}", inputPath);
        byte[] fileBytes = readAllBytes(inputPath);
        ByteBuffer buffer = ByteBuffer.wrap(fileBytes);
        BinaryIndexHeader header = parseHeader(buffer);

        long dataStart = BinaryIndexConstants.HEADER_SIZE;
        int entryCount = header.entryCount();
        List<LightGameEntry> lightEntries = new ArrayList<>(entryCount);

        for (int i = 0; i < entryCount; i++) {
            long relOffset = buffer.position() - dataStart;

            int id = buffer.getInt();
            long offset = buffer.getLong();
            int length = buffer.getInt();
            int versionEntry = buffer.getInt();
            boolean deleted = buffer.get() == 1;
            int hash = buffer.getInt();

            String white = readString(buffer);
            String black = readString(buffer);
            String eco = readString(buffer);
            String result = readString(buffer);
            String year = readString(buffer);
            String event = readString(buffer);
            skipString(buffer);                        // site
            String opening = readString(buffer);
            skipString(buffer);                        // variation
            int plyCount = buffer.getInt();
            String whiteElo = readString(buffer);
            String blackElo = readString(buffer);

            lightEntries.add(new LightGameEntry(id, white, black, result, year, event, eco, opening,
                    plyCount, relOffset, length, deleted, hash, whiteElo, blackElo));
        }

        log.debug("Lazy index read: {} light entries", lightEntries.size());
        return new LazyPgnIndex(header, null, buffer, dataStart, lightEntries);
    }

    // ==================== STREAMING ====================

    public void streamEntries(Path kltPath, EntrySink sink) throws IOException {
        try (CountingInputStream cis = new CountingInputStream(
                new BufferedInputStream(Files.newInputStream(kltPath), 1 << 20));
             DataInputStream dis = new DataInputStream(cis)) {

            BinaryIndexHeader header = readHeaderFromStream(dis);
            for (int i = 0; i < header.entryCount(); i++) {
                long rel = cis.count() - BinaryIndexConstants.HEADER_SIZE;
                GameIndexEntry entry = readEntryFromStream(dis);
                sink.accept(rel, entry);
            }
        }
    }

    /** Как findEntry, но читает запись целиком (со всеми строками). */
    public EntryRef findEntryFull(Path kltPath, int id) throws IOException {
        try (CountingInputStream cis = new CountingInputStream(
                new BufferedInputStream(Files.newInputStream(kltPath), 1 << 20));
             DataInputStream dis = new DataInputStream(cis)) {

            BinaryIndexHeader header = readHeaderFromStream(dis);
            for (int i = 0; i < header.entryCount(); i++) {
                long rel = cis.count() - BinaryIndexConstants.HEADER_SIZE;
                GameIndexEntry entry = readEntryFromStream(dis);
                if (entry.getId() == id) return new EntryRef(rel, entry);
            }
        }
        return null;
    }

    public List<EntryRef> findEntries(Path kltPath, Set<Integer> ids) throws IOException {
        List<EntryRef> out = new ArrayList<>();
        if (ids == null || ids.isEmpty()) return out;

        try (CountingInputStream cis = new CountingInputStream(
                new BufferedInputStream(Files.newInputStream(kltPath), 1 << 20));
             DataInputStream dis = new DataInputStream(cis)) {

            BinaryIndexHeader header = readHeaderFromStream(dis);
            for (int i = 0; i < header.entryCount(); i++) {
                long rel = cis.count() - BinaryIndexConstants.HEADER_SIZE;
                GameIndexEntry entry = readEntrySlimFromStream(dis);
                if (ids.contains(entry.getId())) out.add(new EntryRef(rel, entry));
            }
        }
        return out;
    }

    // ==================== HEADER ====================

    public BinaryIndexHeader readHeader(Path inputPath) throws IOException {
        try (FileChannel channel = FileChannel.open(inputPath, StandardOpenOption.READ)) {
            ByteBuffer buf = ByteBuffer.allocate(BinaryIndexConstants.HEADER_SIZE);
            readFully(channel, buf);

            int magic = buf.getInt();
            if (magic != BinaryIndexConstants.MAGIC)
                throw new IOException("Invalid magic number: 0x" + Integer.toHexString(magic));

            byte version = buf.get();
            skipReserved(buf);
            int entryCount = buf.getInt();
            int activeCount = buf.getInt();
            long fileSize = buf.getLong();
            byte[] hashBytes = new byte[8];
            buf.get(hashBytes);
            String fileHash = new String(hashBytes, StandardCharsets.UTF_8).replace("\0", "");
            long timestamp = buf.getLong();
            long dataSize = buf.getLong();

            return new BinaryIndexHeader(magic, version, entryCount, activeCount,
                    fileSize, fileHash, timestamp, dataSize);
        }
    }

    public int readEntryCount(Path kltPath) throws IOException {
        return readHeader(kltPath).entryCount();
    }

    // ==================== INTERNALS ====================

    private byte[] readAllBytes(Path inputPath) throws IOException {
        try (FileChannel channel = FileChannel.open(inputPath, StandardOpenOption.READ)) {
            long size = channel.size();
            if (size > Integer.MAX_VALUE) throw new IOException("Index file too large: " + size);
            byte[] fileBytes = new byte[(int) size];
            ByteBuffer buf = ByteBuffer.wrap(fileBytes);
            while (buf.hasRemaining()) {
                if (channel.read(buf) < 0) break;
            }
            return fileBytes;
        }
    }

    private BinaryIndexHeader parseHeader(ByteBuffer buffer) throws IOException {
        int magic = buffer.getInt();
        if (magic != BinaryIndexConstants.MAGIC)
            throw new IOException("Invalid magic number: 0x" + Integer.toHexString(magic));

        byte version = buffer.get();
        if (version != BinaryIndexConstants.VERSION)
            throw new IOException("Unsupported version: " + version);

        skipReserved(buffer);
        int entryCount = buffer.getInt();
        int activeCount = buffer.getInt();
        long fileSize = buffer.getLong();
        byte[] hashBytes = new byte[8];
        buffer.get(hashBytes);
        String fileHash = new String(hashBytes, StandardCharsets.UTF_8).replace("\0", "");
        long timestamp = buffer.getLong();
        long dataSize = buffer.getLong();

        return new BinaryIndexHeader(magic, version, entryCount, activeCount,
                fileSize, fileHash, timestamp, dataSize);
    }

    private BinaryIndexHeader readHeaderFromStream(DataInputStream dis) throws IOException {
        int magic = dis.readInt();
        if (magic != BinaryIndexConstants.MAGIC)
            throw new IOException("Invalid magic: 0x" + Integer.toHexString(magic));

        byte version = dis.readByte();
        if (version != BinaryIndexConstants.VERSION)
            throw new IOException("Unsupported version: " + version);

        dis.readByte(); dis.readByte(); dis.readByte();

        int entryCount = dis.readInt();
        int activeCount = dis.readInt();
        long fileSize = dis.readLong();
        byte[] hashBytes = new byte[8];
        dis.readFully(hashBytes);
        String fileHash = new String(hashBytes, StandardCharsets.UTF_8).replace("\0", "");
        long timestamp = dis.readLong();
        long dataSize = dis.readLong();

        return new BinaryIndexHeader(magic, version, entryCount, activeCount,
                fileSize, fileHash, timestamp, dataSize);
    }

    private void readFully(FileChannel channel, ByteBuffer buf) throws IOException {
        while (buf.hasRemaining()) {
            if (channel.read(buf) < 0) throw new IOException("Unexpected EOF while reading index");
        }
        buf.flip();
    }

    private GameIndexEntry readEntryFromBuffer(ByteBuffer buffer) {
        int id = buffer.getInt();
        long offset = buffer.getLong();
        int length = buffer.getInt();
        int version = buffer.getInt();
        boolean deleted = buffer.get() == 1;
        int hash = buffer.getInt();

        String white = readString(buffer);
        String black = readString(buffer);
        String eco = readString(buffer);
        String result = readString(buffer);
        String year = readString(buffer);
        String event = readString(buffer);
        String site = readString(buffer);
        String opening = readString(buffer);
        String variation = readString(buffer);
        int plyCount = buffer.getInt();
        String whiteElo = readString(buffer);
        String blackElo = readString(buffer);

        return GameIndexEntry.builder()
                .id(id).offset(offset).length(length).version(version)
                .deleted(deleted).hash(hash)
                .white(white).black(black).eco(eco).result(result)
                .year(year).event(event).site(site)
                .opening(opening).variation(variation).plyCount(plyCount)
                .whiteElo(whiteElo).blackElo(blackElo)
                .build();
    }

    private GameIndexEntry readEntryFromStream(DataInputStream dis) throws IOException {
        int id = dis.readInt();
        long offset = dis.readLong();
        int length = dis.readInt();
        int version = dis.readInt();
        boolean deleted = dis.readByte() == 1;
        int hash = dis.readInt();

        String white = readString(dis);
        String black = readString(dis);
        String eco = readString(dis);
        String result = readString(dis);
        String year = readString(dis);
        String event = readString(dis);
        String site = readString(dis);
        String opening = readString(dis);
        String variation = readString(dis);
        int plyCount = dis.readInt();
        String whiteElo = readString(dis);
        String blackElo = readString(dis);

        return GameIndexEntry.builder()
                .id(id).offset(offset).length(length).version(version)
                .deleted(deleted).hash(hash)
                .white(white).black(black).eco(eco).result(result)
                .year(year).event(event).site(site)
                .opening(opening).variation(variation).plyCount(plyCount)
                .whiteElo(whiteElo).blackElo(blackElo)
                .build();
    }

    private String readString(ByteBuffer buffer) {
        int length = Short.toUnsignedInt(buffer.getShort());
        if (length == 0) return "";
        if (length > buffer.remaining()) {
            throw new IllegalStateException("Corrupted index: invalid string length=" + length
                    + " at pos=" + (buffer.position() - 2));
        }
        byte[] bytes = new byte[length];
        buffer.get(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static String readString(DataInputStream dis) throws IOException {
        int length = dis.readUnsignedShort();
        if (length == 0) return "";
        byte[] bytes = new byte[length];
        dis.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static void skipReserved(ByteBuffer buffer) throws IOException {
        if (buffer.remaining() < HEADER_RESERVED_BYTES) {
            throw new IOException("Unexpected EOF while reading index header");
        }
        buffer.position(buffer.position() + HEADER_RESERVED_BYTES);
    }

    private static void skipString(ByteBuffer buffer) {
        int length = Short.toUnsignedInt(buffer.getShort());
        if (length == 0) return;
        if (length > buffer.remaining()) {
            throw new IllegalStateException("Corrupted index: invalid string length=" + length
                    + " at pos=" + (buffer.position() - 2));
        }
        buffer.position(buffer.position() + length);
    }

    /** Пропускает строку в DataInputStream (short length + UTF-8 байты). */
    private static void skipString(DataInputStream dis) throws IOException {
        int length = dis.readUnsignedShort();
        if (length > 0) {
            dis.skipNBytes(length);   // Java 12+, кинет EOFException, если данных меньше
        }
    }

    /**
     * Читает только фиксированные поля записи (id/offset/length/deleted/hash),
     * остальные поля (строки и plyCount) пропускает.
     * Используется, когда нужен только поиск по id / патч флага.
     */
    private GameIndexEntry readEntrySlimFromStream(DataInputStream dis) throws IOException {
        int id = dis.readInt();
        long offset = dis.readLong();
        int length = dis.readInt();
        dis.readInt();                       // version — не нужен
        boolean deleted = dis.readByte() == 1;
        int hash = dis.readInt();

        skipString(dis);                     // white
        skipString(dis);                     // black
        skipString(dis);                     // eco
        skipString(dis);                     // result
        skipString(dis);                     // year
        skipString(dis);                     // event
        skipString(dis);                     // site
        skipString(dis);                     // opening
        skipString(dis);                     // variation
        dis.readInt();                       // plyCount
        skipString(dis);                     // whiteElo
        skipString(dis);                     // blackElo

        return GameIndexEntry.builder()
                .id(id).offset(offset).length(length)
                .deleted(deleted).hash(hash)
                .build();
    }

    private static final class CountingInputStream extends FilterInputStream {
        private long count;
        CountingInputStream(InputStream in) { super(in); }
        @Override public int read() throws IOException {
            int b = super.read();
            if (b >= 0) count++;
            return b;
        }
        @Override public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, len);
            if (n > 0) count += n;
            return n;
        }
        @Override public long skip(long n) throws IOException {
            long skipped = super.skip(n);
            if (skipped > 0) count += skipped;
            return skipped;
        }
        long count() { return count; }
    }
}