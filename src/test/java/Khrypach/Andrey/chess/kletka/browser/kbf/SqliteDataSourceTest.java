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

package Khrypach.Andrey.chess.kletka.browser.kbf;

import Khrypach.Andrey.chess.kletka.browser.GameDataSource;
import Khrypach.Andrey.chess.kletka.kbf.KbfMeta;
import Khrypach.Andrey.chess.kletka.pgn.index.model.GameIndexEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.search.SearchCriteria;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("SqliteDataSource - источник данных .kbf")
class SqliteDataSourceTest {

    private static final String PGN_1 = """
            [Event "Test Cup"]
            [Site "Moscow"]
            [Date "2024.05.01"]
            [Round "1"]
            [White "Ivanov"]
            [Black "Petrov"]
            [Result "1-0"]
            [WhiteElo "2500"]
            [BlackElo "2400"]
            [ECO "C44"]
            [Opening "King's Pawn Game"]
            [Variation "Test"]
            [PlyCount "4"]
            [Variant "Standard"]

            1. e4 e5 2. Nf3 Nc6 1-0
            """;

    private static final String PGN_2 = """
            [Event "Test Cup"]
            [Site "Moscow"]
            [Date "1840.??.??"]
            [Round "2"]
            [White "иванов"]
            [Black "Сидоров"]
            [Result "0-1"]
            [WhiteElo "?"]
            [ECO "B01"]
            [Opening "Scandinavian"]

            1. e4 d5 0-1
            """;

    private SqliteDataSource newBase(Path dir) throws IOException {
        Path db = dir.resolve("base.kbf");
        SqliteDataSource ds = SqliteDataSource.create(db, KbfMeta.defaultMeta("2.0.0", "test"));
        ds.appendGame(PGN_1);
        ds.appendGame(PGN_2);
        return ds;
    }

    private static SearchCriteria c(String white, String black, boolean ignoreColours,
                                    Integer eloFrom, Integer eloTo, String result) {
        return new SearchCriteria(white, black, ignoreColours, null, null, null, null,
                null, null, null, null, eloFrom, eloTo, null, null, result, null,
                SearchCriteria.SortGroup.NONE, SearchCriteria.SortDir.NONE,
                SearchCriteria.SortDir.NONE, SearchCriteria.SortDir.NONE);
    }

    @Nested
    @DisplayName("Счётчики и метаданные")
    class Counts {

        @Test
        @DisplayName("Должен считать партии и отдавать тег [DB]")
        void shouldCount(@TempDir Path dir) throws IOException {
            try (SqliteDataSource ds = newBase(dir)) {
                assertThat(ds.getTitleTag()).isEqualTo("[DB]");
                assertThat(ds.getWindowTitle()).isEqualTo("[DB] base.kbf");
                assertThat(ds.getGameCount()).isEqualTo(2);
                assertThat(ds.getActiveCount()).isEqualTo(2);
                assertThat(ds.query(SearchCriteria.empty(), 0, 10)).hasSize(2);
            }
        }
    }

    @Nested
    @DisplayName("Чтение партии")
    class Reading {

        @Test
        @DisplayName("Должен собирать PGN с STR, нашими тегами и прочими заголовками")
        void shouldRebuildPgn(@TempDir Path dir) throws IOException {
            try (SqliteDataSource ds = newBase(dir)) {
                List<GameIndexEntry> all = ds.query(SearchCriteria.empty(), 0, 10);
                String pgn = ds.readGame(all.get(0));

                assertThat(pgn).contains("[Event \"Test Cup\"]")
                        .contains("[Site \"Moscow\"]")
                        .contains("[Date \"2024.05.01\"]")
                        .contains("[Round \"1\"]")
                        .contains("[White \"Ivanov\"]")
                        .contains("[Black \"Petrov\"]")
                        .contains("[Result \"1-0\"]")
                        .contains("[WhiteElo \"2500\"]")
                        .contains("[ECO \"C44\"]")
                        .contains("[Variant \"Standard\"]")
                        .contains("1. e4 e5 2. Nf3 Nc6 1-0");
            }
        }

        @Test
        @DisplayName("Частичная дата 1840.??.?? и отсутствующий Elo сохраняются")
        void shouldKeepPartialDate(@TempDir Path dir) throws IOException {
            try (SqliteDataSource ds = newBase(dir)) {
                List<GameIndexEntry> all = ds.query(SearchCriteria.empty(), 0, 10);
                String pgn = ds.readGame(all.get(1));

                assertThat(pgn).contains("[Date \"1840.??.??\"]");
                assertThat(pgn).doesNotContain("WhiteElo");
                assertThat(pgn).doesNotContain("Round \"?\"");
            }
        }
    }

