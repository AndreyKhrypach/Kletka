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

package Khrypach.Andrey.chess.kletka.kbf;

import com.github.luben.zstd.ZstdInputStream;
import com.github.luben.zstd.ZstdOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * .kba (Kletka Base Archive): VACUUM INTO + zstd поверх .kbf.
 * <p>
 * Заголовок части — 64 байта, little-endian:
 * <pre>
 *   0..3   "KBA1"
 *   4..7   format_version (int)
 *   8      transform (0=none), 9 — flags (bit0 = мультипарт)
 *   10..11 reserved
 *   12..19 uncompressed_size (long) — размер НЕсжатых данных этой части
 *   20..51 sha256 несжатых данных этой части (32)
 *   52..55 part_index (0 = base.kba), 56..59 part_count
 *   60..63 reserved
 * </pre>
 * Мультипарт: base.kba, base.kba.001, base.kba.002… — независимые части
 * (свой заголовок и свой zstd-фрейм на каждую), распаковка идёт по порядку.
 * Индексы базы в архив не снимаются.
 */
public final class KbaArchive {

    private static final Logger log = LoggerFactory.getLogger(KbaArchive.class);

    public static final byte[] MAGIC = {'K', 'B', 'A', '1'};
    public static final int FORMAT_VERSION = 1;
    public static final int HEADER_SIZE = 64;
    public static final int TRANSFORM_NONE = 0;

    /** zstd-22, один поток (детерминированно); LDM включается только с уровня 20. */
    public static final int DEFAULT_LEVEL = 22;
    public static final int DEFAULT_LONG = 27;
    public static final int LDM_MIN_LEVEL = 20;

    /** Лимит размера части (уже сжатый файл): 2 GiB − 32 MiB — предел GitHub на файл. */
    public static final long DEFAULT_PART_LIMIT = 2L * 1024 * 1024 * 1024 - 32L * 1024 * 1024;

    private static final int FLAG_MULTIPART = 1;
    private static final int IO_BUFFER = 1 << 20;

    private KbaArchive() {
    }

    public record Header(int formatVersion, int transform, long uncompressedSize, byte[] sha256,
                         int partIndex, int partCount, int flags) {

        public boolean multipart() {
            return partCount > 1;
        }
    }

    public record Progress(long bytes, long totalBytes, long elapsedMs, String phase) {
        public Progress(long bytes, long totalBytes, long elapsedMs) {
            this(bytes, totalBytes, elapsedMs, null);
        }

        public double percent() {
            return totalBytes > 0 ? Math.min(100.0, bytes * 100.0 / totalBytes) : -1;
        }
    }

    public interface Listener {
        void onProgress(Progress progress);

        boolean isCancelled();
    }

    public record PackResult(Path kbaPath, long kbfSize, long kbaSize, byte[] sha256,
                             long elapsedMs, boolean cancelled, int parts) {
    }

    public record UnpackResult(Path kbfPath, long kbfSize, long elapsedMs, boolean cancelled) {
    }

    // ========== УПАКОВКА ==========

    public static PackResult pack(Path kbf, Path kba, int level, Listener listener) throws IOException {
        return pack(kbf, kba, level, DEFAULT_PART_LIMIT, listener);
    }

