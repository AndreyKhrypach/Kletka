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

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("KbfMovesCodec - структурный SAN (формат 1.1)")
class KbfMovesCodecTest {

    private static String roundTrip(String body, int result, boolean blackFirst) {
        KbfMovesCodec.Encoded enc = KbfMovesCodec.encode(body);
        return KbfMovesCodec.decode(enc.moves(), enc.notes(), result, blackFirst);
    }

    @Nested
    @DisplayName("Размер")
    class Size {

        @Test
        @DisplayName("2 байта на полуход (без уточнений)")
        void shouldUseTwoBytesPerPly() {
            var enc = KbfMovesCodec.encode("1. e4 e5 2. Nf3 Nc6 1-0");

            assertThat(enc.moveCount()).isEqualTo(4);
            assertThat(enc.moves()).hasSize(1 + 4 * 2);
            assertThat(enc.notes()).isNull();
        }

        @Test
        @DisplayName("Уточнение добавляет 1 байт")
        void shouldAddByteForDisambiguation() {
            var enc = KbfMovesCodec.encode("1. Nbd2 R1e2 1-0");

            assertThat(enc.moveCount()).isEqualTo(2);
            assertThat(enc.moves()).hasSize(1 + 2 * 2 + 2);
        }
    }

    @Nested
    @DisplayName("Round-trip")
    class RoundTrip {

        @Test
        @DisplayName("Ходы, номера и результат восстанавливаются")
        void shouldRebuildCanonical() {
            assertThat(roundTrip("1. e4 e5 2. Nf3 Nc6 1-0", KbfFormat.RESULT_WHITE_WIN, false))
                    .isEqualTo("1. e4 e5 2. Nf3 Nc6 1-0");
        }

        @Test
        @DisplayName("Взятия, рокировки, превращения, шах и мат")
        void shouldKeepSpecialMoves() {
            String body = "1. e4 d5 2. exd5 Nf6 3. d4 O-O 4. Bg5 h6 5. Bh4 g5 6. Bg3 Nh5 "
                    + "7. Qxh5 Qxd5 8. O-O-O a1=Q+ 9. Kb1 Qxh1# 1-0";

            assertThat(roundTrip(body, KbfFormat.RESULT_WHITE_WIN, false)).isEqualTo(body);
        }

        @Test
        @DisplayName("Уточнения, суффиксы !?, NAG, комментарии и варианты")
        void shouldKeepNotes() {
            String body = "1. e4!? {Хороший ход} e5 $1 2. Nf3 (2. f4 exf4 3. Nf3) Nc6 1-0";

            assertThat(roundTrip(body, KbfFormat.RESULT_WHITE_WIN, false)).isEqualTo(body);
        }

        @Test
        @DisplayName("Нормализация: 0-0, e8Q, 1.e4")
        void shouldNormalize() {
            assertThat(roundTrip("1.e4 e5 2.Nf3 Nc6 3. 0-0 1-0", KbfFormat.RESULT_WHITE_WIN, false))
                    .isEqualTo("1. e4 e5 2. Nf3 Nc6 3. O-O 1-0");
        }

        @Test
        @DisplayName("Позиция из FEN: первым идёт ход чёрных")
        void shouldStartWithBlack() {
            assertThat(roundTrip("1... Nf6 2. g3 d5 1-0", KbfFormat.RESULT_WHITE_WIN, true))
                    .isEqualTo("1... Nf6 2. g3 d5 1-0");
        }

        @Test
        @DisplayName("Пустое тело — только результат")
        void shouldHandleEmptyBody() {
            var enc = KbfMovesCodec.encode("   ");

            assertThat(enc.moveCount()).isZero();
            assertThat(KbfMovesCodec.decode(enc.moves(), enc.notes(),
                    KbfFormat.RESULT_DRAW, false)).isEqualTo("1/2-1/2");
        }

        @Test
        @DisplayName("Комментарий до первого хода и в конце партии")
        void shouldKeepBoundaryComments() {
            String body = "{Заголовок} 1. e4 e5 {Конец} 1-0";

            assertThat(roundTrip(body, KbfFormat.RESULT_WHITE_WIN, false)).isEqualTo(body);
        }
    }

    @Nested
    @DisplayName("Надёжность")
    class Robustness {

        @Test
        @DisplayName("Мусорный токен сохраняется вербатим и не ломает разбор")
        void shouldSurviveGarbage() {
            String body = "1. e4 xyzd5 2. d4 1-0";

            KbfMovesCodec.Encoded enc = KbfMovesCodec.encode(body);
            String out = KbfMovesCodec.decode(enc.moves(), enc.notes(),
                    KbfFormat.RESULT_WHITE_WIN, false);

            assertThat(enc.moveCount()).isEqualTo(2);          // распознаны e4 и d4
            assertThat(out).contains("1. e4").contains("xyzd5").contains("d4").contains("1-0");
        }

        @Test
        @DisplayName("Неизвестная версия блоба — понятная ошибка")
        void shouldRejectUnknownVersion() {
            org.assertj.core.api.Assertions
                    .assertThatThrownBy(() -> KbfMovesCodec.decodeMoves(new byte[]{9, 0, 0}))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("версия");
        }

        @Test
        @DisplayName("decodeMoves отдаёт SAN-токены")
        void shouldDecodeToSan() {
            var enc = KbfMovesCodec.encode("1. e4 c5 2. Nf3 1-0");

            assertThat(KbfMovesCodec.decodeMoves(enc.moves()))
                    .containsExactly("e4", "c5", "Nf3");
        }
    }
}