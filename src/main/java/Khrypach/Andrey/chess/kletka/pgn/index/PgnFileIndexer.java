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

package Khrypach.Andrey.chess.kletka.pgn.index;

import Khrypach.Andrey.chess.kletka.database.parser.PgnParser;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageManager;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.BinaryIndexConstants;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.BinaryIndexHeader;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.BinaryIndexWriter;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.LightGameEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.model.GameIndexEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.model.IndexingProgress;
import Khrypach.Andrey.chess.kletka.pgn.index.model.PgnIndex;
import Khrypach.Andrey.chess.kletka.pgn.index.util.HashUtils;
import lombok.Getter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.zip.CRC32;

import static Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys.*;

public class PgnFileIndexer {
    private static final Logger log = LoggerFactory.getLogger(PgnFileIndexer.class);

    private static final byte[] EVENT_PREFIX = "[Event ".getBytes(StandardCharsets.US_ASCII);

    private final LanguageManager lang = LanguageManager.getInstance();
    private static final int READ_BUF = 256 * 1024;

    @Getter
    private final PgnParser pgnParser;

    private final Map<String, String> eloIntern = new HashMap<>();

    public PgnFileIndexer() {
        this.pgnParser = new PgnParser();
    }

    private static boolean startsWith(byte[] arr, int off) {
        if (arr.length - off < EVENT_PREFIX.length) return false;
        for (int i = 0; i < EVENT_PREFIX.length; i++) {
            if (arr[off + i] != EVENT_PREFIX[i]) return false;
        }
        return true;
    }

    private GameIndexEntry parseGameBuffer(String gameContent, int gameId, long byteOffset, long endByte) {
        try {
            Map<String, String> headers = HeaderOnlyParser.parseHeaders(gameContent);
            boolean deleted = false;
            String deletedStr = headers.getOrDefault("Deleted", "false");
            if (" true".equals(deletedStr) || "true".equals(deletedStr)) deleted = true;

            String result = headers.getOrDefault("Result", "*");
            int contentHash = HashUtils.hashString(gameContent);
            int lengthBytes = (int) (endByte - byteOffset);

            int plyCount = parsePlyCount(headers.get("PlyCount"));
            if (plyCount <= 0) {
                plyCount = countPliesFromBody(gameContent);
            }

            return GameIndexEntry.builder()
                    .id(gameId).offset(byteOffset).length(lengthBytes).version(1)
                    .deleted(deleted).hash(contentHash)
                    .white(headers.getOrDefault("White", ""))
                    .black(headers.getOrDefault("Black", ""))
                    .eco(headers.getOrDefault("ECO", ""))
                    .result(result)
                    .year(extractYear(headers.get("Date")))
                    .event(headers.getOrDefault("Event", ""))
                    .site(headers.getOrDefault("Site", ""))
                    .opening(headers.getOrDefault("Opening", ""))
                    .variation(headers.getOrDefault("Variation", ""))
                    .plyCount(plyCount)
                    .whiteElo(internElo(headers.get("WhiteElo")))
                    .blackElo(internElo(headers.get("BlackElo")))
                    .build();
        } catch (Exception e) {
            log.error("Failed to parse game at byte offset {}: {}", byteOffset, e.getMessage());
            return null;
        }
    }

