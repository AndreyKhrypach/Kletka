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
package Khrypach.Andrey.chess.kletka.gui.book;

import Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageManager;
import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.move.Move;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BookToPgnConverterTest {

    private final LanguageManager lang = LanguageManager.getInstance();

    /** Легальная линия без транспозиций: 8 полуходов, включая рокировку в конце. */
    private static final String[] RUY = {
            "e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "a7a6", "b5a4", "g8f6"
    };

    private static final String[] ROOT_PRIORITY = {
            "e2e4", "d2d4", "c2c4", "g1f3", "b1c3", "b2b4", "f2f4", "b2b3", "g2g3", "g2g4"
    };

    private PolyglotBookParser parser;
    private final Map<Long, List<PolyglotEntry>> book = new HashMap<>();

    @BeforeEach
    void setUp() {
        book.clear();
        parser = mock(PolyglotBookParser.class);
        when(parser.findAllEntries(anyLong()))
                .thenAnswer(inv -> book.getOrDefault(inv.<Long>getArgument(0), List.of()));
    }

    // ============================================================
    // БАЗОВЫЕ ПРАВИЛА
    // ============================================================

    @Test
    @DisplayName("Пустая книга: только заголовки и терминатор")
    void emptyBook() {
        var result = convert(BookToPgnConverter.Options.defaults(), null, "empty.bin");

        assertTrue(result.pgn().startsWith("[Event "));
        assertTrue(result.pgn().contains("[Result \"*\"]"));
        assertTrue(result.pgn().endsWith(" *"));
        assertEquals(0, result.nodes());
        assertEquals(0, result.positions());
        assertEquals(0, result.transpositions());
        assertFalse(result.cancelled());
    }

    @Test
    @DisplayName("Дефолтные лимиты: 60 полуходов, ширина 10")
    void defaultOptions() {
        var o = BookToPgnConverter.Options.defaults();
        assertEquals(60, o.maxPly());
        assertEquals(10, o.width());
        assertEquals(200_000, o.nodesPerRoot());
    }

    @Test
    @DisplayName("Корень <= 10: главная линия по приоритету, а не по весу")
    void rootMainLineFollowsPriorityNotWeight() {
        entryAt(new Board(), "d2d4", 100);   // легче, но выше в ROOT_PRIORITY (индекс 1)
        entryAt(new Board(), "g1f3", 900);   // тяжелее, но ниже (индекс 3)
        entryAt(new Board(), "c2c4", 500);

        var pgn = convert(BookToPgnConverter.Options.defaults(), null, "b.bin").pgn();

        assertTrue(pgn.contains("1. d4 (1. Nf3) (1. c4)"), pgn); // d4 — главная, варианты по весу
        assertTrue(parensBalanced(pgn));
    }

    @Test
    @DisplayName("Корень > 10: в дерево попадают только ходы из списка приоритетов")
    void rootWiderThanTenKeepsOnlyPriorityMoves() {
        for (String uci : ROOT_PRIORITY) {
            entryAt(new Board(), uci, 10);
        }
        // «Лишние» ходы с огромным весом не должны попасть в PGN вообще
        entryAt(new Board(), "a2a3", 9999);
        entryAt(new Board(), "h2h3", 9999);
        entryAt(new Board(), "e2e3", 9999);

        var pgn = convert(BookToPgnConverter.Options.defaults(), null, "b.bin").pgn();

        assertTrue(pgn.contains("1. e4"), pgn);          // e4 — главная
        assertEquals(9, count(pgn, "("));                // 10 приоритетных - главная
        assertFalse(hasMove(pgn, "a3"), pgn);
        assertFalse(hasMove(pgn, "h3"), pgn);
        assertFalse(hasMove(pgn, "e3"), pgn);
        assertTrue(parensBalanced(pgn));
    }

    @Test
    @DisplayName("Внутренняя ширина: главная по весу + (width-1) вариантов")
    void innerWidthIsLimited() {
        var opts = new BookToPgnConverter.Options(60, 3, 200_000, 500);
        entryAt(new Board(), "e2e4", 1000);
        Board afterE4 = position("e2e4");
        entryAt(afterE4, "e7e5", 900);
        entryAt(afterE4, "c7c5", 800);
        entryAt(afterE4, "e7e6", 700);
        entryAt(afterE4, "c7c6", 600);
        entryAt(afterE4, "d7d5", 500);

        var pgn = convert(opts, null, "b.bin").pgn();

        assertTrue(pgn.contains("1. e4 e5"), pgn);       // e5 — продолжение (по весу)
        assertEquals(2, count(pgn, "(1... "), pgn);      // c5 и e6 — варианты
        assertTrue(pgn.contains("(1... c5)"), pgn);
        assertTrue(pgn.contains("(1... e6)"), pgn);
        assertFalse(hasMove(pgn, "c6"), pgn);
        assertFalse(hasMove(pgn, "d5"), pgn);
        assertTrue(parensBalanced(pgn));
    }

    @Test
    @DisplayName("Потолок глубины: ply > maxPly не пишется")
    void plyCapIsRespected() {
        var opts = new BookToPgnConverter.Options(6, 10, 200_000, 500);
        addLine(1000, RUY);

        var result = convert(opts, null, "b.bin");

        assertEquals(6, result.nodes());
        assertEquals(6, result.positions());
        assertTrue(result.pgn().contains("3. Bb5 a6"), result.pgn());    // ровно 6 полуходов
        assertFalse(hasMove(result.pgn(), "Ba4"), result.pgn());         // 7-й полуход не пишется
        assertFalse(hasMove(result.pgn(), "Nf6"), result.pgn());         // 8-й тоже
        assertFalse(result.pgn().contains("4. "), result.pgn());
        assertTrue(result.pgn().endsWith(" *"));
    }

    // ============================================================
    // ТРАНСПОЗИЦИИ
    // ============================================================

    @Test
    @DisplayName("Транспозиция: комментарий + поддерево не раскрывается")
    void transpositionIsCommentedAndNotExpanded() {
        entryAt(new Board(), "g1f3", 900);                 // приоритетная главная
        entryAt(new Board(), "b1c3", 100);
        entryAt(position("g1f3"), "g8f6", 500);
        entryAt(position("g1f3", "g8f6"), "b1c3", 500);
        entryAt(position("g1f3", "g8f6", "b1c3"), "b8c6", 500);
        entryAt(position("b1c3"), "b8c6", 500);
        entryAt(position("b1c3", "b8c6"), "g1f3", 500);
        entryAt(position("b1c3", "b8c6", "g1f3"), "g8f6", 500);

        var result = convert(BookToPgnConverter.Options.defaults(), null, "b.bin");

        // Ожидаемый текст берём из того же ключа, что и конвертер —
        // тест не зависит от текущего языка (ru/en/zh)
        String expectedComment = "{"
                + lang.get(LanguageKeys.BOOK_PGN_COMMENT_FOR_MOVE)
                + "2... Nf6}";

        assertEquals(1, result.transpositions(), result.pgn());
        assertEquals(1, count(result.pgn(), expectedComment), result.pgn());
        assertTrue(result.pgn().endsWith("Nc6 " + expectedComment + " *"), result.pgn());
        assertEquals(8, result.nodes(), result.pgn());
        assertTrue(parensBalanced(result.pgn()));
    }

    // ============================================================
    // ФИЛЬТРАЦИЯ / БЮДЖЕТ / ОТМЕНА
    // ============================================================

    @Test
    @DisplayName("Нелегальные и нулевые по весу записи игнорируются")
    void illegalAndZeroWeightEntriesAreIgnored() {
        entryAt(new Board(), "e2e5", 9000);   // нелегальный
        entryAt(new Board(), "d2d4", 0);      // вес < 1

        var result = convert(BookToPgnConverter.Options.defaults(), null, "b.bin");

        assertEquals(0, result.nodes());
        assertTrue(result.pgn().endsWith(" *"));
    }

    @Test
    @DisplayName("Бюджет nodesPerRoot ограничивает поддерево корневого хода")
    void nodesPerRootBoundsSubtree() {
        var opts = new BookToPgnConverter.Options(60, 10, 4, 1);
        addLine(1000, RUY);

        var result = convert(opts, null, "b.bin");

        assertTrue(result.nodes() <= 1 + opts.nodesPerRoot(), "nodes=" + result.nodes());
        assertTrue(result.pgn().endsWith(" *"));
        assertTrue(parensBalanced(result.pgn()));
    }

    @Test
    @DisplayName("Отмена: cancelled=true и без терминатора")
    void cancellationStopsConversion() {
        addLine(1000, RUY);
        var listener = new BookToPgnConverter.Listener() {
            private int calls;

            @Override
            public void onProgress(int positions, int nodes) {
            }

            @Override
            public boolean isCancelled() {
                return ++calls > 3;
            }
        };

        var result = new BookToPgnConverter(BookToPgnConverter.Options.defaults(), listener)
                .convert(parser, null, "b.bin");

        assertTrue(result.cancelled());
        assertFalse(result.pgn().endsWith("*"));
    }

    // ============================================================
    // ЗАГОЛОВКИ / РЕДАКТОР
    // ============================================================

    @Test
    @DisplayName("Кавычки в имени книги экранируются")
    void headersEscapeQuotes() {
        var pgn = convert(BookToPgnConverter.Options.defaults(), null, "my \"book\".bin").pgn();

        assertTrue(pgn.contains("[White \"my 'book'.bin\"]"), pgn);
        assertTrue(pgn.contains("[Black \"my 'book'.bin\"]"), pgn);
    }

    @Test
    @DisplayName("Несохранённые правки BookEditor добавляются к книге")
    void dirtyEditorEntriesAreMerged() {
        entryAt(new Board(), "e2e4", 100);
        long rootKey = ZobristHasher.calculateWithoutCache(new Board());

        PolyglotEntry dirty = entry("f2f4", 999);   // мок до стаббинга editor
        BookEditor editor = mock(BookEditor.class);
        when(editor.getDirtyEntries()).thenReturn(Map.of(rootKey, List.of(dirty)));

        var pgn = convert(BookToPgnConverter.Options.defaults(), editor, "b.bin").pgn();

        assertTrue(pgn.contains("1. e4 (1. f4)"), pgn);
    }

    // ============================================================
    // ВСПОМОГАТЕЛЬНОЕ
    // ============================================================

    private BookToPgnConverter.Result convert(BookToPgnConverter.Options options,
                                              BookEditor editor,
                                              String name) {
        return new BookToPgnConverter(options, null).convert(parser, editor, name);
    }

    /** Мок записи книги: не зависит от конструктора PolyglotEntry. */
    private static PolyglotEntry entry(String uci, int weight) {
        PolyglotEntry e = mock(PolyglotEntry.class);
        when(e.getUciMove()).thenReturn(uci);
        when(e.weight()).thenReturn(weight);
        return e;
    }

    private void entryAt(Board position, String uci, int weight) {
        long key = ZobristHasher.calculateWithoutCache(position);
        book.computeIfAbsent(key, k -> new ArrayList<>()).add(entry(uci, weight));
    }

    /** Добавляет веса по всей линии: узел i — позиция после первых i ходов. */
    private void addLine(int weight, String... uciMoves) {
        for (int i = 0; i < uciMoves.length; i++) {
            entryAt(position(Arrays.copyOfRange(uciMoves, 0, i)), uciMoves[i], weight);
        }
    }

    private static Board position(String... uciMoves) {
        Board board = new Board();
        for (String uci : uciMoves) {
            board.doMove(legalMove(board, uci));
        }
        return board;
    }

    private static Move legalMove(Board board, String uci) {
        return board.legalMoves().stream()
                .filter(m -> toUci(m).equals(uci))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("нелегальный ход в тесте: " + uci));
    }

    private static String toUci(Move move) {
        StringBuilder uci = new StringBuilder(5)
                .append(move.getFrom().toString().toLowerCase())
                .append(move.getTo().toString().toLowerCase());
        Piece promotion = move.getPromotion();
        if (promotion != null && promotion != Piece.NONE) {
            uci.append(switch (promotion) {
                case WHITE_QUEEN, BLACK_QUEEN -> "q";
                case WHITE_ROOK, BLACK_ROOK -> "r";
                case WHITE_BISHOP, BLACK_BISHOP -> "b";
                case WHITE_KNIGHT, BLACK_KNIGHT -> "n";
                default -> "";
            });
        }
        return uci.toString();
    }

    private static int count(String text, String token) {
        int n = 0;
        for (int i = text.indexOf(token); i >= 0; i = text.indexOf(token, i + token.length())) {
            n++;
        }
        return n;
    }

    private static boolean hasMove(String pgn, String san) {
        return Pattern.compile("(?<![\\w-])" + Pattern.quote(san) + "(?![\\w-])")
                .matcher(pgn).find();
    }

    private static boolean parensBalanced(String pgn) {
        int depth = 0;
        for (char c : pgn.toCharArray()) {
            if (c == '(') depth++;
            else if (c == ')') depth--;
            if (depth < 0) return false;
        }
        return depth == 0;
    }
}