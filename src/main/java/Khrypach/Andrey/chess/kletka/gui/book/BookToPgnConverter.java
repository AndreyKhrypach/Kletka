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
import Khrypach.Andrey.chess.kletka.gui.model.SanGenerator;
import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.move.Move;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Конвертер Polyglot-книги в PGN-текст (обратная операция к TreeToBookExporter).
 * <p>
 * Дерево не строится: PGN пишется потоково в StringBuilder, поэтому память
 * тратится только на карту раскрытых позиций (long -> срез хода).
 * <p>
 * Правила:
 * - ширина 10 на каждом узле (включая корень);
 * - корень при > 10 ходов: только e4/d4/c4/Nf3/Nc3/b4/f4/b3/g3/g4;
 *   главная линия — первый присутствующий по этому порядку, остальные по весу;
 * - глубже: первый по весу — продолжение, остальные — варианты (по весу);
 * - потолок absolute ply = 60;
 * - бюджет 200 000 узлов на каждый корневой вариант, fair-share DFS (FLOOR = 500);
 * - транспозиция: поддерево не раскрывается, пишется
 *   {@code {см. позицию после 12... Nf6}} (SAN берётся из буфера как записан).
 * <p>
 * Потокобезопасность: JavaFX не трогает, вызывать из фонового потока.
 */
public final class BookToPgnConverter {

    private static final Logger log = LoggerFactory.getLogger(BookToPgnConverter.class);

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy.MM.dd");

    /** Приоритет главной линии на корне (UCI). */
    private static final List<String> ROOT_PRIORITY = List.of(
            "e2e4", "d2d4", "c2c4", "g1f3", "b1c3", "b2b4", "f2f4", "b2b3", "g2g3", "g2g4");

    private static final Comparator<Candidate> BY_WEIGHT =
            Comparator.comparingInt(Candidate::weight).reversed();

    private static final long MISSING = LongLongMap.MISSING;

    public record Options(int maxPly, int width, int nodesPerRoot, int floor) {
        public static Options defaults() {
            return new Options(60, 10, 200_000, 500);
        }
    }

    /** @param cancelled true — пользователь нажал «Отмена», результат использовать нельзя */
    public record Result(String pgn, int nodes, int positions, int transpositions, boolean cancelled) {
    }

    public interface Listener {
        void onProgress(int positions, int nodes);

        default boolean isCancelled() {
            return false;
        }
    }

    private record Candidate(Move move, String uci, int weight) {
    }

    private final LanguageManager lang = LanguageManager.getInstance();
    private final Options options;
    private final Listener listener;

    private final StringBuilder sb = new StringBuilder(1 << 20);
    private final LongLongMap canonical = new LongLongMap(1 << 14);

    private PolyglotBookParser parser;
    private BookEditor editor;

    private boolean needSpace;
    private boolean afterVariation;
    private int lastTokenOffset;
    private int lastTokenLength;
    private int nodes;
    private int positions;
    private int transpositions;
    private boolean cancelled;

    public BookToPgnConverter(Options options, Listener listener) {
        this.options = options != null ? options : Options.defaults();
        this.listener = listener;
    }

    // ============================================================
    // ВХОД
    // ============================================================

    public Result convert(PolyglotBookParser parser, BookEditor editor, String bookName) {
        this.parser = Objects.requireNonNull(parser, "parser");
        this.editor = editor;
        this.sb.setLength(0);
        this.canonical.clear();
        this.needSpace = false;
        this.afterVariation = false;
        this.nodes = 0;
        this.positions = 0;
        this.transpositions = 0;
        this.cancelled = false;

        Board start = new Board();
        appendHeaders(bookName);

        long rootKey = ZobristHasher.calculateWithoutCache(start);
        canonical.put(rootKey, 0L);   // len == 0 → начальная позиция, комментарий не пишем

        List<Candidate> roots = candidates(start, rootKey, true);
        if (roots.isEmpty()) {
            sb.append(" *");
            log.info("[BOOK→PGN] пустая книга");
            return new Result(sb.toString(), 0, 0, 0, false);
        }

        Candidate main = roots.get(0);
        writeMoveToken(1, san(start, main), false);
        Board mainChild = applyMove(start, main);
        boolean mainTransposed = finishChild(mainChild, 1);

        for (int i = 1; i < roots.size() && !stop(); i++) {
            Candidate alt = roots.get(i);
            appendSeparator();
            sb.append('(');
            needSpace = false;
            afterVariation = false;

            writeMoveToken(1, san(start, alt), true);
            Board altChild = applyMove(start, alt);
            boolean altTransposed = finishChild(altChild, 1);

            if (!altTransposed && altChild != null && !stop()) {
                writeNode(altChild, 2, options.nodesPerRoot());
            }
            sb.append(')');
            needSpace = true;
            afterVariation = true;
        }

        if (!mainTransposed && mainChild != null && !stop()) {
            writeNode(mainChild, 2, options.nodesPerRoot());
        }

        if (!cancelled) {
            sb.append(" *");
        }

        log.info("[BOOK→PGN] узлов={}, позиций={}, транспозиций={}, отменено={}",
                nodes, positions, transpositions, cancelled);
        return new Result(sb.toString(), nodes, positions, transpositions, cancelled);
    }

