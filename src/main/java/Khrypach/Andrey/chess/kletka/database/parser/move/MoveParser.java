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

package Khrypach.Andrey.chess.kletka.database.parser.move;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Парсит отдельные ходы в PGN
 * Конвертирует SAN в Move и обратно
 * <p>
 * Все методы являются pure-функциями (без состояния)
 */
public class MoveParser {

    private static final Logger log = LoggerFactory.getLogger(MoveParser.class);

    /**
     * Конвертирует SAN в Move
     * Перенесено из PgnParser.convertSanToMove()
     */
    public Move convertSanToMove(String san, Board board) {
        if (san == null || board == null) return null;

        int end = trimEnd(san);
        int start = trimStart(san);
        if (start >= end) return null;

        if (regionEquals(san, start, end, "O-O") || regionEquals(san, start, end, "0-0")) {
            return board.getSideToMove() == Side.WHITE
                    ? new Move(Square.E1, Square.G1)
                    : new Move(Square.E8, Square.G8);
        }
        if (regionEquals(san, start, end, "O-O-O") || regionEquals(san, start, end, "0-0-0")) {
            return board.getSideToMove() == Side.WHITE
                    ? new Move(Square.E1, Square.C1)
                    : new Move(Square.E8, Square.C8);
        }
        return resolveSan(san, start, end, board);
    }

    /**
     * Находит ход по SAN с учетом превращения
     * Перенесено из PgnParser.findMoveBySan()
     */
    public Move findMoveBySan(String san, Board board) {
        if (san == null || board == null) return null;

        int end = trimEnd(san);
        int start = trimStart(san);
        if (start >= end) return null;

        if (regionEquals(san, start, end, "O-O") || regionEquals(san, start, end, "0-0")) {
            return findCastlingInLegal(board, true);
        }
        if (regionEquals(san, start, end, "O-O-O") || regionEquals(san, start, end, "0-0-0")) {
            return findCastlingInLegal(board, false);
        }
        return resolveSan(san, start, end, board);
    }

    private Move findCastlingInLegal(Board board, boolean kingside) {
        boolean white = board.getSideToMove() == Side.WHITE;
        Square from = white ? Square.E1 : Square.E8;
        Square to = kingside
                ? (white ? Square.G1 : Square.G8)
                : (white ? Square.C1 : Square.C8);
        for (Move mv : board.legalMoves()) {
            if (mv.getFrom() == from && mv.getTo() == to) return mv;
        }
        return null;
    }

    private Move resolveSan(String s, int start, int end, Board board) {
        Piece promotion = null;
        int bodyEnd = end;

        int eq = s.lastIndexOf('=', end - 1);
        if (eq >= start && eq + 1 < end) {
            promotion = charToPiece(s.charAt(eq + 1), board.getSideToMove());
            bodyEnd = eq;
        }
        if (bodyEnd - start < 2) return null;

        char toFileChar = s.charAt(bodyEnd - 2);
        char toRankChar = s.charAt(bodyEnd - 1);
        if (!isFile(toFileChar) || !isRank(toRankChar)) {
            return fallbackByDestination(s, start, bodyEnd, board);
        }
        Square to = squareAt(toFileChar - 'a', toRankChar - '1');

        int i = start;
        char pieceChar = 0;
        if (isPieceLetter(s.charAt(i))) {
            pieceChar = s.charAt(i);
            i++;
        }

        char disFileChar = 0;
        int disRank = -1;
        for (int k = i; k < bodyEnd - 2; k++) {
            char c = s.charAt(k);
            if (isFile(c)) disFileChar = c;
            else if (isRank(c)) disRank = c - '0';
            // 'x', 'X', ':' — взятие, для поиска не нужны
        }

        Side own = board.getSideToMove();
        Piece ownPawn = own == Side.WHITE ? Piece.WHITE_PAWN : Piece.BLACK_PAWN;
        boolean pawnMove = (pieceChar == 0);

        List<Move> legalMoves = board.legalMoves();
        for (int m = 0, n = legalMoves.size(); m < n; m++) {
            Move mv = legalMoves.get(m);
            if (mv.getTo() != to) continue;

            Square from = mv.getFrom();
            if (pawnMove) {
                if (board.getPiece(from) != ownPawn) continue;
            } else {
                Piece p = board.getPiece(from);
                if (p == Piece.NONE || p.getPieceSide() != own) continue;
                if (getPieceChar(p) != pieceChar) continue;
            }
            if (disFileChar != 0 && (char) ('a' + from.getFile().ordinal()) != disFileChar) continue;
            if (disRank >= 1 && from.getRank().ordinal() + 1 != disRank) continue;

            return (promotion != null) ? new Move(from, to, promotion) : mv;
        }
        // снисходительный fallback как в старом findMoveInternal (секция 4):
        // SAN не сошёлся по фигуре — отдаём любой легальный ход на эту клетку
        Move loose = findAnyMoveTo(board, to);
        return (loose != null && promotion != null)
                ? new Move(loose.getFrom(), loose.getTo(), promotion)
                : loose;
    }

