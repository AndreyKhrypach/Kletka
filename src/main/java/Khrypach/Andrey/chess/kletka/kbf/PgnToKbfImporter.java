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

import Khrypach.Andrey.chess.kletka.pgn.index.PgnEncodingConverter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Стриминговый импорт PGN → .kbf. Память константная: одна партия в буфере,
 * справочники в HashMap, батч-коммит раз в batchSize партий.
 */
public final class PgnToKbfImporter {

    private static final Logger log = LoggerFactory.getLogger(PgnToKbfImporter.class);

    private PgnToKbfImporter() {
    }

    public record Options(int batchSize, String kletkaVersion, String baseName,
                          boolean analyze, boolean vacuum) {
        public static Options defaults(String kletkaVersion, String baseName) {
            return new Options(10_000, kletkaVersion, baseName, true, false);
        }
    }

    public record Progress(int games, int skipped, long bytesRead, long totalBytes, long elapsedMs,
                           String phase, int step, int steps, String stepName) {

        public Progress(int games, int skipped, long bytesRead, long totalBytes, long elapsedMs) {
            this(games, skipped, bytesRead, totalBytes, elapsedMs, null, 0, 0, null);
        }

        public Progress(int games, int skipped, long bytesRead, long totalBytes, long elapsedMs, String phase) {
            this(games, skipped, bytesRead, totalBytes, elapsedMs, phase, 0, 0, null);
        }

        public double percent() {
            return totalBytes > 0 ? Math.min(100.0, bytesRead * 100.0 / totalBytes) : -1;
        }

        public double gamesPerSecond() {
            return elapsedMs > 0 ? games * 1000.0 / elapsedMs : 0;
        }

        public long etaSeconds() {
            if (elapsedMs <= 0 || bytesRead <= 0 || totalBytes <= 0) return -1;
            double bytesPerSec = bytesRead / (elapsedMs / 1000.0);
            return bytesPerSec > 0 ? (long) ((totalBytes - bytesRead) / bytesPerSec) : -1;
        }
    }

    public interface Listener {
        void onProgress(Progress progress);

        boolean isCancelled();
    }

    public record Result(int imported, int skipped, long bytes, long elapsedMs,
                         Path kbfPath, boolean cancelled) {
    }

