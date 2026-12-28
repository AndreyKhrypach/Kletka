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

import Khrypach.Andrey.chess.kletka.browser.kbf.SqliteDataSource;
import Khrypach.Andrey.chess.kletka.pgn.index.search.SearchCriteria;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("KbaArchive - упаковка/распаковка .kba")
class KbaArchiveTest {

    private Path makeKbf(Path dir) throws IOException {
        Path kbf = dir.resolve("base.kbf");
        try (SqliteDataSource ds = SqliteDataSource.create(kbf, KbfMeta.defaultMeta("2.0.0", "base"))) {
            ds.appendGame("[Event \"Cup\"]\n[White \"A\"]\n[Black \"B\"]\n[Result \"1-0\"]\n\n1. e4 e5 1-0\n");
            ds.appendGame("[Event \"Cup\"]\n[White \"C\"]\n[Black \"D\"]\n[Result \"0-1\"]\n\n1. d4 d5 0-1\n");
        }
        return kbf;
    }

    @Nested
    @DisplayName("Упаковка")
    class PackTests {

        @Test
        @DisplayName("Должен писать заголовок KBA1 и создавать архив")
        void shouldPack(@TempDir Path dir) throws IOException {
            Path kbf = makeKbf(dir);
            Path kba = dir.resolve("base.kba");

            var r = KbaArchive.pack(kbf, kba, 3, null);

            assertThat(r.cancelled()).isFalse();
            assertThat(Files.exists(kba)).isTrue();
            assertThat(r.kbaSize()).isLessThan(r.kbfSize());

            var h = KbaArchive.readHeader(kba);
            assertThat(h.formatVersion()).isEqualTo(KbaArchive.FORMAT_VERSION);
            assertThat(h.transform()).isEqualTo(KbaArchive.TRANSFORM_NONE);
            assertThat(h.uncompressedSize()).isEqualTo(r.kbfSize());
            assertThat(h.sha256()).isEqualTo(r.sha256());
        }

        @Test
        @DisplayName("Распаковка даёт рабочую базу с теми же партиями")
        void shouldUnpackToWorkingBase(@TempDir Path dir) throws IOException {
            Path kbf = makeKbf(dir);
            Path kba = dir.resolve("base.kba");
            Path out = dir.resolve("restored.kbf");

            KbaArchive.pack(kbf, kba, 3, null);
            var r = KbaArchive.unpack(kba, out, null);

            assertThat(r.cancelled()).isFalse();
            assertThat(Files.exists(dir.resolve("restored.kbf.part"))).isFalse();

            try (SqliteDataSource a = new SqliteDataSource(kbf);
                 SqliteDataSource b = new SqliteDataSource(out)) {
                assertThat(b.getActiveCount()).isEqualTo(a.getActiveCount());
                assertThat(b.getGameCount()).isEqualTo(a.getGameCount());
                assertThat(b.query(SearchCriteria.empty(), 0, 10))
                        .hasSameSizeAs(a.query(SearchCriteria.empty(), 0, 10));
            }
        }
    }

    @Nested
    @DisplayName("Ошибки")
    class Errors {

        @Test
        @DisplayName("Не-KBA файл — понятная ошибка")
        void shouldRejectForeign(@TempDir Path dir) throws IOException {
            Path kbf = makeKbf(dir);

            assertThatThrownBy(() -> KbaArchive.unpack(kbf, dir.resolve("x.kbf"), null))
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining("KBA");
        }

        @Test
        @DisplayName("Повреждённый архив — ошибка sha256")
        void shouldDetectCorruption(@TempDir Path dir) throws IOException {
            Path kbf = makeKbf(dir);
            Path kba = dir.resolve("base.kba");
            KbaArchive.pack(kbf, kba, 3, null);

            byte[] bytes = Files.readAllBytes(kba);
            bytes[bytes.length / 2] ^= 0xFF;
            Files.write(kba, bytes);

            assertThatThrownBy(() -> KbaArchive.unpack(kba, dir.resolve("out.kbf"), null))
                    .isInstanceOf(IOException.class);
            assertThat(Files.exists(dir.resolve("out.kbf"))).isFalse();
        }
    }

    @Nested
    @DisplayName("Мультипарт")
    class Multipart {

        @Test
        @DisplayName("Режется на части base.kba, base.kba.001…")
        void shouldSplitIntoParts(@TempDir Path dir) throws IOException {
            Path kbf = makeKbf(dir);
            Path kba = dir.resolve("base.kba");

            var r = KbaArchive.pack(kbf, kba, 3, 512, null);

            assertThat(r.parts()).isGreaterThan(1);
            assertThat(Files.exists(kba)).isTrue();
            assertThat(Files.exists(dir.resolve("base.kba.001"))).isTrue();
            assertThat(r.kbaSize()).isEqualTo(
                    KbaArchive.parts(kba).stream().mapToLong(p -> {
                        try {
                            return Files.size(p);
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                    }).sum());

            var h = KbaArchive.readHeader(dir.resolve("base.kba.001"));
            assertThat(h.partIndex()).isEqualTo(1);
            assertThat(h.partCount()).isEqualTo(r.parts());
            assertThat(h.multipart()).isTrue();
        }

        @Test
        @DisplayName("Части распаковываются по порядку в одну базу")
        void shouldUnpackMultipart(@TempDir Path dir) throws IOException {
            Path kbf = makeKbf(dir);
            Path kba = dir.resolve("base.kba");
            Path out = dir.resolve("restored.kbf");

            KbaArchive.pack(kbf, kba, 3, 512, null);
            var r = KbaArchive.unpack(kba, out, null);

            assertThat(r.cancelled()).isFalse();
            assertThat(r.kbfSize()).isEqualTo(KbaArchive.uncompressedSize(kba));
            try (SqliteDataSource b = new SqliteDataSource(out)) {
                assertThat(b.getActiveCount()).isEqualTo(2);
                assertThat(b.query(SearchCriteria.empty(), 0, 10)).hasSize(2);
            }
        }

        @Test
        @DisplayName("Указана не первая часть — находим базовую")
        void shouldAcceptAnyPart(@TempDir Path dir) throws IOException {
            Path kbf = makeKbf(dir);
            Path kba = dir.resolve("base.kba");
            Path out = dir.resolve("restored.kbf");

            KbaArchive.pack(kbf, kba, 3, 512, null);
            var r = KbaArchive.unpack(dir.resolve("base.kba.001"), out, null);

            assertThat(r.kbfPath()).isEqualTo(out);
            assertThat(Files.exists(out)).isTrue();
        }

        @Test
        @DisplayName("Нет части — понятная ошибка, .part не остаётся")
        void shouldFailOnMissingPart(@TempDir Path dir) throws IOException {
            Path kbf = makeKbf(dir);
            Path kba = dir.resolve("base.kba");
            Path out = dir.resolve("restored.kbf");

            KbaArchive.pack(kbf, kba, 3, 512, null);
            Files.delete(dir.resolve("base.kba.001"));

            assertThatThrownBy(() -> KbaArchive.unpack(kba, out, null))
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining("часть");
            assertThat(Files.exists(out)).isFalse();
            assertThat(Files.exists(dir.resolve("restored.kbf.part"))).isFalse();
        }
    }
}