    private String extractYear(String date) {
        if (date == null || date.isEmpty()) return "";
        try {
            if (date.contains(".")) {
                String[] p = date.split("\\.");
                if (p.length >= 1) return p[0];
            }
            if (date.contains("-")) {
                String[] p = date.split("-");
                if (p.length >= 1) return p[0];
            }
            if (date.length() >= 4
                    && Character.isDigit(date.charAt(0)) && Character.isDigit(date.charAt(1))
                    && Character.isDigit(date.charAt(2)) && Character.isDigit(date.charAt(3))) {
                return date.substring(0, 4);
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private int parsePlyCount(String plyCount) {
        if (plyCount == null || plyCount.isEmpty()) return 0;
        try {
            return Integer.parseInt(plyCount);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Полуходы основной линии по телу партии. Без regex — посимвольный скан.
     * Комментарии {…}, варианты (…) с вложенностью, NAG $N, номера ходов и результат пропускаются.
     */
    private int countPliesFromBody(String gameContent) {
        if (gameContent == null || gameContent.isEmpty()) return 0;

        int lastBracket = gameContent.lastIndexOf(']');
        if (lastBracket < 0) return 0;

        int n = gameContent.length();
        int i = lastBracket + 1;
        int plies = 0;

        while (i < n) {
            char c = gameContent.charAt(i);

            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }

            if (c == '{') {                            // комментарий
                int end = gameContent.indexOf('}', i + 1);
                i = (end < 0) ? n : end + 1;
                continue;
            }

            if (c == '(') {                            // вариант, с вложенностью
                int depth = 1;
                i++;
                while (i < n && depth > 0) {
                    char d = gameContent.charAt(i);
                    if (d == '{') {
                        int end = gameContent.indexOf('}', i + 1);
                        i = (end < 0) ? n : end + 1;
                        continue;
                    }
                    if (d == '(') depth++;
                    else if (d == ')') depth--;
                    i++;
                }
                continue;
            }

            if (c == '$') {                            // NAG
                do i++;
                while (i < n && Character.isDigit(gameContent.charAt(i)));
                continue;
            }

            int start = i;
            while (i < n && !Character.isWhitespace(gameContent.charAt(i))) i++;

            // номера ходов ("1.", "35..."), результат ("1-0", "1/2-1/2", "*") — начинаются с цифры/звёздочки
            if (Character.isDigit(c) || c == '*') continue;

            // отрезаем суффиксы +, #, !, ?
            int end = i;
            while (end > start) {
                char t = gameContent.charAt(end - 1);
                if (t == '+' || t == '#' || t == '!' || t == '?') end--;
                else break;
            }
            if (end <= start) continue;

            char first = gameContent.charAt(start);
            char last = gameContent.charAt(end - 1);

            boolean isSan;
            if (first == 'O' || first == '0') {
                isSan = (end - start) >= 3;            // O-O, O-O-O
            } else if ((first >= 'a' && first <= 'h')
                    || first == 'K' || first == 'Q' || first == 'R' || first == 'B' || first == 'N') {
                isSan = Character.isDigit(last)        // клетка назначения: e4, Nxd4, R1a3
                        || (end - start >= 3 && gameContent.charAt(end - 2) == '='); // e8=Q
            } else {
                isSan = false;
            }

            if (isSan) plies++;
        }
        return plies;
    }

    private String internElo(String v) {
        String n = LightGameEntry.normalizeElo(v);
        String cached = eloIntern.get(n);
        if (cached != null) return cached;
        eloIntern.put(n, n);
        return n;
    }

    /**
     * Потоковая индексация: ОДИН проход по PGN, запись .klt напрямую.
     * Память: буферы чтения/записи + long[] смещений (8 байт на партию).
     */
    public PgnIndex indexFileStreaming(Path pgnPath, Path kltPath,
                                       Consumer<IndexingProgress> progressCallback) throws IOException {
        log.info("Streaming indexing of: {}", pgnPath);
        if (!Files.exists(pgnPath)) throw new IOException("PGN file not found: " + pgnPath);

        final long fileSize = Files.size(pgnPath);
        final long pgnMtime = Files.getLastModifiedTime(pgnPath).toMillis();
        final int OUT_BUF = 1 << 20;

        Path tmpIndex = kltPath.getParent().resolve(kltPath.getFileName() + ".tmp");

        if (progressCallback != null) {
            progressCallback.accept(IndexingProgress.builder()
                    .status(lang.get(INDEXING_STATUS_SCANNING_FILE)).totalBytes(fileSize).build());
        }

        CRC32 crc = new CRC32();
        eloIntern.clear();

        EntryWriter writer;
        long dataSize;

        try (FileOutputStream fos = new FileOutputStream(tmpIndex.toFile());
             BufferedOutputStream bos = new BufferedOutputStream(fos, OUT_BUF);
             DataOutputStream dos = new DataOutputStream(bos)) {

            dos.write(new byte[BinaryIndexConstants.HEADER_SIZE]);   // заглушка заголовка

            writer = new EntryWriter(dos);

            try (InputStream in = new BufferedInputStream(Files.newInputStream(pgnPath), READ_BUF))  {
                byte[] buf = new byte[READ_BUF];
                int bufLen;
                long bytesConsumed = 0;
                long lineStartByte = 0;
                ByteArrayOutputStream lineBytes = new ByteArrayOutputStream(256);
                long gameStartByte = -1;
                StringBuilder gameBuffer = new StringBuilder(16 * 1024);
                boolean inGame = false;
                boolean firstLine = true;
                int lastPercent = -1;

                while ((bufLen = in.read(buf)) != -1) {
                    crc.update(buf, 0, bufLen);                 // CRC32 в том же проходе

                    for (int i = 0; i < bufLen; i++) {
                        byte b = buf[i];
                        bytesConsumed++;

                        if (b == '\n') {
                            byte[] rawLine = lineBytes.toByteArray();
                            lineBytes.reset();

                            int end = rawLine.length;
                            if (end > 0 && rawLine[end - 1] == '\r') end--;

                            int start = 0;
                            if (firstLine && end >= 3
                                    && (rawLine[0] & 0xFF) == 0xEF
                                    && (rawLine[1] & 0xFF) == 0xBB
                                    && (rawLine[2] & 0xFF) == 0xBF) {
                                start = 3;
                            }
                            firstLine = false;

                            boolean isEventStart = startsWith(rawLine, start);
                            String decoded = (isEventStart || inGame)
                                    ? new String(rawLine, start, end - start, StandardCharsets.UTF_8)
                                    : null;

                            if (isEventStart) {
                                if (inGame && !gameBuffer.isEmpty()) {
                                    writer.writeGame(gameBuffer.toString(), gameStartByte, lineStartByte);
                                }
                                gameBuffer.setLength(0);
                                gameStartByte = lineStartByte;
                                inGame = true;
                                gameBuffer.append(decoded).append('\n');
                            } else if (inGame) {
                                gameBuffer.append(decoded).append('\n');
                            }

                            lineStartByte = bytesConsumed;
                        } else {
                            lineBytes.write(b);
                        }
                    }

                    if (progressCallback != null && fileSize > 0) {
                        int percent = (int) (bytesConsumed * 100 / fileSize);
                        if (percent >= lastPercent + 2) {
                            lastPercent = percent;
                            progressCallback.accept(IndexingProgress.builder()
                                    .totalGames(writer.entryCount)
                                    .processedGames(writer.entryCount)
                                    .bytesProcessed(bytesConsumed)
                                    .totalBytes(fileSize)
                                    .status(String.format(lang.get(INDEXING_STATUS_PROCESSED),
                                            writer.entryCount, writer.entryCount))
                                    .build());
                        }
                    }
                }

                // хвост файла без '\n'
                if (lineBytes.size() > 0 && inGame) {
                    byte[] rawLine = lineBytes.toByteArray();
                    int end = rawLine.length;
                    if (end > 0 && rawLine[end - 1] == '\r') end--;
                    int start = 0;
                    if (firstLine && end >= 3
                            && (rawLine[0] & 0xFF) == 0xEF
                            && (rawLine[1] & 0xFF) == 0xBB
                            && (rawLine[2] & 0xFF) == 0xBF) {
                        start = 3;
                    }
                    if (end > start) {
                        gameBuffer.append(new String(rawLine, start, end - start, StandardCharsets.UTF_8))
                                .append('\n');
                    }
                }

                // последняя партия
                if (inGame && !gameBuffer.isEmpty()) {
                    writer.writeGame(gameBuffer.toString(), gameStartByte, bytesConsumed);
                }
            }
            dos.flush();
            dataSize = Files.size(tmpIndex) - BinaryIndexConstants.HEADER_SIZE;

            BinaryIndexHeader header = new BinaryIndexHeader(
                    BinaryIndexConstants.MAGIC, BinaryIndexConstants.VERSION,
                    writer.entryCount, writer.activeCount,
                    fileSize, String.format("%08x", crc.getValue()), pgnMtime, dataSize);

            ByteArrayOutputStream hb = new ByteArrayOutputStream(BinaryIndexConstants.HEADER_SIZE);
            DataOutputStream hdos = new DataOutputStream(hb);
            header.write(hdos);
            hdos.flush();

            FileChannel ch = fos.getChannel();
            ch.position(0);
            BinaryIndexWriter.writeFully(ch, ByteBuffer.wrap(hb.toByteArray()));
            ch.force(false);
        }
        try {
            Files.move(tmpIndex, kltPath, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmpIndex, kltPath, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmpIndex);
        }

        if (progressCallback != null) {
            progressCallback.accept(IndexingProgress.builder()
                    .totalGames(writer.entryCount).processedGames(writer.entryCount)
                    .status(String.format(lang.get(INDEXING_STATUS_COMPLETE), writer.entryCount)).build());
        }

        return PgnIndex.builder()
                .version(PgnIndex.FORMAT_VERSION)
                .fileHash(String.format("%08x", crc.getValue()))
                .fileSize(fileSize)
                .gameCount(writer.entryCount)
                .activeCount(writer.activeCount)
                .entries(new ArrayList<>())
                .build();
    }

    private final class EntryWriter {
        private final DataOutputStream dos;
        private int entryCount = 0;
        private int activeCount = 0;

        EntryWriter(DataOutputStream dos) { this.dos = dos; }

        void writeGame(String gameContent, long byteOffset, long endByte) throws IOException {
            GameIndexEntry entry = parseGameBuffer(gameContent, entryCount + 1, byteOffset, endByte);
            if (entry == null) return;
            BinaryIndexWriter.writeEntry(dos, entry);
            entryCount++;
            if (!entry.isDeleted()) activeCount++;
        }
    }
}