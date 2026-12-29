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

package Khrypach.Andrey.chess.kletka.browser;

import Khrypach.Andrey.chess.kletka.browser.kbf.SqliteDataSource;
import Khrypach.Andrey.chess.kletka.browser.pgn.PgnFileDataSource;
import Khrypach.Andrey.chess.kletka.kbf.KbfMeta;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("GameDataSourceFactory - выбор источника по расширению")
class GameDataSourceFactoryTest {

    @Nested
    @DisplayName("Расширения")
    class Extensions {

        @Test
        @DisplayName("Должен определять расширение в нижнем регистре")
        void shouldDetectLowerCaseExtension(@TempDir Path dir) {
            assertThat(GameDataSourceFactory.extension(dir.resolve("games.PGN"))).isEqualTo(".pgn");
            assertThat(GameDataSourceFactory.extension(dir.resolve("games.kbf"))).isEqualTo(".kbf");
            assertThat(GameDataSourceFactory.extension(dir.resolve("games"))).isEmpty();
        }

        @Test
        @DisplayName("Должен считать поддерживаемыми .pgn, .klt и .kbf")
        void shouldReportSupported(@TempDir Path dir) {
            assertThat(GameDataSourceFactory.isSupported(dir.resolve("a.pgn"))).isTrue();
            assertThat(GameDataSourceFactory.isSupported(dir.resolve("a.klt"))).isTrue();
            assertThat(GameDataSourceFactory.isSupported(dir.resolve("a.kbf"))).isTrue();
            assertThat(GameDataSourceFactory.isSupported(dir.resolve("a.zstd"))).isFalse();
        }

        @Test
        @DisplayName(".klt должен превращаться в парный .pgn")
        void shouldMapKltToPgn(@TempDir Path dir) {
            Path klt = dir.resolve("mygames.klt");
            assertThat(GameDataSourceFactory.toPgnPath(klt)).isEqualTo(dir.resolve("mygames.pgn"));
        }
    }

    @Nested
    @DisplayName("Открытие")
    class Opening {

        @Test
        @DisplayName("Должен открывать .pgn как PGN-источник с тегом [PGN]")
        void shouldOpenPgn(@TempDir Path dir) throws IOException {
            Path pgn = Files.writeString(dir.resolve("a.pgn"), "[Event \"?\"]\n\n1. e4 *\n");

            GameDataSource source = GameDataSourceFactory.open(pgn);

            assertThat(source).isInstanceOf(PgnFileDataSource.class);
            assertThat(source.getTitleTag()).isEqualTo("[PGN]");
            assertThat(source.getDisplayName()).isEqualTo("a.pgn");
            assertThat(source.getWindowTitle()).isEqualTo("[PGN] a.pgn");
            assertThat(source.supportsPositionSearch()).isFalse();
        }

        @Test
        @DisplayName(".kbf открывается как DB-источник с тегом [DB]")
        void shouldOpenKbf(@TempDir Path dir) throws IOException {
            Path kbf = dir.resolve("base.kbf");
            SqliteDataSource.create(kbf, KbfMeta.defaultMeta("2.0.0", "base")).close();

            try (GameDataSource source = GameDataSourceFactory.open(kbf)) {
                assertThat(source).isInstanceOf(SqliteDataSource.class);
                assertThat(source.getTitleTag()).isEqualTo("[DB]");
                assertThat(source.getWindowTitle()).isEqualTo("[DB] base.kbf");
                assertThat(source.getFormatVersion()).isEqualTo(1);
                assertThat(source.supportsPositionSearch()).isFalse();
            }
        }

        @Test
        @DisplayName("Неизвестное расширение — IllegalArgumentException")
        void shouldRejectUnknown(@TempDir Path dir) {
            assertThatThrownBy(() -> GameDataSourceFactory.open(dir.resolve("a.txt")))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}