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

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Решение «открывать .pgn как PGN или конвертировать в .kbf».
 * Порог: размер > 2 GiB ИЛИ число партий > 1.5 млн (иначе light-записи .klt не влезают в heap).
 */
public final class PgnImportPlanner {

    private PgnImportPlanner() {
    }

    public static final long SIZE_THRESHOLD_BYTES = 2L * 1024 * 1024 * 1024;   // 2 GiB
    public static final long GAMES_THRESHOLD = 1_500_000L;

    public record Decision(boolean convert, long sizeBytes, long estimatedGames) {
    }

    public static Decision decide(Path pgnPath) throws IOException {
        return decide(pgnPath, SIZE_THRESHOLD_BYTES, GAMES_THRESHOLD);
    }

    public static Decision decide(Path pgnPath, long sizeThresholdBytes, long gamesThreshold) throws IOException {
        if (!Files.exists(pgnPath)) {
            throw new IOException("Файл не найден: " + pgnPath);
        }
        long size = Files.size(pgnPath);
        if (size > sizeThresholdBytes) {
            return new Decision(true, size, -1);       // размер уже решает — не тратим время на подсчёт
        }
        long games = estimateGames(pgnPath, gamesThreshold);
        return new Decision(games > gamesThreshold, size, games);
    }

    /** Потоковый подсчёт партий по строкам "[Event " (ранний выход при превышении порога). */
    public static long estimateGames(Path pgnPath) throws IOException {
        return estimateGames(pgnPath, Long.MAX_VALUE);
    }

    public static long estimateGames(Path pgnPath, long earlyExitAbove) throws IOException {
        final byte[] needle = "[Event ".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        long count = 0;
        boolean lineStart = true;
        int matched = 0;

        byte[] buf = new byte[64 * 1024];
        try (InputStream in = new BufferedInputStream(Files.newInputStream(pgnPath), 1 << 16)) {
            int n;
            while ((n = in.read(buf)) > 0) {
                for (int i = 0; i < n; i++) {
                    byte b = buf[i];
                    if (lineStart && b == needle[matched]) {
                        matched++;
                        if (matched == needle.length) {
                            count++;
                            matched = 0;
                            lineStart = false;
                            if (count > earlyExitAbove) {
                                return count;
                            }
                        }
                        continue;
                    }
                    matched = 0;
                    lineStart = (b == '\n' || b == '\r');
                }
            }
        }
        return count;
    }
}
