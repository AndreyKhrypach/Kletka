/*
 * Copyright (c) 2025 Andrey Khrypach
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package Khrypach.Andrey.chess.kletka.gui.visitor.impl;

import Khrypach.Andrey.chess.kletka.gui.model.MoveNode;
import Khrypach.Andrey.chess.kletka.gui.model.RootNode;
import Khrypach.Andrey.chess.kletka.gui.model.Variation;
import Khrypach.Andrey.chess.kletka.gui.visitor.VariationTreeTraverser;
import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("BookHtmlVisitor - Форматирование ходов в режиме книги")
class BookHtmlVisitorTest {

    @Test
    @DisplayName("Для хода белых должна отображаться одна точка после номера хода")
    void shouldRenderSingleDotForWhiteMoves() {
        RootNode root = new RootNode();
        Board startBoard = new Board();

        MoveNode whiteMove = new MoveNode(new Move(Square.E2, Square.E4), Piece.WHITE_PAWN, false, null);
        whiteMove.setAbsolutePly(1);
        whiteMove.setSavedFenBefore(startBoard.getFen());

        Variation var = new Variation("e4 (0)");
        var.addMove(whiteMove);
        var.setMainLine(true);
        var.setParentNodeRef(root);
        root.getSubVariations().add(var);

        BookHtmlVisitor visitor = new BookHtmlVisitor(14);
        VariationTreeTraverser traverser = new VariationTreeTraverser();
        traverser.setCurrentPosition(null, root);

        String html = traverser.traverseBook(root, visitor);

        assertThat(html).contains("<span class=\"move-number\">1.</span>");
        assertThat(html).doesNotContain("<span class=\"move-number\">1...</span>");
    }

    @Test
    @DisplayName("Для хода черных должно отображаться троеточие после номера хода")
    void shouldRenderEllipsisForBlackMoves() {
        RootNode root = new RootNode();
        Board board = new Board();
        Move e4 = new Move(Square.E2, Square.E4);
        MoveNode whiteMove = new MoveNode(e4, Piece.WHITE_PAWN, false, null);
        whiteMove.setAbsolutePly(1);
        whiteMove.setSavedFenBefore(board.getFen());
        board.doMove(e4);
        whiteMove.setSavedFenAfter(board.getFen());

        Variation whiteVar = new Variation("e4 (0)");
        whiteVar.addMove(whiteMove);
        whiteVar.setMainLine(true);
        root.getSubVariations().add(whiteVar);

        MoveNode blackMove1 = new MoveNode(new Move(Square.C7, Square.C5), Piece.BLACK_PAWN, false, null);
        blackMove1.setAbsolutePly(2);
        blackMove1.setSavedFenBefore(board.getFen());
        Variation blackVar1 = new Variation("c5 (0)");
        blackVar1.addMove(blackMove1);
        blackVar1.setMainLine(true);
        whiteMove.getSubVariations().add(blackVar1);

        MoveNode blackMove2 = new MoveNode(new Move(Square.E7, Square.E5), Piece.BLACK_PAWN, false, null);
        blackMove2.setAbsolutePly(2);
        blackMove2.setSavedFenBefore(board.getFen());
        Variation blackVar2 = new Variation("e5 (1)");
        blackVar2.addMove(blackMove2);
        whiteMove.getSubVariations().add(blackVar2);

        BookHtmlVisitor visitor = new BookHtmlVisitor(14);
        VariationTreeTraverser traverser = new VariationTreeTraverser();
        traverser.setCurrentPosition(whiteVar, whiteMove);

        String html = traverser.traverseBook(root, visitor);

        assertThat(html).contains("<span class=\"move-number\">1...</span>");
        assertThat(html).doesNotContain("<span class=\"move-number\">1.</span>");
    }

    @Test
    @DisplayName("На втором ходу черных должно отображаться 2...")
    void shouldRenderMoveNumberTwoWithEllipsisForBlackSecondMove() {
        RootNode root = new RootNode();
        Board board = new Board();
        board.loadFromFen("rnbqkbnr/pp1ppppp/8/2p5/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq - 1 2");

        MoveNode parentWhiteMove = new MoveNode(new Move(Square.G1, Square.F3), Piece.WHITE_KNIGHT, false, null);
        parentWhiteMove.setAbsolutePly(3);

        MoveNode blackSecondMove = new MoveNode(new Move(Square.D7, Square.D6), Piece.BLACK_PAWN, false, null);
        blackSecondMove.setAbsolutePly(4);
        blackSecondMove.setSavedFenBefore(board.getFen());

        Variation var = new Variation("d6 (0)");
        var.addMove(blackSecondMove);
        parentWhiteMove.getSubVariations().add(var);

        BookHtmlVisitor visitor = new BookHtmlVisitor(14);
        VariationTreeTraverser traverser = new VariationTreeTraverser();
        traverser.setCurrentPosition(null, parentWhiteMove);

        String html = traverser.traverseBook(root, visitor);

        assertThat(html).contains("<span class=\"move-number\">2...</span>");
        assertThat(html).doesNotContain("<span class=\"move-number\">2.</span>");
    }
}