    private Move findAnyMoveTo(Board board, Square to) {
        List<Move> legal = board.legalMoves();
        for (int i = 0, n = legal.size(); i < n; i++) {
            Move mv = legal.get(i);
            if (mv.getTo() == to) return mv;
        }
        return null;
    }

    private Move fallbackByDestination(String s, int start, int end, Board board) {
        int last = -1, prev = -1;
        for (int k = end - 1; k >= start; k--) {
            char c = s.charAt(k);
            if (isPieceLetter(c) || c == 'x' || c == 'X') continue;
            if (last < 0) { last = k; }
            else { prev = k; break; }
        }
        if (prev < 0) return null;

        char f = s.charAt(prev), r = s.charAt(last);
        if (!isFile(f) || !isRank(r)) return null;

        Square to = squareAt(f - 'a', r - '1');
        for (Move mv : board.legalMoves()) {
            if (mv.getTo() == to) return mv;
        }
        return null;
    }

    /**
     * Преобразует символ в Piece
     * Перенесено из PgnParser.charToPiece()
     */
    public Piece charToPiece(char c, Side side) {
        boolean isWhite = side == Side.WHITE;
        return switch (Character.toUpperCase(c)) {
            case 'R' -> isWhite ? Piece.WHITE_ROOK : Piece.BLACK_ROOK;
            case 'B' -> isWhite ? Piece.WHITE_BISHOP : Piece.BLACK_BISHOP;
            case 'N' -> isWhite ? Piece.WHITE_KNIGHT : Piece.BLACK_KNIGHT;
            default -> isWhite ? Piece.WHITE_QUEEN : Piece.BLACK_QUEEN;
        };
    }

    /**
     * Возвращает символ фигуры
     * Перенесено из PgnParser.getPieceChar()
     */
    public char getPieceChar(Piece piece) {
        return switch (piece) {
            case WHITE_KING, BLACK_KING -> 'K';
            case WHITE_QUEEN, BLACK_QUEEN -> 'Q';
            case WHITE_ROOK, BLACK_ROOK -> 'R';
            case WHITE_BISHOP, BLACK_BISHOP -> 'B';
            case WHITE_KNIGHT, BLACK_KNIGHT -> 'N';
            default -> ' ';
        };
    }

    // ========== helpers без аллокаций ==========

    private static boolean isSkippableSuffix(char c) {
        return c == ' ' || c == '\t' || c == '+' || c == '#' || c == '*';
    }

    private static boolean isFile(char c) { return c >= 'a' && c <= 'h'; }
    private static boolean isRank(char c) { return c >= '1' && c <= '8'; }

    private static boolean isPieceLetter(char c) {
        return c == 'K' || c == 'Q' || c == 'R' || c == 'B' || c == 'N';
    }

    private static boolean regionEquals(String s, int from, int to, String literal) {
        int n = to - from;
        if (n != literal.length()) return false;
        for (int k = 0; k < n; k++) {
            if (s.charAt(from + k) != literal.charAt(k)) return false;
        }
        return true;
    }

    private static Square squareAt(int fileIdx, int rankIdx) {
        return Square.squareAt(rankIdx * 8 + fileIdx);
    }

    /** Границы SAN без хвостовых +/#/* и пробелов. -1, если пусто. */
    private static int trimStart(String s) {
        int start = 0;
        while (start < s.length() && s.charAt(start) <= ' ') start++;
        return start;
    }

    private static int trimEnd(String s) {
        int end = s.length();
        while (end > 0 && isSkippableSuffix(s.charAt(end - 1))) end--;
        return end;
    }
}