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
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("PgnImportPlanner - порог авто-конвертации PGN → .kbf")
class PgnImportPlannerTest {

    private Path writePgn(Path dir, int games) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= games; i++) {
            sb.append("[Event \"Cup\"]\n[White \"P").append(i).append("\"]\n\n1. e4 *\n\n");
        }
        Path pgn = dir.resolve("games.pgn");
        Files.writeString(pgn, sb.toString());
        return pgn;
    }

    @Nested
    @DisplayName("Подсчёт партий")
    class Estimate {

        @Test
        @DisplayName("Должен считать партии по строкам [Event ")
        void shouldCountGames(@TempDir Path dir) throws IOException {
            Path pgn = writePgn(dir, 7);
            assertThat(PgnImportPlanner.estimateGames(pgn)).isEqualTo(7);
        }

        @Test
        @DisplayName("Должен прекращать подсчёт при превышении порога")
        void shouldExitEarly(@TempDir Path dir) throws IOException {
            Path pgn = writePgn(dir, 100);
            assertThat(PgnImportPlanner.estimateGames(pgn, 5)).isGreaterThan(5);
        }

        @Test
        @DisplayName("Пустой файл — 0 партий")
        void shouldReturnZeroForEmpty(@TempDir Path dir) throws IOException {
            Path pgn = dir.resolve("empty.pgn");
            Files.writeString(pgn, "");
            assertThat(PgnImportPlanner.estimateGames(pgn)).isZero();
        }
    }

    @Nested
    @DisplayName("Решение")
    class DecisionTests {

        @Test
        @DisplayName("Малый файл — открывать как PGN")
        void shouldKeepSmallPgn(@TempDir Path dir) throws IOException {
            Path pgn = writePgn(dir, 10);
            var decision = PgnImportPlanner.decide(pgn);

            assertThat(decision.convert()).isFalse();
            assertThat(decision.estimatedGames()).isEqualTo(10);
        }

        @Test
        @DisplayName("Превышение порога по числу партий — конвертировать")
        void shouldConvertByGames(@TempDir Path dir) throws IOException {
            Path pgn = writePgn(dir, 10);
            var decision = PgnImportPlanner.decide(pgn, Long.MAX_VALUE, 5);

            assertThat(decision.convert()).isTrue();
        }

        @Test
        @DisplayName("Превышение порога по размеру — конвертировать без подсчёта")
        void shouldConvertBySize(@TempDir Path dir) throws IOException {
            Path pgn = writePgn(dir, 10);
            var decision = PgnImportPlanner.decide(pgn, 10, Long.MAX_VALUE);

            assertThat(decision.convert()).isTrue();
            assertThat(decision.estimatedGames()).isEqualTo(-1);
        }
    }
}