    // ============================================================
    // DFS
    // ============================================================

    private int writeNode(Board board, int ply, int budget) {
        if (ply > options.maxPly() || budget <= 0 || stop()) {
            return 0;
        }

        long key = ZobristHasher.calculateWithoutCache(board);
        List<Candidate> cands = candidates(board, key, false);
        if (cands.isEmpty()) {
            return 0;
        }

        int used = 0;
        int remaining = budget;

        // ===== ПРОДОЛЖЕНИЕ ЛИНИИ (первый по весу) =====
        Candidate main = cands.get(0);
        writeMoveToken(ply, san(board, main), false);
        Board mainChild = applyMove(board, main);
        boolean mainTransposed = finishChild(mainChild, ply);
        used++;

        // ===== АЛЬТЕРНАТИВЫ (сразу после хода, fair-share по бюджету) =====
        for (int i = 1; i < cands.size() && remaining > used && !stop(); i++) {
            int left = cands.size() - i;
            int share = Math.max(options.floor(),
                    (remaining - used - options.floor() * (left - 1)) / left);
            share = Math.max(0, Math.min(share, remaining - used));
            if (share <= 0) break;

            Candidate alt = cands.get(i);
            appendSeparator();
            sb.append('(');
            needSpace = false;
            afterVariation = false;

            writeMoveToken(ply, san(board, alt), true);
            Board altChild = applyMove(board, alt);
            boolean altTransposed = finishChild(altChild, ply);
            used++;

            if (!altTransposed && altChild != null && !stop()) {
                used += writeNode(altChild, ply + 1, share);
            }
            sb.append(')');
            needSpace = true;
            afterVariation = true;
        }

        // ===== СВОЁ ПОДДЕРЕВО =====
        if (!mainTransposed && mainChild != null && remaining > used && !stop()) {
            used += writeNode(mainChild, ply + 1, remaining - used);
        }
        return used;
    }

    /**
     * Проверяет транспозицию, при повторе пишет комментарий и возвращает true
     * (поддерево раскрывать не нужно).
     */
    private boolean finishChild(Board child, int ply) {
        if (child == null) {
            return true;
        }
        long key = ZobristHasher.calculateWithoutCache(child);
        long canon = canonical.get(key);

        if (canon != MISSING) {
            String text = canonicalText(canon);
            if (text != null) {
                appendSeparator();
                sb.append("{").append(lang.get(LanguageKeys.BOOK_PGN_COMMENT_FOR_MOVE)).append(text).append('}');
                needSpace = true;
            }
            transpositions++;
            return true;
        }

        if (lastTokenLength > 0) {
            canonical.put(key, pack(lastTokenOffset, lastTokenLength, ply));
        }
        positions++;
        if (listener != null && (positions & 0xFF) == 0) {
            listener.onProgress(positions, nodes);
        }
        return false;
    }

    // ============================================================
    // ЗАПИСЬ ТОКЕНОВ PGN
    // ============================================================

    private void writeMoveToken(int ply, String san, boolean forceNumber) {
        appendSeparator();
        boolean isWhite = (ply & 1) == 1;
        int number = (ply + 1) >>> 1;

        if (isWhite) {
            sb.append(number).append(". ");
            afterVariation = false;
        } else if (forceNumber || afterVariation) {
            sb.append(number).append("... ");
            afterVariation = false;
        }

        lastTokenOffset = sb.length();
        sb.append(san);
        lastTokenLength = sb.length() - lastTokenOffset;

        needSpace = true;
        nodes++;
    }

    private void appendSeparator() {
        if (needSpace) {
            sb.append(' ');
            needSpace = false;
        }
    }

    private void appendHeaders(String bookName) {
        String name = escapeTag(bookName != null ? bookName : "book.bin");
        sb.append("[Event \"").append(lang.get(LanguageKeys.BOOK_PGN_EVENT)).append("\"]\n");
        sb.append("[Site \"").append(lang.get(LanguageKeys.BOOK_PGN_SITE)).append("\"]\n");
        sb.append("[Date \"").append(DATE.format(LocalDate.now())).append("\"]\n");
        sb.append("[Round \"?\"]\n");
        sb.append("[White \"").append(name).append("\"]\n");
        sb.append("[Black \"").append(name).append("\"]\n");
        sb.append("[Result \"*\"]\n\n");
        needSpace = false;
        afterVariation = false;
    }

    private static String escapeTag(String value) {
        return value.replace('"', '\'');
    }

    // ============================================================
    // ТРАНСПОЗИЦИИ: УПАКОВКА СРЕЗА
    // ============================================================

    private static long pack(int offset, int length, int ply) {
        return ((long) offset << 13) | ((long) (length & 0x3F) << 7) | (ply & 0x7F);
    }

