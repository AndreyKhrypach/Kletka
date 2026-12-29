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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ImportCli - headless импорт")
class ImportCliTest {

    @Test
    @DisplayName("Без аргументов — не CLI-режим")
    void shouldReturnNullForGui() {
        assertThat(ImportCli.tryRun(new String[0])).isNull();
        assertThat(ImportCli.tryRun(new String[]{"--other"})).isNull();
    }

    @Test
    @DisplayName("Без пути — код 2")
    void shouldReturn2WithoutPath() {
        assertThat(ImportCli.tryRun(new String[]{"--import"})).isEqualTo(2);
    }

    @Test
    @DisplayName("--import создаёт .kbf рядом с .pgn и код 0")
    void shouldImport(@TempDir Path dir) throws IOException {
        Path pgn = dir.resolve("games.pgn");
        Files.writeString(pgn, """
                [Event "Cup"]
                [White "A"]
                [Black "B"]
                [Result "1-0"]

                1. e4 e5 1-0

                [Event "Cup"]
                [White "C"]
                [Black "D"]
                [Result "0-1"]

                1. d4 d5 0-1
                """);

        Integer exit = ImportCli.tryRun(new String[]{"--import", pgn.toString()});

        assertThat(exit).isZero();
        Path kbf = dir.resolve("games.kbf");
        assertThat(Files.exists(kbf)).isTrue();
        assertThat(Files.exists(dir.resolve("games.kbf.part"))).isFalse();

        try (var ds = new Khrypach.Andrey.chess.kletka.browser.kbf.SqliteDataSource(kbf)) {
            assertThat(ds.getActiveCount()).isEqualTo(2);
        }
    }

    @Test
    @DisplayName("При конфликте имён — games(1).kbf")
    void shouldResolveConflict(@TempDir Path dir) throws IOException {
        Path pgn = dir.resolve("games.pgn");
        Files.writeString(pgn, "[Event \"Cup\"]\n[White \"A\"]\n\n1. e4 *\n");
        Files.writeString(dir.resolve("games.kbf"), "occupied");

        assertThat(ImportCli.resolveTarget(pgn)).isEqualTo(dir.resolve("games(1).kbf"));
    }

    @Test
    @DisplayName("Существующий .kbf рядом — код 1, перезаписи нет")
    void shouldRefuseExistingTarget(@TempDir Path dir) throws IOException {
        Path pgn = dir.resolve("games.pgn");
        Files.writeString(pgn, "[Event \"Cup\"]\n[White \"A\"]\n\n1. e4 *\n");

        Path existing = dir.resolve("games.kbf");
        Files.writeString(existing, "occupied");

        assertThat(ImportCli.tryRun(new String[]{"--import", pgn.toString()})).isEqualTo(1);
        assertThat(Files.readString(existing)).isEqualTo("occupied");
    }
}