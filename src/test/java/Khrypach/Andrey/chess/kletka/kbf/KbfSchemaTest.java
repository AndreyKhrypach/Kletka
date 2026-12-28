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

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("KbfSchema - схема базы .kbf v1")
class KbfSchemaTest {

    @TempDir
    Path tempDir;

    private Connection open(Path db) throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + db.toAbsolutePath());
    }

    private List<String> catalog(Connection conn, String type) throws SQLException {
        List<String> names = new ArrayList<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT name FROM sqlite_master WHERE type='" + type + "' ORDER BY name")) {
            while (rs.next()) names.add(rs.getString(1));
        }
        return names;
    }

    @Nested
    @DisplayName("Создание v1")
    class CreateV1 {

        @Test
        @DisplayName("Должен ставить application_id = KBF1 и user_version = 1")
        void shouldSetMagics(@TempDir Path dir) throws SQLException {
            Path db = dir.resolve("base.kbf");
            try (Connection conn = open(db)) {
                KbfSchema.createV1(conn);

                assertThat(KbfSchema.applicationId(conn)).isEqualTo(KbfFormat.APPLICATION_ID);
                assertThat(KbfSchema.userVersion(conn)).isEqualTo(KbfFormat.USER_VERSION);
                assertThat(KbfSchema.isKbf(conn)).isTrue();
            }
        }

        @Test
        @DisplayName("Должен создавать все таблицы и индексы")
        void shouldCreateTables(@TempDir Path dir) throws SQLException {
            Path db = dir.resolve("base.kbf");
            try (Connection conn = open(db)) {
                KbfSchema.createV1(conn);

                assertThat(catalog(conn, "table")).contains(
                        "kbf_meta", "Players", "Events", "Sites", "Openings",
                        "Games", "GameHeaders", "PositionHashes");

                assertThat(catalog(conn, "index")).contains(
                        "idx_games_active", "idx_games_white", "idx_games_black",
                        "idx_games_event", "idx_games_opening", "idx_games_year",
                        "idx_games_result", "idx_games_welo", "idx_games_belo",
                        "idx_games_moves", "idx_pos_hash", "idx_pawn_hash");
            }
        }

        @Test
        @DisplayName("База проходит PRAGMA integrity_check")
        void shouldPassIntegrityCheck(@TempDir Path dir) throws SQLException {
            Path db = dir.resolve("base.kbf");
            try (Connection conn = open(db)) {
                KbfSchema.createV1(conn);
                try (Statement st = conn.createStatement();
                     ResultSet rs = st.executeQuery("PRAGMA integrity_check")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString(1)).isEqualTo("ok");
                }
            }
        }
    }

    @Nested
    @DisplayName("kbf_meta")
    class Meta {

        @Test
        @DisplayName("Должен записывать и читать метаданные")
        void shouldWriteAndReadMeta(@TempDir Path dir) throws SQLException {
            Path db = dir.resolve("base.kbf");
            try (Connection conn = open(db)) {
                KbfSchema.createV1(conn);

                KbfMeta meta = new KbfMeta("2026-01-02T03:04:05Z", "2.0.0", "Gigabase",
                        "Andrey", "test base", "1.1", 1, 1);
                KbfMeta.write(conn, meta);

                assertThat(KbfMeta.read(conn)).isEqualTo(meta);
            }
        }

        @Test
        @DisplayName("Повторная запись обновляет значения, а не дублирует")
        void shouldUpsertMeta(@TempDir Path dir) throws SQLException {
            Path db = dir.resolve("base.kbf");
            try (Connection conn = open(db)) {
                KbfSchema.createV1(conn);
                KbfMeta.write(conn, KbfMeta.defaultMeta("2.0.0", "first"));
                KbfMeta.write(conn, KbfMeta.defaultMeta("2.0.1", "second"));

                assertThat(KbfMeta.read(conn).name()).isEqualTo("second");
                assertThat(KbfMeta.read(conn).kletkaVersion()).isEqualTo("2.0.1");
            }
        }
    }

    @Nested
    @DisplayName("Версии и миграция")
    class Versions {

        @Test
        @DisplayName("Повторный apply на текущей версии ничего не делает")
        void shouldBeIdempotent(@TempDir Path dir) throws SQLException {
            Path db = dir.resolve("base.kbf");
            try (Connection conn = open(db)) {
                KbfSchema.apply(conn);
                KbfSchema.apply(conn);

                assertThat(KbfSchema.userVersion(conn)).isEqualTo(KbfFormat.USER_VERSION);
            }
        }

        @Test
        @DisplayName("База с более новой версией — понятная ошибка")
        void shouldRejectNewerVersion(@TempDir Path dir) throws SQLException {
            Path db = dir.resolve("base.kbf");
            try (Connection conn = open(db)) {
                KbfSchema.createV1(conn);
                try (Statement st = conn.createStatement()) {
                    st.execute("PRAGMA user_version = 99");
                }

                assertThatThrownBy(() -> KbfSchema.apply(conn))
                        .isInstanceOf(SQLException.class)
                        .hasMessageContaining("более новой версией");
            }
        }

        @Test
        @DisplayName("ensureIndexes: устаревший idx_games_welo(white_elo) пересоздаётся в partial")
        void shouldRebuildStaleIndexes(@TempDir Path dir) throws SQLException {
            Path db = dir.resolve("base.kbf");
            try (Connection conn = open(db)) {
                KbfSchema.createV1(conn);

                // имитируем базу «до partial-индексов»
                try (Statement st = conn.createStatement()) {
                    st.execute("DROP INDEX idx_games_welo");
                    st.execute("CREATE INDEX idx_games_welo ON Games(white_elo)");
                }

                KbfSchema.apply(conn);

                assertThat(KbfSchema.userVersion(conn)).isEqualTo(KbfFormat.USER_VERSION);
                try (Statement st = conn.createStatement();
                     ResultSet rs = st.executeQuery(
                             "SELECT sql FROM sqlite_master WHERE type='index' AND name='idx_games_welo'")) {
                    assertThat(rs.next()).isTrue();
                    String sql = rs.getString(1).toLowerCase(java.util.Locale.ROOT);
                    assertThat(sql).contains(", id)").contains("where deleted = 0");
                }
            }
        }

        @Test
        @DisplayName("ensureIndexes идемпотентна: повторный apply ничего не меняет")
        void shouldBeIdempotentIndexes(@TempDir Path dir) throws SQLException {
            Path db = dir.resolve("base.kbf");
            try (Connection conn = open(db)) {
                KbfSchema.apply(conn);
                KbfSchema.apply(conn);
                KbfSchema.apply(conn);

                assertThat(KbfSchema.userVersion(conn)).isEqualTo(1);
            }
        }

        @Test
        @DisplayName("Версии формата: 1.1.1 < 1.2 < 2.0")
        void shouldCompareFormatVersions() {
            assertThat(KbfFormat.compareFormatVersion("1.1.1", "1.2")).isNegative();
            assertThat(KbfFormat.compareFormatVersion("1.1.1", "2.0")).isNegative();
            assertThat(KbfFormat.compareFormatVersion("1.2", "1.2.0")).isZero();
            assertThat(KbfFormat.isNewerFormatVersion("1.2")).isTrue();
            assertThat(KbfFormat.isNewerFormatVersion("1.1.1")).isFalse();
            assertThat(KbfFormat.isNewerFormatVersion("1.0")).isFalse();
        }
    }

    @Nested
    @DisplayName("Связи и каскад")
    class Relations {

        @Test
        @DisplayName("Удаление партии удаляет её GameHeaders")
        void shouldCascadeDeleteHeaders(@TempDir Path dir) throws SQLException {
            Path db = dir.resolve("base.kbf");
            try (Connection conn = open(db)) {
                KbfSchema.createV1(conn);
                KbfSchema.applyOpenPragmas(conn);

                try (Statement st = conn.createStatement()) {
                    st.execute("INSERT INTO Players(id, name) VALUES(1, 'A'), (2, 'B')");
                    st.execute("""
                            INSERT INTO Games(id, white_id, black_id, result, moves_blob)
                            VALUES(1, 1, 2, 1, X'01')
                            """);
                    st.execute("INSERT INTO GameHeaders(game_id, ord, key, value) VALUES(1, 0, 'Variant', 'Standard')");
                    st.execute("DELETE FROM Games WHERE id = 1");
                }

                try (Statement st = conn.createStatement();
                     ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM GameHeaders")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getInt(1)).isZero();
                }
            }
        }
    }
}