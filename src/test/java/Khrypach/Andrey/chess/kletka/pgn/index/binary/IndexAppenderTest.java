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
import Khrypach.Andrey.chess.kletka.pgn.index.model.PgnIndex;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("IndexAppender - Append-only дозапись в .klt")
class IndexAppenderTest {

    @TempDir
    Path tempDir;

    private Path pgn;
    private Path klt;

    @BeforeEach
    void setUp() throws IOException {
        pgn = tempDir.resolve("test.pgn");
        Files.writeString(pgn, "1. e4 e5", StandardCharsets.UTF_8);

        klt = tempDir.resolve("test.klt");
        writeKlt(klt, List.of(entry(1, false), entry(2, false)));
    }

    // ============================================================
    // 1. open()
    // ============================================================

    @Nested
    @DisplayName("open() - Открытие индекса")
    class OpenTests {

        @Test
        @DisplayName("nextId() должен быть entryCount + 1")
        void shouldReturnNextIdAsEntryCountPlusOne() throws IOException {
            try (IndexAppender appender = IndexAppender.open(klt)) {
                assertThat(appender.nextId()).isEqualTo(3);
            }
        }

        @Test
        @DisplayName("Должен выбрасывать IOException если файл индекса отсутствует")
        void shouldThrowWhenIndexMissing() {
            Path missing = tempDir.resolve("missing.klt");
            assertThatThrownBy(() -> IndexAppender.open(missing))
                    .isInstanceOf(IOException.class);
        }

        @Test
        @DisplayName("Должен выбрасывать IOException при повреждённом индексе")
        void shouldThrowWhenIndexCorrupted() throws IOException {
            Path corrupt = tempDir.resolve("corrupt.klt");
            Files.writeString(corrupt, "not an index", StandardCharsets.UTF_8);

            assertThatThrownBy(() -> IndexAppender.open(corrupt))
                    .isInstanceOf(IOException.class);
        }

        @Test
        @DisplayName("Должен вычислять dataSize из размера файла, если в заголовке 0")
        void shouldFallbackToChannelSizeWhenDataSizeIsZero() throws IOException {
            patchHeader(klt, 40, ByteBuffer.allocate(Long.BYTES));   // dataSize = 0

            try (IndexAppender appender = IndexAppender.open(klt)) {
                assertThat(appender.nextId()).isEqualTo(3);
                appender.append(entry(3, false));
                appender.commit(pgn);
            }

            PgnIndex read = new BinaryIndexReader().read(klt);
            assertThat(read.getGameCount()).isEqualTo(3);
            assertThat(read.getEntries().get(2).getId()).isEqualTo(3);
        }
    }

    // ============================================================
    // 2. append()
    // ============================================================

    @Nested
    @DisplayName("append() - Дозапись записей")
    class AppendTests {

        @Test
        @DisplayName("Должен увеличивать entryCount/activeCount и nextId()")
        void shouldIncreaseCounts() throws IOException {
            try (IndexAppender appender = IndexAppender.open(klt)) {
                assertThat(appender.nextId()).isEqualTo(3);

                appender.append(entry(3, false));

                assertThat(appender.nextId()).isEqualTo(4);
                appender.commit(pgn);
            }

            BinaryIndexHeader header = new BinaryIndexReader().readHeader(klt);
            assertThat(header.entryCount()).isEqualTo(3);
            assertThat(header.activeCount()).isEqualTo(3);
        }

        @Test
        @DisplayName("Удалённая запись не увеличивает activeCount")
        void deletedEntryShouldNotIncreaseActiveCount() throws IOException {
            try (IndexAppender appender = IndexAppender.open(klt)) {
                appender.append(entry(3, true));
                appender.commit(pgn);
            }

            BinaryIndexHeader header = new BinaryIndexReader().readHeader(klt);
            assertThat(header.entryCount()).isEqualTo(3);
            assertThat(header.activeCount()).isEqualTo(2);
        }

        @Test
        @DisplayName("Должен корректно дозаписывать несколько записей подряд")
        void shouldAppendMultipleEntries() throws IOException {
            try (IndexAppender appender = IndexAppender.open(klt)) {
                appender.append(entry(3, false));
                appender.append(entry(4, true));
                appender.append(entry(5, false));
                appender.commit(pgn);
            }

            BinaryIndexHeader header = new BinaryIndexReader().readHeader(klt);
            assertThat(header.entryCount()).isEqualTo(5);
            assertThat(header.activeCount()).isEqualTo(4);
        }

        @Test
        @DisplayName("Без commit() заголовок не меняется")
        void appendWithoutCommitShouldNotUpdateHeader() throws IOException {
            long sizeBefore = Files.size(klt);

            try (IndexAppender appender = IndexAppender.open(klt)) {
                appender.append(entry(3, false));
                // commit() не вызываем
            }

            BinaryIndexHeader header = new BinaryIndexReader().readHeader(klt);
            assertThat(header.entryCount()).isEqualTo(2);
            assertThat(header.activeCount()).isEqualTo(2);
            assertThat(Files.size(klt)).isGreaterThan(sizeBefore);
        }

        @Test
        @DisplayName("Должен выбрасывать IOException при append после close()")
        void shouldThrowWhenAppendingAfterClose() throws IOException {
            IndexAppender appender = IndexAppender.open(klt);
            appender.close();

            assertThatThrownBy(() -> appender.append(entry(3, false)))
                    .isInstanceOf(IOException.class);
        }
    }

    // ============================================================
    // 3. commit()
    // ============================================================

    @Nested
    @DisplayName("commit() - Перезапись заголовка")
    class CommitTests {