    /**
     * @param partLimit лимит размера ОДНОЙ ЧАСТИ по сжатым байтам; часть закрывается,
     *                  как только файл подошёл к лимиту. Если весь архив влезает — одна часть.
     */
    public static PackResult pack(Path kbf, Path kba, int level, long partLimit, Listener listener)
            throws IOException {

        if (!Files.exists(kbf)) {
            throw new IOException("Файл не найден: " + kbf);
        }
        if (KbfFormat.isKbfPath(kba)) {
            throw new IOException("Целевой файл должен иметь расширение .kba: " + kba);
        }

        long startMs = System.currentTimeMillis();
        Path vacuumed = kba.resolveSibling(kba.getFileName() + ".vacuum");
        boolean cancelled = false;

        try {
            deleteQuietly(vacuumed);

            if (listener != null) {
                listener.onProgress(new Progress(0, Files.size(kbf), 0, "vacuum"));
            }
            vacuumInto(kbf, vacuumed);

            long total = Files.size(vacuumed);
            long limit = Math.max(1024, partLimit);
            boolean ldm = level >= LDM_MIN_LEVEL;

            List<Header> headers = new ArrayList<>();
            long kbaSize = 0;
            MessageDigest mdTotal = sha256();
            long remaining = total;
            int index = 0;

            try (InputStream in = new BufferedInputStream(Files.newInputStream(vacuumed), IO_BUFFER)) {

                while (remaining > 0 && !cancelled) {
                    Path part = partPath(kba, index);
                    MessageDigest mdPart = sha256();
                    long partBytes = 0;

                    try {
                        try (CountingOutputStream fout = new CountingOutputStream(
                                new BufferedOutputStream(Files.newOutputStream(part,
                                        StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                                        StandardOpenOption.TRUNCATE_EXISTING), IO_BUFFER))) {

                            fout.write(new byte[HEADER_SIZE]);

                            try (ZstdOutputStream zout = new ZstdOutputStream(fout, level)) {
                                if (ldm) zout.setLong(DEFAULT_LONG);

                                byte[] buf = new byte[IO_BUFFER];
                                long lastReport = 0;
                                // при маленьком лимите части читаем мелкими кусками,
                                // иначе граница части «проскакивает» за один read()
                                int readChunk = (int) Math.min(IO_BUFFER, Math.max(4096L, limit));

                                while (remaining > 0) {
                                    if (listener != null && listener.isCancelled()) {
                                        cancelled = true;
                                        break;
                                    }
                                    int n = in.read(buf, 0, (int) Math.min(readChunk, remaining));
                                    if (n <= 0) break;

                                    mdPart.update(buf, 0, n);
                                    mdTotal.update(buf, 0, n);
                                    zout.write(buf, 0, n);
                                    remaining -= n;
                                    partBytes += n;

                                    long now = System.currentTimeMillis();
                                    if (listener != null && now - lastReport >= 200) {
                                        lastReport = now;
                                        listener.onProgress(new Progress(total - remaining, total,
                                                now - startMs, "compress"));
                                    }
                                    // часть закрываем, когда сжатый файл упёрся в лимит
                                    if (fout.count() >= limit && remaining > 0) break;
                                }
                            }
                        }

                        headers.add(new Header(FORMAT_VERSION, TRANSFORM_NONE, partBytes,
                                mdPart.digest(), index, 0, 0));   // partCount/флаги — после цикла
                        kbaSize += Files.size(part);

                    } catch (IOException e) {
                        deletePartsFrom(kba, index);
                        throw e;
                    }
                    index++;
                }
            }

            int partCount = headers.size();
            if (cancelled) {
                deletePartsFrom(kba, 0);
                return new PackResult(null, total, 0, new byte[32],
                        System.currentTimeMillis() - startMs, true, 0);
            }

            int flags = partCount > 1 ? FLAG_MULTIPART : 0;
            for (int i = 0; i < partCount; i++) {
                Header h = headers.get(i);
                writeHeader(partPath(kba, i), new Header(h.formatVersion(), h.transform(),
                        h.uncompressedSize(), h.sha256(), i, partCount, flags));
            }
            for (int i = partCount; i < 1000; i++) {
                Path stale = partPath(kba, i);
                if (!Files.exists(stale)) break;
                Files.deleteIfExists(stale);
            }

            long elapsed = System.currentTimeMillis() - startMs;
            log.info("Упаковано: {} → {} ({} частей, {} байт, {} мс)",
                    kbf.getFileName(), kba.getFileName(), partCount, total, elapsed);
            return new PackResult(kba, total, kbaSize, mdTotal.digest(), elapsed, false, partCount);

        } finally {
            deleteQuietly(vacuumed);
        }
    }