    @Nested
    @DisplayName("Поиск")
    class Search {

        @Test
        @DisplayName("Поиск по фамилии без учёта регистра (включая кириллицу)")
        void shouldSearchByPlayerCyrillic(@TempDir Path dir) throws IOException {
            try (SqliteDataSource ds = newBase(dir)) {
                assertThat(ds.query(c("иванов", null, false, null, null, null), 0, 10)).hasSize(1);
                assertThat(ds.query(c("ИВАНОВ", null, false, null, null, null), 0, 10)).hasSize(1);
            }
        }

        @Test
        @DisplayName("ignoreColours ищет по обеим сторонам")
        void shouldIgnoreColours(@TempDir Path dir) throws IOException {
            try (SqliteDataSource ds = newBase(dir)) {
                assertThat(ds.query(c("Сидоров", null, false, null, null, null), 0, 10)).isEmpty();
                assertThat(ds.query(c("Сидоров", null, true, null, null, null), 0, 10)).hasSize(1);
            }
        }

        @Test
        @DisplayName("Фильтр по Elo отбрасывает '?'")
        void shouldFilterElo(@TempDir Path dir) throws IOException {
            try (SqliteDataSource ds = newBase(dir)) {
                assertThat(ds.query(c(null, null, false, 2450, null, null), 0, 10)).hasSize(1);
                assertThat(ds.count(c(null, null, false, 1, 3000, null))).isEqualTo(1);
            }
        }

        @Test
        @DisplayName("Фильтр по результату и ECO")
        void shouldFilterResultAndEco(@TempDir Path dir) throws IOException {
            try (SqliteDataSource ds = newBase(dir)) {
                assertThat(ds.query(c(null, null, false, null, null, "0-1"), 0, 10)).hasSize(1);

                SearchCriteria eco = new SearchCriteria(null, null, false, null, null, "B01", "B99",
                        null, null, null, null, null, null, null, null, null, null,
                        SearchCriteria.SortGroup.NONE, SearchCriteria.SortDir.NONE,
                        SearchCriteria.SortDir.NONE, SearchCriteria.SortDir.NONE);
                assertThat(ds.count(eco)).isEqualTo(1);
            }
        }

        @Test
        @DisplayName("Сортировка по Elo: '?' в конце")
        void shouldSortEloWithNullsLast(@TempDir Path dir) throws IOException {
            try (SqliteDataSource ds = newBase(dir)) {
                SearchCriteria sort = new SearchCriteria(null, null, false, null, null, null, null,
                        null, null, null, null, null, null, null, null, null, null,
                        SearchCriteria.SortGroup.ELO, SearchCriteria.SortDir.DESC,
                        SearchCriteria.SortDir.DESC, SearchCriteria.SortDir.NONE);

                List<GameIndexEntry> page = ds.query(sort, 0, 10);
                assertThat(page).hasSize(2);
                assertThat(page.get(0).getWhiteElo()).isEqualTo("2500");
                assertThat(page.get(1).getWhiteElo()).isEqualTo("?");
            }
        }

        @Test
        @DisplayName("Пагинация")
        void shouldPaginate(@TempDir Path dir) throws IOException {
            try (SqliteDataSource ds = newBase(dir)) {
                assertThat(ds.query(SearchCriteria.empty(), 0, 1)).hasSize(1);
                assertThat(ds.query(SearchCriteria.empty(), 1, 1)).hasSize(1);
                assertThat(ds.query(SearchCriteria.empty(), 2, 1)).isEmpty();
            }
        }
    }

    @Nested
    @DisplayName("Удаление и дублирование")
    class Mutations {

        @Test
        @DisplayName("deleteGame помечает deleted и уменьшает activeCount")
        void shouldSoftDelete(@TempDir Path dir) throws IOException {
            try (SqliteDataSource ds = newBase(dir)) {
                GameIndexEntry first = ds.query(SearchCriteria.empty(), 0, 1).get(0);

                ds.deleteGame(first);

                assertThat(ds.getGameCount()).isEqualTo(2);
                assertThat(ds.getActiveCount()).isEqualTo(1);
                assertThat(ds.query(SearchCriteria.empty(), 0, 10)).hasSize(1);
                assertThatThrownBy(() -> ds.readGame(first)).isInstanceOf(IOException.class);
            }
        }