    /**
     * Собирает текст хода-прибытия: SAN берётся из буфера как записан
     * (с x, +, #, O-O), номер и точки восстанавливаются из ply —
     * у чёрных в тексте PGN номера может не быть.
     */
    private String canonicalText(long packed) {
        int length = (int) ((packed >>> 7) & 0x3F);
        if (length == 0) {
            return null;   // начальная позиция — не комментируем
        }
        int offset = (int) (packed >>> 13);
        int ply = (int) (packed & 0x7F);
        String san = sb.substring(offset, offset + length);
        int number = (ply + 1) >>> 1;
        return (ply & 1) == 1 ? number + ". " + san : number + "... " + san;
    }

    // ============================================================
    // КАНДИДАТЫ
    // ============================================================

    private List<Candidate> candidates(Board board, long key, boolean isRoot) {
        Map<String, Integer> weights = new HashMap<>();
        mergeWeights(weights, parser.findAllEntries(key));
        if (editor != null) {
            mergeWeights(weights, editor.getDirtyEntries().get(key));
        }
        if (weights.isEmpty()) {
            return List.of();
        }

        List<Candidate> all = new ArrayList<>();
        for (Move move : board.legalMoves()) {          // один вызов на позицию
            String uci = toUci(move);
            Integer weight = weights.get(uci);
            if (weight != null) {
                all.add(new Candidate(move, uci, weight));
            }
        }
        if (all.isEmpty()) {
            return List.of();
        }

        all.sort(BY_WEIGHT);
        if (!isRoot) {
            return all.size() > options.width()
                    ? new ArrayList<>(all.subList(0, options.width()))
                    : all;
        }
        return orderRoot(all);
    }

    private void mergeWeights(Map<String, Integer> target, List<PolyglotEntry> entries) {
        if (entries == null) {
            return;
        }
        for (PolyglotEntry entry : entries) {
            if (entry.weight() < 1) continue;
            target.merge(entry.getUciMove(), entry.weight(), Math::max);
        }
    }

    private List<Candidate> orderRoot(List<Candidate> byWeight) {
        if (byWeight.size() > options.width()) {
            List<Candidate> priority = new ArrayList<>();
            for (String uci : ROOT_PRIORITY) {
                for (Candidate c : byWeight) {
                    if (c.uci().equals(uci)) {
                        priority.add(c);
                        break;
                    }
                }
            }
            if (priority.isEmpty()) {
                return new ArrayList<>(byWeight.subList(0, options.width()));
            }
            Candidate main = priority.remove(0);
            priority.sort(BY_WEIGHT);
            List<Candidate> result = new ArrayList<>(priority.size() + 1);
            result.add(main);
            result.addAll(priority);
            return result;
        }

        var mainRef = new Object() {
            Candidate main = null;
        };
        for (String uci : ROOT_PRIORITY) {
            for (Candidate c : byWeight) {
                if (c.uci().equals(uci)) {
                    mainRef.main = c;
                    break;
                }
            }
            if (mainRef.main != null) break;
        }
        if (mainRef.main == null) {
            mainRef.main = byWeight.get(0);
        }

        List<Candidate> rest = new ArrayList<>(byWeight);
        rest.removeIf(c -> c == mainRef.main);
        rest.sort(BY_WEIGHT);

        List<Candidate> result = new ArrayList<>(rest.size() + 1);
        result.add(mainRef.main);
        result.addAll(rest);
        return result;
    }

    // ============================================================
    // ВСПОМОГАТЕЛЬНЫЕ
    // ============================================================

    private String san(Board board, Candidate candidate) {
        Move move = candidate.move();
        Piece piece = board.getPiece(move.getFrom());
        boolean capture = board.getPiece(move.getTo()) != Piece.NONE;
        Piece promotion = move.getPromotion();
        if (promotion == Piece.NONE) {
            promotion = null;
        }
        return SanGenerator.generateSan(board, move, piece, capture, promotion);
    }

    private Board applyMove(Board board, Candidate candidate) {
        Board child = board.clone();
        try {
            child.doMove(candidate.move());
            return child;
        } catch (Exception e) {
            log.trace("[BOOK→PGN] пропущен нелегальный ход {}: {}", candidate.uci(), e.getMessage());
            return null;
        }
    }

    private boolean stop() {
        if (!cancelled && listener != null && listener.isCancelled()) {
            cancelled = true;
        }
        return cancelled;
    }

    private static String toUci(Move move) {
        StringBuilder uci = new StringBuilder(5);
        uci.append(move.getFrom().toString().toLowerCase())
                .append(move.getTo().toString().toLowerCase());
        Piece promotion = move.getPromotion();
        if (promotion != null && promotion != Piece.NONE) {
            uci.append(promotionChar(promotion));
        }
        return uci.toString();
    }

    private static String promotionChar(Piece piece) {
        return switch (piece) {
            case WHITE_QUEEN, BLACK_QUEEN -> "q";
            case WHITE_ROOK, BLACK_ROOK -> "r";
            case WHITE_BISHOP, BLACK_BISHOP -> "b";
            case WHITE_KNIGHT, BLACK_KNIGHT -> "n";
            default -> "";
        };
    }
}