    public static Result importFile(Path pgnPath, Path kbfPath, Options options, Listener listener)
            throws IOException {

        if (!Files.exists(pgnPath)) {
            throw new IOException("PGN-файл не найден: " + pgnPath);
        }
        if (Files.exists(kbfPath)) {
            throw new IOException("Файл уже существует: " + kbfPath);
        }

        Options opt = (options == null) ? Options.defaults("2.0.0", baseName(pgnPath)) : options;
        long totalBytes = Files.size(pgnPath);
        long startMs = System.currentTimeMillis();

        int imported = 0;
        int skipped = 0;
        int pending = 0;
        boolean cancelled = false;

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + kbfPath.toAbsolutePath())) {
            KbfSchema.apply(conn);
            KbfSchema.dropIndexes(conn);
            KbfMeta.write(conn, KbfMeta.defaultMeta(opt.kletkaVersion(), opt.baseName()));
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA journal_mode = WAL");
                st.execute("PRAGMA synchronous = OFF");
                st.execute("PRAGMA cache_size = -131072");
            }

            try (KbfWriter writer = new KbfWriter(conn)) {
                writer.loadDictionaries();
                conn.setAutoCommit(false);

                StringBuilder game = new StringBuilder(16 * 1024);
                boolean inGame = false;
                long lastReport = 0;

                try (CountingInputStream cis = new CountingInputStream(
                        new BufferedInputStream(Files.newInputStream(pgnPath), 1 << 16));
                     BufferedReader reader = PgnEncodingConverter.openReader(pgnPath, cis)) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (listener != null && listener.isCancelled()) {
                            cancelled = true;
                            break;
                        }

                        if (line.startsWith("[Event ")) {
                            if (inGame) {
                                if (insertGame(game, writer)) imported++;
                                else skipped++;
                                pending++;
                                if (pending >= opt.batchSize()) {
                                    writer.flush();
                                    conn.commit();
                                    pending = 0;
                                    lastReport = report(listener, imported, skipped, cis.count(),
                                            totalBytes, startMs, lastReport, true);
                                }
                                game.setLength(0);
                            }
                            inGame = true;
                        }

                        if (inGame) {
                            game.append(line).append('\n');
                        }

                        lastReport = report(listener, imported, skipped, cis.count(),
                                totalBytes, startMs, lastReport, false);
                    }

                    if (!cancelled && inGame) {
                        if (insertGame(game, writer)) imported++;
                        else skipped++;
                    }
                }

                if (cancelled) {
                    conn.rollback();
                    conn.setAutoCommit(true);
                    try (Statement st = conn.createStatement()) {
                        st.execute("PRAGMA journal_mode = DELETE");
                    }
                } else {
                    writer.flush();
                    conn.commit();
                    conn.setAutoCommit(true);
                    KbfMeta.setLong(conn, KbfMeta.K_GAMES_TOTAL, imported);
                    KbfMeta.setLong(conn, KbfMeta.K_GAMES_ACTIVE, imported);

                    long elapsed = System.currentTimeMillis() - startMs;
                    if (listener != null) {
                        listener.onProgress(new Progress(imported, skipped, totalBytes, totalBytes, elapsed, "indexes"));
                    }

                    final int importedFinal = imported;
                    final int skippedFinal = skipped;
                    KbfSchema.createIndexes(conn, (index, total, name) -> {
                        if (listener != null) {
                            listener.onProgress(new Progress(importedFinal, skippedFinal,
                                    totalBytes, totalBytes,
                                    System.currentTimeMillis() - startMs, "indexes", index, total, name));
                        }
                    });

                    try (Statement st = conn.createStatement()) {
                        st.execute("PRAGMA journal_mode = DELETE");
                        if (opt.analyze()) {
                            if (listener != null) {
                                listener.onProgress(new Progress(imported, skipped, totalBytes, totalBytes,
                                        System.currentTimeMillis() - startMs, "analyze"));
                            }
                            st.execute("ANALYZE");
                        }
                        if (opt.vacuum()) {
                            if (listener != null) {
                                listener.onProgress(new Progress(imported, skipped, totalBytes, totalBytes,
                                        System.currentTimeMillis() - startMs, "vacuum"));
                            }
                            st.execute("VACUUM");
                        }
                    }
                }
            }
        } catch (SQLException e) {
            deleteBaseFiles(kbfPath);
            throw new IOException("Ошибка импорта: " + e.getMessage(), e);
        }

        long elapsedMs = System.currentTimeMillis() - startMs;

        if (cancelled) {
            deleteBaseFiles(kbfPath);
            log.info("Импорт отменён: {} партий, {} мс", imported, elapsedMs);
            return new Result(0, skipped, 0, elapsedMs, null, true);
        }

        if (listener != null) {
            listener.onProgress(new Progress(imported, skipped, totalBytes, totalBytes, elapsedMs));
        }
        log.info("Импорт завершён: {} партий (пропущено {}), {} байт, {} мс",
                imported, skipped, totalBytes, elapsedMs);
        return new Result(imported, skipped, totalBytes, elapsedMs, kbfPath, false);
    }

    private static boolean insertGame(CharSequence pgn, KbfWriter writer) throws SQLException {
        PgnRecord rec = PgnRecord.parse(pgn.toString());
        if (rec.movesText().isEmpty()) {
            return false;                     // партия без ходов (или мусор) — пропускаем
        }
        writer.insert(rec);
        return true;
    }

    /**
     * Отчёт о прогрессе: принудительно (после коммита батча) либо не чаще раза в 200 мс.
     */
    private static long report(Listener listener, int games, int skipped, long bytesRead,
                               long totalBytes, long startMs, long lastReport, boolean force) {
        if (listener == null) return lastReport;
        long now = System.currentTimeMillis();
        if (!force && now - lastReport < 200) return lastReport;
        listener.onProgress(new Progress(games, skipped, bytesRead, totalBytes, now - startMs));
        return now;
    }

    private static String baseName(Path pgnPath) {
        String name = pgnPath.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static void deleteBaseFiles(Path kbfPath) {
        String name = kbfPath.getFileName().toString();
        for (String suffix : new String[]{"", "-wal", "-shm", "-journal"}) {
            try {
                Files.deleteIfExists(kbfPath.resolveSibling(name + suffix));
            } catch (IOException e) {
                log.warn("Не удалось удалить {}: {}", name + suffix, e.getMessage());
            }
        }
    }

    private static final class CountingInputStream extends FilterInputStream {
        private long count;

        CountingInputStream(InputStream in) {
            super(in);
        }

        @Override
        public int read() throws IOException {
            int b = super.read();
            if (b >= 0) count++;
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, len);
            if (n > 0) count += n;
            return n;
        }

        long count() {
            return count;
        }
    }
}
