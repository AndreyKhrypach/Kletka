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
import Khrypach.Andrey.chess.kletka.pgn.index.model.GameIndexEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.search.SearchCriteria;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("PgnToKbfImporter - импорт PGN в .kbf")
class PgnToKbfImporterTest {

    private static String game(int i) {
        return """
                [Event "Cup"]
                [Site "Moscow"]
                [Date "2024.05.01"]
                [Round "%d"]
                [White "Player %d"]
                [Black "Rival %d"]
                [Result "1-0"]
                [WhiteElo "%d"]
                [BlackElo "2300"]
                [ECO "C44"]
                [Opening "King's Pawn Game"]
                [PlyCount "4"]

                1. e4 e5 2. Nf3 Nc6 1-0
                """.formatted(i, i, i, 2000 + i);
    }

    private Path writePgn(Path dir, int count, String... extraGames) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            sb.append(game(i)).append('\n');
        }
        for (String extra : extraGames) {
            sb.append(extra).append('\n');
        }
        Path pgn = dir.resolve("games.pgn");
        Files.writeString(pgn, sb.toString());
        return pgn;
    }

    @Nested
    @DisplayName("Базовый импорт")
    class Import {

        @Test
        @DisplayName("Импортирует все партии батчами")
        void shouldImportAll(@TempDir Path dir) throws IOException {
            Path pgn = writePgn(dir, 120);
            Path kbf = dir.resolve("games.kbf");

            var result = PgnToKbfImporter.importFile(pgn, kbf,
                    new PgnToKbfImporter.Options(25, "2.0.0", "games", true, false), null);

            assertThat(result.cancelled()).isFalse();
            assertThat(result.imported()).isEqualTo(120);
            assertThat(result.skipped()).isZero();
            assertThat(Files.exists(kbf)).isTrue();

            try (SqliteDataSource ds = new SqliteDataSource(kbf)) {
                assertThat(ds.getActiveCount()).isEqualTo(120);
                assertThat(ds.query(SearchCriteria.empty(), 0, 200)).hasSize(120);
            }
        }

        @Test
        @DisplayName("Партии с нестандартными тегами и кириллицей сохраняются")
        void shouldKeepExtrasAndCyrillic(@TempDir Path dir) throws IOException {
            String extras = """
                    [Event "Special"]
                    [Site "?"]
                    [Date "1840.??.??"]
                    [Round "?"]
                    [White "Иванов"]
                    [Black "Петров"]
                    [Result "0-1"]
                    [Variant "Chess960"]
                    [Termination "normal"]

                    1. e4 d5 0-1
                    """;
            Path pgn = writePgn(dir, 2, extras);
            Path kbf = dir.resolve("games.kbf");

            PgnToKbfImporter.importFile(pgn, kbf,
                    new PgnToKbfImporter.Options(1, "2.0.0", "games", false, false), null);

            try (SqliteDataSource ds = new SqliteDataSource(kbf)) {
                List<GameIndexEntry> all = ds.query(SearchCriteria.empty(), 0, 10);
                assertThat(all).hasSize(3);

                GameIndexEntry last = all.get(2);
                String pgnOut = ds.readGame(last);
                assertThat(pgnOut)
                        .contains("[White \"Иванов\"]")
                        .contains("[Date \"1840.??.??\"]")
                        .contains("[Variant \"Chess960\"]")
                        .contains("[Termination \"normal\"]")
                        .contains("1. e4 d5 0-1");
                assertThat(pgnOut).doesNotContain("WhiteElo");
            }
        }

        @Test
        @DisplayName("Round-trip: заголовки и тело совпадают после PGN → .kbf → PGN")
        void shouldRoundTrip(@TempDir Path dir) throws IOException {
            String original = game(7);
            Path pgn = dir.resolve("one.pgn");
            Files.writeString(pgn, original);
            Path kbf = dir.resolve("one.kbf");

            PgnToKbfImporter.importFile(pgn, kbf,
                    new PgnToKbfImporter.Options(10, "2.0.0", "one", false, false), null);

            try (SqliteDataSource ds = new SqliteDataSource(kbf)) {
                GameIndexEntry e = ds.query(SearchCriteria.empty(), 0, 1).get(0);
                PgnRecord a = PgnRecord.parse(original);
                PgnRecord b = PgnRecord.parse(ds.readGame(e));

                assertThat(b.white()).isEqualTo(a.white());
                assertThat(b.black()).isEqualTo(a.black());
                assertThat(b.event()).isEqualTo(a.event());
                assertThat(b.site()).isEqualTo(a.site());
                assertThat(b.round()).isEqualTo(a.round());
                assertThat(b.result()).isEqualTo(a.result());
                assertThat(b.whiteElo()).isEqualTo(a.whiteElo());
                assertThat(b.blackElo()).isEqualTo(a.blackElo());
                assertThat(b.year()).isEqualTo(a.year());
                assertThat(b.month()).isEqualTo(a.month());
                assertThat(b.day()).isEqualTo(a.day());
                assertThat(b.eco()).isEqualTo(a.eco());
                assertThat(b.opening()).isEqualTo(a.opening());
                assertThat(b.plyCount()).isEqualTo(a.plyCount());
                assertThat(b.movesCount()).isEqualTo(a.movesCount());
                assertThat(b.movesText()).isEqualTo(a.movesText());
            }
        }
    }

    @Nested
    @DisplayName("Отмена")
    class Cancel {

        @Test
        @DisplayName("Отмена удаляет частичный .kbf")
        void shouldDeletePartialOnCancel(@TempDir Path dir) throws IOException {
            Path pgn = writePgn(dir, 200);
            Path kbf = dir.resolve("games.kbf");

            AtomicBoolean cancel = new AtomicBoolean(false);
            List<PgnToKbfImporter.Progress> progress = new ArrayList<>();

            var result = PgnToKbfImporter.importFile(pgn, kbf,
                    new PgnToKbfImporter.Options(10, "2.0.0", "games", false, false),
                    new PgnToKbfImporter.Listener() {
                        @Override
                        public void onProgress(PgnToKbfImporter.Progress p) {
                            progress.add(p);
                            if (p.games() >= 20) cancel.set(true);
                        }

                        @Override
                        public boolean isCancelled() {
                            return cancel.get();
                        }
                    });

            assertThat(result.cancelled()).isTrue();
            assertThat(result.kbfPath()).isNull();
            assertThat(Files.exists(kbf)).isFalse();
            assertThat(Files.exists(dir.resolve("games.kbf-wal"))).isFalse();
            assertThat(progress).isNotEmpty();
        }
    }

    @Nested
    @DisplayName("Кодировки PGN")
    class Encodings {

        @Test
        @DisplayName("CP1251: кириллица читается в БД без кракозябр")
        void shouldDecodeCp1251(@TempDir Path dir) throws IOException {
            String cp1251Game = """
                    [Event "Матч века"]
                    [Site "Москва"]
                    [Date "1972.09.01"]
                    [Round "1"]
                    [White "Спасский"]
                    [Black "Фишер"]
                    [Result "1-0"]

                    1. e4 e5 1-0
                    """;
            Path pgn = dir.resolve("cp1251.pgn");
            Files.writeString(pgn, cp1251Game, Charset.forName("Windows-1251"));
            Path kbf = dir.resolve("cp1251.kbf");

            PgnToKbfImporter.importFile(pgn, kbf,
                    new PgnToKbfImporter.Options(10, "2.0.0", "cp1251", false, false), null);

            try (SqliteDataSource ds = new SqliteDataSource(kbf)) {
                GameIndexEntry e = ds.query(SearchCriteria.empty(), 0, 1).get(0);
                String out = ds.readGame(e);
                assertThat(out)
                        .contains("[Event \"Матч века\"]")
                        .contains("[White \"Спасский\"]")
                        .contains("[Black \"Фишер\"]")
                        .doesNotContain("\uFFFD");
            }
        }

        @Test
        @DisplayName("UTF-8 с BOM: первая партия не теряется")
        void shouldSkipUtf8Bom(@TempDir Path dir) throws IOException {
            byte[] body = game(1).getBytes(StandardCharsets.UTF_8);
            byte[] withBom = new byte[body.length + 3];
            withBom[0] = (byte) 0xEF;
            withBom[1] = (byte) 0xBB;
            withBom[2] = (byte) 0xBF;
            System.arraycopy(body, 0, withBom, 3, body.length);

            Path pgn = dir.resolve("bom.pgn");
            Files.write(pgn, withBom);
            Path kbf = dir.resolve("bom.kbf");

            var result = PgnToKbfImporter.importFile(pgn, kbf,
                    new PgnToKbfImporter.Options(10, "2.0.0", "bom", false, false), null);

            assertThat(result.imported()).isEqualTo(1);
        }
    }

}