        @Test
        @DisplayName("Должен записывать корректные метаданные")
        void shouldWriteCorrectHeader() throws IOException {
            try (IndexAppender appender = IndexAppender.open(klt)) {
                appender.append(entry(3, false));
                appender.commit(pgn);
            }

            BinaryIndexHeader header = new BinaryIndexReader().readHeader(klt);

            assertThat(header.magic()).isEqualTo(BinaryIndexConstants.MAGIC);
            assertThat(header.version()).isEqualTo(BinaryIndexConstants.VERSION);
            assertThat(header.entryCount()).isEqualTo(3);
            assertThat(header.activeCount()).isEqualTo(3);
            assertThat(header.fileSize()).isEqualTo(Files.size(pgn));
            assertThat(header.timestamp()).isEqualTo(Files.getLastModifiedTime(pgn).toMillis());
            assertThat(header.dataSize())
                    .isEqualTo(Files.size(klt) - BinaryIndexConstants.HEADER_SIZE);
            assertThat(header.fileHash()).isEmpty();      // commit пишет ""
            assertThat(header.isValid()).isTrue();
        }

        @Test
        @DisplayName("Без append() commit() сохраняет количество записей")
        void commitWithoutAppendsShouldKeepCounts() throws IOException {
            try (IndexAppender appender = IndexAppender.open(klt)) {
                appender.commit(pgn);
            }

            PgnIndex read = new BinaryIndexReader().read(klt);
            assertThat(read.getGameCount()).isEqualTo(2);
            assertThat(read.getActiveCount()).isEqualTo(2);
        }

        @Test
        @DisplayName("Повторный commit() не ломает индекс")
        void repeatedCommitShouldBeSafe() throws IOException {
            try (IndexAppender appender = IndexAppender.open(klt)) {
                appender.append(entry(3, false));
                appender.commit(pgn);
                appender.commit(pgn);
            }

            BinaryIndexHeader header = new BinaryIndexReader().readHeader(klt);
            assertThat(header.entryCount()).isEqualTo(3);
            assertThat(header.dataSize())
                    .isEqualTo(Files.size(klt) - BinaryIndexConstants.HEADER_SIZE);
        }
    }

    // ============================================================
    // 4. ПОЛНЫЙ ЦИКЛ
    // ============================================================

    @Nested
    @DisplayName("Полный цикл: append → commit → read")
    class RoundTripTests {

        @Test
        @DisplayName("Дозаписанные записи читаются BinaryIndexReader.read()")
        void shouldBeReadableByRead() throws IOException {
            try (IndexAppender appender = IndexAppender.open(klt)) {
                appender.append(entry(3, false));
                appender.append(entry(4, true));
                appender.commit(pgn);
            }

            PgnIndex index = new BinaryIndexReader().read(klt);
            List<GameIndexEntry> entries = index.getEntries();

            assertThat(entries).hasSize(4);
            assertThat(entries).extracting(GameIndexEntry::getId).containsExactly(1, 2, 3, 4);
            assertThat(entries.get(2).getWhite()).isEqualTo("Player 3");
            assertThat(entries.get(3).isDeleted()).isTrue();
        }

        @Test
        @DisplayName("Дозаписанные записи читаются readLazy()")
        void shouldBeReadableByReadLazy() throws IOException {
            try (IndexAppender appender = IndexAppender.open(klt)) {
                appender.append(entry(3, false));
                appender.commit(pgn);
            }

            LazyPgnIndex lazy = new BinaryIndexReader().readLazy(klt);
            try {
                assertThat(lazy.getLightEntries()).hasSize(3);
                assertThat(lazy.getActiveLightCount()).isEqualTo(3);
                assertThat(lazy.getLightEntries().get(2).id()).isEqualTo(3);
                assertThat(lazy.getLightEntries().get(2).white()).isEqualTo("Player 3");
            } finally {
                lazy.close();
            }
        }

        @Test
        @DisplayName("Должен сохранять поля Elo (null → \"?\")")
        void shouldNormalizeEloOnAppend() throws IOException {
            GameIndexEntry withElo = GameIndexEntry.builder()
                    .id(3)
                    .offset(300)
                    .length(100)
                    .version(1)
                    .white("W").black("B").result("1-0")
                    .whiteElo("2830").blackElo(null)
                    .build();

            try (IndexAppender appender = IndexAppender.open(klt)) {
                appender.append(withElo);
                appender.commit(pgn);
            }

            GameIndexEntry read = new BinaryIndexReader().read(klt).getEntries().get(2);
            assertThat(read.getWhiteElo()).isEqualTo("2830");
            assertThat(read.getBlackElo()).isEqualTo("?");
        }
    }

    // ============================================================
    // ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ
    // ============================================================

    private static GameIndexEntry entry(int id, boolean deleted) {
        return GameIndexEntry.builder()
                .id(id)
                .offset((id - 1) * 100L)
                .length(100)
                .version(1)
                .deleted(deleted)
                .white("Player " + id)
                .black("Opponent " + id)
                .result("1-0")
                .year("2024")
                .event("Event " + id)
                .plyCount(20)
                .build();
    }

    private static void writeKlt(Path klt, List<GameIndexEntry> entries) throws IOException {
        PgnIndex index = PgnIndex.builder()
                .version(PgnIndex.FORMAT_VERSION)
                .fileSize(0)
                .fileHash("test")
                .gameCount(entries.size())
                .activeCount((int) entries.stream().filter(e -> !e.isDeleted()).count())
                .entries(new ArrayList<>(entries))
                .build();

        new BinaryIndexWriter().write(index, klt);
    }

    private static void patchHeader(Path klt, long position, ByteBuffer bytes) throws IOException {
        try (FileChannel ch = FileChannel.open(klt,
                StandardOpenOption.READ, StandardOpenOption.WRITE)) {
            long pos = position;
            while (bytes.hasRemaining()) {
                pos += ch.write(bytes, pos);
            }
        }
    }
}