        @Test
        @DisplayName("duplicateGame добавляет копию с новым id")
        void shouldDuplicate(@TempDir Path dir) throws IOException {
            try (SqliteDataSource ds = newBase(dir)) {
                GameIndexEntry first = ds.query(SearchCriteria.empty(), 0, 1).get(0);

                GameIndexEntry copy = ds.duplicateGame(first);

                assertThat(copy.getId()).isNotEqualTo(first.getId());
                assertThat(ds.getActiveCount()).isEqualTo(3);
                assertThat(ds.readGame(copy)).isEqualTo(ds.readGame(first));
            }
        }
    }

    @Nested
    @DisplayName("Статистика")
    class Stats {

        @Test
        @DisplayName("Должна считать топ ECO и дебютов")
        void shouldComputeStats(@TempDir Path dir) throws IOException {
            try (SqliteDataSource ds = newBase(dir)) {
                GameDataSource.SourceStats st = ds.stats(10);

                assertThat(st.total()).isEqualTo(2);
                assertThat(st.topEco()).extracting(java.util.Map.Entry::getKey)
                        .containsExactlyInAnyOrder("C44", "B01");
            }
        }
    }

    @Nested
    @DisplayName("Открытие чужого файла")
    class Foreign {

        @Test
        @DisplayName("Обычный SQLite-файл без application_id — понятная ошибка")
        void shouldRejectForeignDb(@TempDir Path dir) throws Exception {
            Path db = dir.resolve("other.kbf");
            try (var c = java.sql.DriverManager.getConnection("jdbc:sqlite:" + db.toAbsolutePath())) {
                c.createStatement().execute("CREATE TABLE t(x INTEGER)");
            }

            assertThatThrownBy(() -> new SqliteDataSource(db))
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining("KBF");
        }
    }

    @Nested
    @DisplayName("Вставка (paste)")
    class Paste {

        @Test
        @DisplayName("supportsPaste() = true")
        void shouldSupportPaste(@TempDir Path dir) throws IOException {
            try (SqliteDataSource ds = newBase(dir)) {
                assertThat(ds.supportsPaste()).isTrue();
            }
        }

        @Test
        @DisplayName("pasteGames вставляет партии, счётчики и чтение корректны")
        void shouldPasteMany(@TempDir Path dir) throws IOException {
            try (SqliteDataSource ds = newBase(dir)) {
                int before = ds.getActiveCount();
                int[] lastPercent = {0};

                ds.pasteGames(List.of(
                        "[Event \"Paste\"]\n[White \"X\"]\n[Black \"Y\"]\n[Result \"1-0\"]\n\n1. e4 e5 1-0\n",
                        "[Event \"Paste\"]\n[White \"Z\"]\n[Black \"W\"]\n[Result \"0-1\"]\n\n1. d4 d5 0-1\n",
                        "   "), p -> lastPercent[0] = p);

                assertThat(ds.getActiveCount()).isEqualTo(before + 2);
                assertThat(ds.getGameCount()).isEqualTo(before + 2);
                assertThat(lastPercent[0]).isEqualTo(100);

                // вставленные — в конце списка, читаются
                List<GameIndexEntry> all = ds.query(SearchCriteria.empty(), before, 10);
                assertThat(all).hasSize(2);
                assertThat(ds.readGame(all.get(0)))
                        .contains("[White \"X\"]").contains("1. e4 e5 1-0");

                // счётчики лежат в kbf_meta — переживают повторное открытие
                ds.reload();
                assertThat(ds.getActiveCount()).isEqualTo(before + 2);
            }
        }
    }

    @Test
    @DisplayName("Пустая база: создаётся, открывается, 0 партий, вставка работает")
    void shouldCreateEmptyDatabase(@TempDir Path dir) throws IOException {
        Path db = dir.resolve("empty.kbf");

        try (SqliteDataSource ds = SqliteDataSource.create(db, KbfMeta.defaultMeta("2.0.0", "empty"))) {
            assertThat(ds.getActiveCount()).isZero();
            assertThat(ds.getGameCount()).isZero();
            assertThat(ds.query(SearchCriteria.empty(), 0, 10)).isEmpty();

            ds.pasteGames(List.of(
                    "[Event \"P\"]\n[White \"A\"]\n[Black \"B\"]\n[Result \"1-0\"]\n\n1. e4 e5 1-0\n"), null);
            assertThat(ds.getActiveCount()).isEqualTo(1);
        }

        try (SqliteDataSource ds = new SqliteDataSource(db)) {
            assertThat(ds.getActiveCount()).isEqualTo(1);
        }
    }
}