    /** VACUUM INTO: компактная копия базы (без свободных страниц), индексы сохраняются. */
    private static void vacuumInto(Path kbf, Path target) throws IOException {
        String path = target.toAbsolutePath().toString().replace("'", "''");
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + kbf.toAbsolutePath());
             Statement st = conn.createStatement()) {
            st.execute("VACUUM INTO '" + path + "'");
        } catch (SQLException e) {
            deleteQuietly(target);
            throw new IOException("VACUUM INTO не удался: " + e.getMessage(), e);
        }
    }

    // ========== РАСПАКОВКА ==========

    public static UnpackResult unpack(Path kba, Path kbf, Listener listener) throws IOException {
        Path base = basePartPath(kba);
        if (!Files.exists(base)) {
            throw new IOException("Файл не найден: " + base);
        }

        Header first = readHeader(base);
        if (first.transform() != TRANSFORM_NONE) {
            throw new IOException("Неподдерживаемый transform=" + first.transform()
                    + " в " + base.getFileName());
        }

        int partCount = Math.max(1, first.partCount());
        List<Path> parts = new ArrayList<>(partCount);
        parts.add(base);
        for (int i = 1; i < partCount; i++) {
            Path p = partPath(base, i);
            if (!Files.exists(p)) {
                throw new IOException("Не найдена часть архива: " + p.getFileName());
            }
            parts.add(p);
        }

        long total = 0;
        for (Path p : parts) {
            total += readHeader(p).uncompressedSize();
        }

        long startMs = System.currentTimeMillis();
        Path out = kbf.resolveSibling(kbf.getFileName() + ".part");
        boolean cancelled = false;
        long written = 0;

        try {
            try (OutputStream os = new BufferedOutputStream(Files.newOutputStream(out,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING), IO_BUFFER)) {

                byte[] buf = new byte[IO_BUFFER];

                for (int i = 0; i < parts.size() && !cancelled; i++) {
                    Path part = parts.get(i);
                    Header h = readHeader(part);
                    if (h.partIndex() != i) {
                        throw new IOException("Нарушен порядок частей архива: " + part.getFileName());
                    }

                    MessageDigest md = sha256();
                    long partBytes = 0;
                    long lastReport = 0;

                    try (InputStream zin = new ZstdInputStream(
                            new BufferedInputStream(skipHeader(Files.newInputStream(part)), IO_BUFFER))) {
                        int n;
                        while ((n = zin.read(buf)) > 0) {
                            if (listener != null && listener.isCancelled()) {
                                cancelled = true;
                                break;
                            }
                            md.update(buf, 0, n);
                            os.write(buf, 0, n);
                            partBytes += n;
                            written += n;

                            long now = System.currentTimeMillis();
                            if (listener != null && now - lastReport >= 200) {
                                lastReport = now;
                                listener.onProgress(new Progress(written, total, now - startMs, "unpack"));
                            }
                        }
                    }

                    if (cancelled) break;

                    if (partBytes != h.uncompressedSize()) {
                        throw new IOException("Размер части " + part.getFileName() + " (" + partBytes
                                + ") не совпадает с заголовком (" + h.uncompressedSize() + ")");
                    }
                    if (!Arrays.equals(md.digest(), h.sha256())) {
                        throw new IOException("Контрольная сумма sha256 не совпадает: часть "
                                + part.getFileName() + " повреждена");
                    }
                }
            }
        } catch (IOException e) {
            deleteQuietly(out);
            throw e;
        }

        if (cancelled) {
            deleteQuietly(out);
            return new UnpackResult(null, 0, System.currentTimeMillis() - startMs, true);
        }

        Files.move(out, kbf, StandardCopyOption.REPLACE_EXISTING);
        long elapsed = System.currentTimeMillis() - startMs;
        log.info("Распаковано: {} ({} байт, {} частей, {} мс)",
                kbf.getFileName(), written, parts.size(), elapsed);
        return new UnpackResult(kbf, written, elapsed, false);
    }

    // ========== ЧАСТИ / ИНФОРМАЦИЯ ==========

    /** base.kba.001 → base.kba (можно указать любую часть). */
    public static Path basePartPath(Path kba) {
        String name = kba.getFileName().toString();
        int dot = name.lastIndexOf('.');
        if (dot > 0 && name.substring(dot + 1).matches("\\d{3}")) {
            String base = name.substring(0, dot);
            Path parent = kba.getParent();
            return parent == null ? Path.of(base) : parent.resolve(base);
        }
        return kba;
    }

    public static Path partPath(Path base, int index) {
        if (index == 0) return base;
        String name = String.format("%s.%03d", base.getFileName(), index);
        Path parent = base.getParent();
        return parent == null ? Path.of(name) : parent.resolve(name);
    }

    /** Существующие части архива по порядку. */
    public static List<Path> parts(Path kba) {
        Path base = basePartPath(kba);
        if (!Files.exists(base)) return List.of();

        int count;
        try {
            count = Math.max(1, readHeader(base).partCount());
        } catch (IOException e) {
            return List.of();
        }

        List<Path> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            Path p = partPath(base, i);
            if (Files.exists(p)) out.add(p);
        }
        return out;
    }

    /** Полный несжатый размер архива (сумма частей). */
    public static long uncompressedSize(Path kba) throws IOException {
        long total = 0;
        for (Path p : parts(kba)) {
            total += readHeader(p).uncompressedSize();
        }
        return total;
    }

    // ========== ЗАГОЛОВОК ==========

    public static Header readHeader(Path kba) throws IOException {
        byte[] raw = new byte[HEADER_SIZE];
        try (InputStream in = Files.newInputStream(kba)) {
            int n = in.readNBytes(raw, 0, HEADER_SIZE);
            if (n < HEADER_SIZE) {
                throw new IOException("Файл слишком короткий для KBA: " + kba.getFileName());
            }
        }
        return decodeHeader(raw, kba);
    }

    private static Header decodeHeader(byte[] raw, Path src) throws IOException {
        if (!Arrays.equals(Arrays.copyOfRange(raw, 0, 4), MAGIC)) {
            throw new IOException("Не KBA-архив (нет магии KBA1): " + src.getFileName());
        }
        ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        bb.position(4);
        int version = bb.getInt();
        if (version > FORMAT_VERSION) {
            throw new IOException("Архив создан более новой версией KBA: v" + version
                    + ", поддерживается до v" + FORMAT_VERSION);
        }
        byte transform = bb.get();
        int flags = bb.get() & 0xFF;
        bb.position(12);
        long size = bb.getLong();
        byte[] sha = new byte[32];
        bb.get(sha);
        int partIndex = bb.getInt();
        int partCount = bb.getInt();
        if (partCount < 1) partCount = 1;

        return new Header(version, transform, size, sha, partIndex, partCount, flags);
    }

    private static byte[] encodeHeader(Header header) {
        ByteBuffer bb = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        bb.put(MAGIC);
        bb.putInt(header.formatVersion());
        bb.put((byte) header.transform());
        bb.put((byte) header.flags());
        bb.put((byte) 0);
        bb.put((byte) 0);
        bb.putLong(header.uncompressedSize());
        bb.put(header.sha256());
        bb.putInt(header.partIndex());
        bb.putInt(header.partCount());
        bb.putInt(0);
        return bb.array();
    }

    private static void writeHeader(Path part, Header header) throws IOException {
        try (FileChannel ch = FileChannel.open(part, StandardOpenOption.WRITE)) {
            ch.write(ByteBuffer.wrap(encodeHeader(header)), 0);
            ch.force(false);
        }
    }

    // ========== СЛУЖЕБНОЕ ==========

    private static InputStream skipHeader(InputStream in) throws IOException {
        in.skipNBytes(HEADER_SIZE);
        return in;
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void deletePartsFrom(Path base, int fromIndex) {
        deleteQuietly(partPath(base, fromIndex));
        for (int i = fromIndex + 1; i < 1000; i++) {
            Path p = partPath(base, i);
            if (!Files.exists(p)) break;
            deleteQuietly(p);
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
        }
    }

    /** Считает байты, реально ушедшие в файл (сплит по сжатому размеру). */
    private static final class CountingOutputStream extends OutputStream {
        private final OutputStream out;
        private long count;

        CountingOutputStream(OutputStream out) {
            this.out = out;
        }

        @Override
        public void write(int b) throws IOException {
            out.write(b);
            count++;
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            out.write(b, off, len);
            count += len;
        }

        @Override
        public void flush() throws IOException {
            out.flush();
        }

        @Override
        public void close() throws IOException {
            out.close();
        }

        long count() {
            return count;
        }
    }
}