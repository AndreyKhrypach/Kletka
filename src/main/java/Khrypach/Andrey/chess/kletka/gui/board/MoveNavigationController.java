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

package Khrypach.Andrey.chess.kletka.gui.board;

import Khrypach.Andrey.chess.kletka.database.eco.EcoEntry;
import Khrypach.Andrey.chess.kletka.database.eco.EcoService;
import Khrypach.Andrey.chess.kletka.engine.UciEngineManager;
import Khrypach.Andrey.chess.kletka.gui.book.BookManager;
import Khrypach.Andrey.chess.kletka.gui.book.PolyglotBookParser;
import Khrypach.Andrey.chess.kletka.gui.dialogs.DialogCoordinator;
import Khrypach.Andrey.chess.kletka.gui.dialogs.VariationChoiceDialog;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageManager;
import Khrypach.Andrey.chess.kletka.gui.model.*;
import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.move.Move;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import lombok.Getter;
import lombok.Setter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.List;
import java.util.stream.Collectors;

import static Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys.*;

/**
 * Контроллер для навигации по истории ходов с поддержкой вариантов
 * Новая версия с использованием ParentNode/RootNode/MoveNode
 */
public class MoveNavigationController {
    private static final Logger log = LoggerFactory.getLogger(MoveNavigationController.class);
    private final LanguageManager languageManager = LanguageManager.getInstance();

    private static final long ENGINE_UPDATE_DELAY_MS = 200;
    private static final long NAV_DEBOUNCE_MS = 300;
    private long lastNavTime = 0;

    // Корневой узел (начальная позиция)
    @Getter
    private RootNode rootNode;

    // Корневой вариант (содержит все первые ходы)
    @Getter
    private Variation rootVariation;

    // Главная линия (один из подвариантов корня)
    @Getter
    private Variation mainLine;

    // Текущий вариант и текущий узел
    @Getter
    @Setter
    private Variation currentVariation;
    @Getter
    @Setter
    private ParentNode currentNode;

    // Начальная доска (расставленная позиция)
    @Getter
    private Board initialPosition;

    // Флаг, что партия начинается с черных
    @Getter
    private boolean startWithBlack = false;

    // Сервис именования вариантов
    private final VariationNamingService namingService;

    // Компоненты UI
    @Getter
    private final ChessBoardView boardView;
    private final NotationView notationView;

    // Движок
    @Getter
    private final UciEngineManager engineManager;
    private boolean engineUpdateScheduled = false;

    @Getter
    private Runnable onPositionChanged;

    @Getter
    private PathBuilder pathBuilder;

    @Getter
    private BoardReconstructor boardReconstructor;

    @Getter
    private DialogCoordinator dialogCoordinator;

    @Getter
    private VariationManager variationManager;

    // Текущий найденный дебют
    @Getter
    private String currentEco = "";
    @Getter
    private String currentOpeningName = "";
    private boolean openingFound = false;

    // Для BOOK режима
    @Getter
    @Setter
    private int selectedVariationIndex = 0;
    private List<Variation> currentVariations = new ArrayList<>();

    @Getter
    @Setter
    private PolyglotBookParser bookParser;

    /**
     * Текущий режим навигации
     */
    @Getter
    private NavigationMode navigationMode = NavigationMode.PGN;

    // ← Callback при изменении дерева
    @Getter
    @Setter
    private Runnable onTreeChanged;

    public MoveNavigationController(ChessBoardView boardView, NotationView notationView) {
        this.boardView = boardView;
        this.notationView = notationView;
        this.namingService = new VariationNamingService();
        this.engineManager = UciEngineManager.getInstance();

        // Инициализируем пустое дерево
        initializeEmptyTree();

        this.pathBuilder = new PathBuilder(rootVariation, mainLine);
        this.boardReconstructor = new BoardReconstructor(pathBuilder, initialPosition, startWithBlack);
        this.dialogCoordinator = new DialogCoordinator(boardView, rootNode, rootVariation, mainLine);
        this.variationManager = new VariationManager(rootNode, rootVariation, mainLine, boardReconstructor, namingService);
        this.variationManager.setNavigationMode(navigationMode);
    }

    /**
     * Инициализирует пустое дерево вариантов
     */
    private void initializeEmptyTree() {
        rootNode = new RootNode();
        rootVariation = new Variation(languageManager.get(LanguageKeys.ROOT));
        rootVariation.setFirstNode(rootNode);
        rootVariation.setMainLine(false);

        // Создаем главную линию как подвариант корня
        mainLine = new Variation(languageManager.get(MAIN_LINE));
        mainLine.setMainLine(true);
        mainLine.setParentVariation(rootVariation);
        mainLine.setParentNodeRef(rootNode);

        currentVariation = rootVariation;
        currentNode = rootNode;
    }

    /**
     * Сбрасывает контроллер с новой доской
     */
    public void resetWithNewBoard(Board newBoard, boolean startWithBlack) {
        log.debug("resetWithNewBoard - newBoard: {}", newBoard != null ? newBoard.getFen() : "null");

        this.initialPosition = newBoard != null ? newBoard.clone() : null;

        log.debug("resetWithNewBoard - initialPosition: {}", initialPosition != null ? initialPosition.getFen() : "null");

        this.startWithBlack = startWithBlack;

        initializeEmptyTree();

        if (rootVariation != null && rootVariation.getFirstNode() == null) {
            rootVariation.setFirstNode(new RootNode());
        }

        this.pathBuilder = new PathBuilder(rootVariation, mainLine);
        this.boardReconstructor = new BoardReconstructor(pathBuilder, initialPosition, startWithBlack);
        this.dialogCoordinator = new DialogCoordinator(boardView, rootNode, rootVariation, mainLine);

        variationManager.updateState(rootNode, rootVariation, mainLine);
        variationManager.setBoardReconstructor(this.boardReconstructor);

        if (boardView != null) {
            if (initialPosition != null) {
                boardView.setBoard(initialPosition.clone());
            } else {
                Board startBoard = new Board();
                if (startWithBlack) startBoard.setSideToMove(Side.BLACK);
                boardView.refreshBoard();
                boardView.setBoard(startBoard);
            }
        }

        if (notationView != null) {
            notationView.refreshFromMainLine();
        }

        notifyPositionChanged();
        if (isStandardStartingPosition()) {
            resetOpening();
        } else {
            clearOpeningInfo();
        }
    }

    /**
     * Устанавливает начальную позицию (при расстановке)
     */
    public void setInitialPosition(Board board) {
        this.initialPosition = board != null ? board.clone() : null;
    }

    /**
     * Сбрасывает начальную позицию
     */
    public void resetInitialPosition() {
        this.initialPosition = null;
    }

    private void notifyTreeChanged() {
        if (onTreeChanged != null) onTreeChanged.run();
    }

    /**
     * Переход к первому ходу (корневой узел)
     */
    public void goToFirstMove() {
        if (boardView != null && boardView.getCoachTools() != null &&
                boardView.getCoachTools().isPanelExpanded()) {
            boardView.getCoachTools().togglePanel();
        }

        currentVariation = rootVariation;
        currentNode = rootNode;

        restoreBoardFromRoot();
        updateNotationView();
        updateOpeningDisplay();
        sendCurrentPositionToEngine();

        if (boardView != null) {
            boardView.notifyPositionChanged();
        }
    }

    /**
     * Переход к последнему ходу главной линии
     */
    public void goToLastMove() {
        if (boardView != null && boardView.getCoachTools() != null &&
                boardView.getCoachTools().isPanelExpanded()) {
            boardView.getCoachTools().togglePanel();
        }

        if (mainLine == null || mainLine.getMoveCount() == 0) {
            goToFirstMove();
            return;
        }

        currentVariation = mainLine;
        currentNode = mainLine.getLastNode();

        // Если последний узел - корень, берем первый ход
        if (currentNode == null || currentNode.isRoot()) {
            List<ParentNode> moves = mainLine.getMoves();
            if (!moves.isEmpty()) {
                currentNode = moves.get(moves.size() - 1);
            } else {
                goToFirstMove();
                return;
            }
        }

        restoreBoardFromCurrentNode();
        updateNotationView();
        updateOpeningDisplay();
        sendCurrentPositionToEngine();

        if (boardView != null) {
            boardView.notifyPositionChanged();
        }
    }

    /**
     * Переход к предыдущему ходу
     */
    public void goToPreviousMove() {
        log.trace("goToPreviousMove - currentVariation: {}, currentNode: {}",
                currentVariation != null ? currentVariation.getName() + " (id=" + currentVariation.getId() + ")" : "null",
                currentNode != null ? (currentNode.isRoot() ? "ROOT" : currentNode.getSan()) : "null");

        if (isAtRoot()) {
            log.trace("At root - returning");
            return;
        }

        if (currentNode == null) {
            log.trace("currentNode is null, going to root");
            goToFirstMove();
            return;
        }

        ParentNode parent = currentNode.getParent();
        if (parent != null) {
            log.trace("parent: {}", parent.isRoot() ? "ROOT" : parent.getSan());

            if (parent.isRoot()) {
                log.trace("Parent is root, switching to rootVariation");
                currentVariation = rootVariation;
            } else {
                // ========== КОРРЕКТНО ОПРЕДЕЛЯЕМ ВАРИАНТ РОДИТЕЛЯ ==========
                Variation parentVariation = findVariationForNode(parent);
                if (parentVariation != null) {
                    log.trace("Setting currentVariation to parent's variation: {}", parentVariation.getName());
                    currentVariation = parentVariation;
                } else {
                    // Fallback — оставляем как есть
                    log.trace("Could not find variation for parent, keeping currentVariation: {}",
                            currentVariation != null ? currentVariation.getName() : "null");
                }
            }

            currentNode = parent;

            log.trace("After transition - currentNode: {}, currentVariation: {}",
                    currentNode.isRoot() ? "ROOT" : currentNode.getSan(),
                    currentVariation != null ? currentVariation.getName() : "null");

            restoreBoardFromCurrentNode();
            updateNotationView();
            updateOpeningDisplay();
            sendCurrentPositionToEngine();
            return;
        }

        log.trace("No parent, going to root");
        goToFirstMove();
    }

    /**
     * Переход к следующему ходу
     */
    public void goToNextMove() {
        log.trace("goToNextMove - currentVariation: {}, currentNode: {}",
                currentVariation != null ? currentVariation.getName() + " (id=" + currentVariation.getId() + ")" : "null",
                currentNode != null ? (currentNode.isRoot() ? "ROOT" : currentNode.getSan()) : "null");

        if (isAtRoot()) {
            log.trace("At root!");
            showAvailableFirstMoves();
            return;
        }

        if (currentNode == null) {
            log.trace("currentNode is null, going to first move");
            goToFirstMove();
            return;
        }

        // Если у узла есть развилка (под-варианты) - ВСЕГДА показываем диалог
        if (hasForkAtNode(currentNode)) {
            log.trace("Fork detected at node: {}, showing choice dialog", currentNode.getSan());
            boolean isWhiteTurn = (currentNode.getAbsolutePly() % 2 == 0);
            showBranchChoiceDialog(currentNode, isWhiteTurn);
            return;
        }

        // Если есть следующий ход - переходим к нему
        if (currentNode.getNext() != null) {
            ParentNode nextNode = currentNode.getNext();
            log.trace("Has next move: {}", nextNode.getSan());

            currentNode = nextNode;

            if (currentNode.getOwningVariation() == null) {
                currentNode.setOwningVariation(currentVariation);
            }

            restoreBoardFromCurrentNode();
            updateNotationView();
            updateOpeningDisplay();
            sendCurrentPositionToEngine();

            if (boardView != null) {
                boardView.notifyPositionChanged();
            }
            return;
        }

        log.trace("No next moves (end of line)");
    }

    /**
     * Показывает доступные первые ходы из корневой позиции
     */
    private void showAvailableFirstMoves() {
        List<Variation> firstMoves = new ArrayList<>();

        log.trace("showAvailableFirstMoves() - rootNode.getSubVariations() size: {}",
                rootNode.getSubVariations() != null ? rootNode.getSubVariations().size() : 0);

        if (rootNode.getSubVariations() != null) {
            for (int i = 0; i < rootNode.getSubVariations().size(); i++) {
                Variation var = rootNode.getSubVariations().get(i);
                if (var == null) {
                    log.trace("  [{}] NULL", i);
                    continue;
                }
                String firstMove = "EMPTY";
                if (!var.isEmpty() && var.getFirstNode() != null && !var.getFirstNode().isRoot()) {
                    firstMove = var.getFirstNode().getSan() + " (uci=" + var.getFirstNode().getUciMove() + ")";
                }
                log.trace("  [{}] name='{}', id={}, firstMove={}, isMainLine={}, isEmpty={}",
                        i, var.getName(), var.getId(), firstMove, var.isMainLine(), var.isEmpty());
            }
        }

        Variation mainLineVar = null;
        assert rootNode.getSubVariations() != null;
        for (Variation var : rootNode.getSubVariations()) {
            if (var.isMainLine()) {
                mainLineVar = var;
                break;
            }
        }

        log.trace("mainLineVar found: {}", mainLineVar != null ? mainLineVar.getName() + " (id=" + mainLineVar.getId() + ")" : "null");

        if (mainLineVar != null) {
            firstMoves.add(mainLineVar);
            log.trace("Added mainLineVar to firstMoves: {}", mainLineVar.getName());
        }

        for (Variation var : rootNode.getSubVariations()) {
            if (!var.isMainLine()) {
                firstMoves.add(var);
                String firstMove = "EMPTY";
                if (!var.isEmpty() && var.getFirstNode() != null && !var.getFirstNode().isRoot()) {
                    firstMove = var.getFirstNode().getSan();
                }
                log.trace("Added non-main variation to firstMoves: {}, firstMove={}", var.getName(), firstMove);
            }
        }

        log.trace("firstMoves final size: {}", firstMoves.size());
        for (int i = 0; i < firstMoves.size(); i++) {
            Variation var = firstMoves.get(i);
            if (var == null) continue;
            String firstMove = "EMPTY";
            if (!var.isEmpty() && var.getFirstNode() != null && !var.getFirstNode().isRoot()) {
                firstMove = var.getFirstNode().getSan();
            }
            log.trace("  firstMoves[{}] = {}, firstMove={}, id={}, isMainLine={}",
                    i, var.getName(), firstMove, var.getId(), var.isMainLine());
        }

        if (firstMoves.isEmpty()) {
            log.trace("No available first moves");
            return;
        }

        Variation targetVar;
        if (firstMoves.size() == 1) {
            targetVar = firstMoves.get(0);
            log.trace("Only one variation: {}", targetVar.getName());
        } else {
            log.trace("Multiple variations ({}), showing dialog", firstMoves.size());
            boolean nextIsWhite = true;
            showBranchChoiceDialog(rootNode, firstMoves, nextIsWhite);
            return;
        }

        enterVariation(targetVar);

        if (hasForkAtNode(currentNode)) {
            boolean isWhiteTurn = (currentNode.getAbsolutePly() % 2 == 0);
            showBranchChoiceDialog(currentNode, isWhiteTurn);
        }
    }

    /**
     * Вход в вариант с сохранением текущей позиции в стек
     */
    private void enterVariation(Variation targetVariation) {
        if (targetVariation == null || targetVariation.isEmpty()) return;

        if (!isAtRoot()) {
            log.trace("Saved to stack: var={}, node={}",
                    currentVariation.getName(),
                    currentNode != null ? currentNode.getSan() : "null");
        }

        currentVariation = targetVariation;
        currentNode = targetVariation.getFirstNode();

        if (currentNode == null || currentNode.isRoot()) {
            List<ParentNode> moves = targetVariation.getMoves();
            if (!moves.isEmpty()) {
                currentNode = moves.get(0);
            } else {
                currentVariation = rootVariation;
                currentNode = rootNode;
                return;
            }
        }

        if (currentNode.getOwningVariation() == null) {
            currentNode.setOwningVariation(targetVariation);
        }

        log.trace("Entered variation: {}, first node: {}", targetVariation.getName(), currentNode.getSan());

        restoreBoardFromCurrentNode();
        updateNotationView();
        sendCurrentPositionToEngine();
        if (boardView != null) {
            boardView.notifyPositionChanged();
        }

        if (navigationMode == NavigationMode.BOOK) {
            updateOpeningForCurrentPosition();
        }
    }

    /**
     * Показывает диалог выбора варианта на развилке
     */
    private void showBranchChoiceDialog(ParentNode node, boolean nextIsWhite) {
        if (node == null || node.getSubVariations() == null || node.getSubVariations().isEmpty()) {
            return;
        }

        List<Variation> allVariations = new ArrayList<>();
        for (Variation var : node.getSubVariations()) {
            if (var != null && !var.isEmpty()) {
                allVariations.add(var);
            }
        }

        if (allVariations.isEmpty()) {
            return;
        }

        showBranchChoiceDialog(node, allVariations, nextIsWhite);
    }

    /** Клик по «(+N)» в окне нотации: показать выбор вариантов развилки. */
    public void showAlternativesFor(ParentNode node) {
        if (node == null) return;
        boolean nextIsWhite = node.isRoot() || (node.getAbsolutePly() % 2 == 0);
        showBranchChoiceDialog(node, nextIsWhite);
    }

    /**
     * Показывает диалог выбора варианта на развилке с заданным списком вариантов
     */
    private void showBranchChoiceDialog(ParentNode node, List<Variation> variations, boolean nextIsWhite) {
        log.trace("showBranchChoiceDialog - node: {}, variations.size(): {}, nextIsWhite: {}",
                node != null ? (node.isRoot() ? "ROOT" : node.getSan()) : "null",
                variations != null ? variations.size() : 0,
                nextIsWhite);

        if (node != null) {
            if (node.getSubVariations() != null) {
                for (int i = 0; i < node.getSubVariations().size(); i++) {
                    Variation var = node.getSubVariations().get(i);
                    if (var == null) {
                        continue;
                    }
                    String firstMove = "EMPTY";
                    if (!var.isEmpty() && var.getFirstNode() != null && !var.getFirstNode().isRoot()) {
                        firstMove = var.getFirstNode().getSan() + " (uci=" + var.getFirstNode().getUciMove() + ")";
                    }
                    log.trace("  subVar[{}] name='{}', id={}, firstMove={}, isMainLine={}",
                            i, var.getName(), var.getId(), firstMove, var.isMainLine());
                }
            }
        }

        if (variations == null || variations.isEmpty()) {
            assert node != null;
            if (node.getNext() != null && !node.getNext().isRoot()) {
                currentNode = node.getNext();
                restoreBoardFromCurrentNode();
                updateNotationView();
                sendCurrentPositionToEngine();
                if (boardView != null) {
                    boardView.notifyPositionChanged();
                }
            }
            return;
        }

        log.trace("showBranchChoiceDialog variations: {}",
                variations.stream().map(v -> v.getFirstNode().getSan()).collect(Collectors.toList()));

        String sideStr = nextIsWhite ? languageManager.get(GAME_WHITE) : languageManager.get(GAME_BLACK);

        variations.sort((v1, v2) -> {
            if (v1.isMainLine() && !v2.isMainLine()) return -1;
            if (!v1.isMainLine() && v2.isMainLine()) return 1;
            return v1.getName().compareTo(v2.getName());
        });

        if (variations.size() == 1) {
            Variation target = variations.get(0);
            if (target != currentVariation) {
                switchToVariation(target);
            } else {
                assert node != null;
                if (node.getNext() != null && !node.getNext().isRoot()) {
                    currentNode = node.getNext();
                    restoreBoardFromCurrentNode();
                    updateNotationView();
                    sendCurrentPositionToEngine();
                    if (boardView != null) {
                        boardView.notifyPositionChanged();
                    }
                }
            }
            return;
        }

        List<VariationChoiceDialog.Choice> choices = new ArrayList<>();
        for (Variation var : variations) {
            log.trace("  showBranchChoiceDialog, variation name={}, first move={}",
                    var.getName(), var.getFirstNode().getSan());
            String moveDesc = getVariationFirstMoveDesc(var);

            String displayName = var.isMainLine() ?
                    languageManager.get(MAIN_LINE) : var.getName();

            if (displayName == null || displayName.isEmpty()) {
                displayName = languageManager.get(VARIATION_DEFAULT_NAME);
            }

            choices.add(new VariationChoiceDialog.Choice(
                    var,
                    String.format("%s (%s): %s", displayName, sideStr, ChessSymbols.convertToChessSymbols(moveDesc)),
                    false
            ));
        }

        // ========== ЕСЛИ ДИАЛОГ УЖЕ ОТКРЫТ — ОТКЛАДЫВАЕМ ==========
        if (VariationChoiceDialog.isAnyDialogOpen()) {
            Platform.runLater(() -> {
                Platform.runLater(() -> {
                    showBranchChoiceDialog(node, variations, nextIsWhite);
                });
            });
            return;
        }

        VariationChoiceDialog dialog = new VariationChoiceDialog(choices, boardView.getPrimaryStage());

        VariationChoiceDialog.Choice selected = dialog.showAndWait();

        if (selected != null && selected.variation() != null) {
            log.trace("  → Calling switchToVariation('{}')", selected.variation().getName());
            switchToVariation(selected.variation());
        }
    }

    /**
     * Вспомогательный метод для получения первого хода варианта
     */
    private String getVariationFirstMoveDesc(Variation var) {
        if (var == null) return "?";

        ParentNode firstMove = var.getFirstNode();
        if (firstMove != null && !firstMove.isRoot()) {
            return firstMove.getSan();
        }

        List<ParentNode> moves = var.getMoves();
        if (!moves.isEmpty()) {
            return moves.get(0).getSan();
        }

        return "?";
    }

    /**
     * Переключается на указанный вариант
     */
    private void switchToVariation(Variation variation) {
        if (variation == null) {
            log.warn("switchToVariation: variation is null");
            return;
        }

        currentVariation = variation;
        currentNode = variation.getFirstNode();

        if (currentNode == null || currentNode.isRoot()) {
            List<ParentNode> moves = variation.getMoves();
            if (!moves.isEmpty()) {
                currentNode = moves.get(0);
            }
        }

        if (currentNode != null && currentNode.getOwningVariation() == null) {
            currentNode.setOwningVariation(variation);
        }

        // ========== ВОССТАНОВЛЕНИЕ ДОСКИ ==========
        Board restoredBoard = boardReconstructor.reconstruct(currentVariation, currentNode);

        boardView.setBoard(restoredBoard);
        boardView.refreshBoard();

        updateNotationView();
        sendCurrentPositionToEngine();
        boardView.notifyPositionChanged();

        // ========== ОБНОВЛЯЕМ ДЕБЮТ ТОЛЬКО В BOOK-РЕЖИМЕ ==========
        if (navigationMode == NavigationMode.BOOK) {
            updateOpeningForCurrentPosition();
        }

        loadVariationsForNode(currentNode);
        updateCurrentVariations();
        selectedVariationIndex = 0;
        updateNotationView();

        log.debug("=== switchToVariation END ===");
    }

    /**
     * Навигация к конкретному ходу в варианте
     * (исправлено: добавляет обновление списка вариантов после переключения)
     */
    public void navigateToMoveInVariation(Variation targetVariation, int moveIndex) {
        if (targetVariation == null) return;

        List<ParentNode> moves = targetVariation.getMoves();
        if (moveIndex < 0 || moveIndex >= moves.size()) return;

        ParentNode targetNode = moves.get(moveIndex);

        log.trace("Navigating to: {} in variation: {}", targetNode.getSan(), targetVariation.getName());

        // ========== ПРОВЕРКА 3-КРАТНОГО ПОВТОРЕНИЯ ==========
        if (isThreefoldRepetition(targetNode)) {
            Platform.runLater(this::showDrawByRepetitionAlert);
            return;
        }

        // Находим путь через родителей
        List<ParentNode> path = pathBuilder.buildPathFromParents(targetNode);

        if (path != null && !path.isEmpty()) {
            log.trace("Path via parents found, size: {}", path.size());

            currentVariation = targetVariation;
            currentNode = targetNode;

            if (currentNode.getOwningVariation() == null && targetVariation != mainLine) {
                currentNode.setOwningVariation(targetVariation);
            }

            // ========== ВОССТАНАВЛИВАЕМ ДОСКУ ==========
            restoreBoardFromCurrentNode();
            updateNotationView();

            // ========== ЗАГРУЖАЕМ ПОДВАРИАНТЫ ДЛЯ НОВОГО УЗЛА ==========
            loadVariationsForNode(currentNode);
            updateCurrentVariations();
            selectedVariationIndex = 0;

            sendCurrentPositionToEngine();

            if (boardView != null) {
                boardView.notifyPositionChanged();
            }

            // ========== ПРИНУДИТЕЛЬНОЕ ОБНОВЛЕНИЕ ОТОБРАЖЕНИЯ ==========
            if (notationView != null) {
                Platform.runLater(() -> {
                    notationView.refreshFromMainLine();
                    notationView.updateNotationDisplayWithVisitor();
                    log.trace("Notation updated after navigation to: {}", targetNode.getSan());
                });
            }
            return;
        }

        // ========== FALLBACK: ЕСЛИ ПУТЬ НЕ НАЙДЕН ==========
        currentVariation = targetVariation;
        currentNode = targetNode;

        if (currentNode.getOwningVariation() == null && targetVariation != mainLine) {
            currentNode.setOwningVariation(targetVariation);
        }

        restoreBoardFromCurrentNode();
        updateNotationView();

        // ========== ОБНОВЛЯЕМ ДЕБЮТ ТОЛЬКО В BOOK-РЕЖИМЕ ==========
        if (navigationMode == NavigationMode.BOOK) {
            updateOpeningForCurrentPosition();
        }

        // ========== ЗАГРУЖАЕМ ПОДВАРИАНТЫ ==========
        loadVariationsForNode(currentNode);
        updateCurrentVariations();
        selectedVariationIndex = 0;

        sendCurrentPositionToEngine();

        if (boardView != null) {
            boardView.notifyPositionChanged();
        }

        // ========== ПРИНУДИТЕЛЬНОЕ ОБНОВЛЕНИЕ ОТОБРАЖЕНИЯ ==========
        if (notationView != null) {
            Platform.runLater(() -> {
                notationView.refreshFromMainLine();
                notationView.updateNotationDisplayWithVisitor();
                log.trace("Notation updated after navigation (fallback) to: {}", targetNode.getSan());
            });
        }
    }

    /**
     * Добавляет новый ход (основной метод)
     * Возвращает:
     * - true если был создан новый вариант
     * - false если ход добавлен в текущую линию или выполнен переход на существующий
     * - null если требуется диалог (ход не выполнен)
     */
    public Boolean addMove(Move move, Piece piece, boolean isCapture, Piece promotionPiece) {
        if (move == null) {
            log.error("addMove called with null move");
            return false;
        }

        String currentUci = move.getFrom().toString().toLowerCase() +
                move.getTo().toString().toLowerCase();
        if (promotionPiece != null) currentUci += getPromotionChar(promotionPiece);

        log.trace("addMove - currentUci: {}, currentVariation: {}, currentNode: {}",
                currentUci,
                currentVariation != null ? currentVariation.getName() : "null",
                currentNode != null ? (currentNode.isRoot() ? "ROOT" : currentNode.getSan()) : "null");

        VariationStateSnapshot snapshot = variationManager.addMove(move, piece, isCapture, promotionPiece,
                currentVariation, currentNode);

        if (snapshot.operationResult() == null) {
            return null;
        }

        applySnapshot(snapshot);

        restoreBoardFromCurrentNode();
        refreshDisplay();
        notifyPositionChanged();
        sendCurrentPositionToEngine();
        updateOpeningAfterNewMove();
        notifyTreeChanged();

        return snapshot.operationResult();
    }

    /**
     * Применяет снимок состояния к контроллеру
     */
    void applySnapshot(VariationStateSnapshot snapshot) {
        log.trace("applySnapshot - BEFORE currentNode: {}, snapshot.currentNode: {}",
                currentNode != null ? currentNode.getSan() : "null",
                snapshot.currentNode() != null ? snapshot.currentNode().getSan() : "null");

        this.rootNode = snapshot.rootNode();
        this.rootVariation = snapshot.rootVariation();
        this.mainLine = snapshot.mainLine();
        this.currentVariation = snapshot.currentVariation();
        this.currentNode = snapshot.currentNode();

        log.trace("applySnapshot - AFTER currentNode: {}",
                currentNode != null ? currentNode.getSan() : "null");

        updatePathBuilder();

        // ========== ЗАГРУЖАЕМ ПОДВАРИАНТЫ ДЛЯ BOOK РЕЖИМА ==========
        if (navigationMode == NavigationMode.BOOK &&
                currentNode != null &&
                bookParser != null) {
            loadVariationsForNode(currentNode);
            updateCurrentVariations();
            selectedVariationIndex = 0;
        }

        if (notationView != null) {
            log.trace("Updating notation...");
            Platform.runLater(() -> {
                notationView.refreshFromMainLine();
                notationView.updateNotationDisplayWithVisitor();
                log.trace("Notation updated");
            });
        } else {
            log.error("notationView is NULL in applySnapshot!");
        }
    }

    /**
     * Просто обновляет отображение нотации (без пересчета имен вариантов)
     * Используется для простых ходов, когда структура вариантов не меняется
     */
    private void refreshDisplay() {
        if (notationView != null) {
            log.trace("refreshDisplay called");
            Platform.runLater(() -> {
                notationView.refreshFromMainLine();
                notationView.updateNotationDisplayWithVisitor();
                log.trace("refreshDisplay completed");
            });
        } else {
            log.error("notationView is NULL in refreshDisplay");
        }
    }

    /**
     * Делает текущий вариант главной линией
     */
    public void makeCurrentVariationMainLine() {
        if (currentVariation == null || currentVariation == mainLine) return;
        if (currentVariation == rootVariation) return;

        VariationStateSnapshot snapshot = variationManager.makeCurrentVariationMainLine(currentVariation);
        applySnapshot(snapshot);

        restoreBoardFromCurrentNode();
        updateNotationView();
        sendCurrentPositionToEngine();

        resetOpening();
        updateOpeningAfterNewMove();
        notifyTreeChanged();

        if (notationView != null) {
            Platform.runLater(() -> {
                notationView.refreshFromMainLine();
                notationView.updateNotationDisplayWithVisitor();
            });
        }
    }

    /**
     * Показывает диалог выбора варианта и возвращает выбор пользователя
     * Возвращает null если пользователь отменил
     */
    public VariationChoiceDialog.Choice showVariationDialog(Move move, Piece piece,
                                                            boolean isCapture, Piece promotionPiece) {
        if (dialogCoordinator != null) {

            dialogCoordinator.updateState(currentVariation, currentNode);

            return dialogCoordinator.showVariationDialog(
                    move, piece, isCapture, promotionPiece);
        }
        return null;
    }

    /**
     * Применяет выбор пользователя к дереву
     */
    public void applyVariationChoice(VariationChoiceDialog.Choice choice, Move move,
                                     Piece piece, boolean isCapture, Piece promotionPiece) {
        if (choice == null || move == null) {
            log.warn("applyVariationChoice: choice or move is null");
            return;
        }

        log.trace("=== applyVariationChoice ===");
        log.trace("  choice.isNewVariation(): {}", choice.isNewVariation());
        log.trace("  choice.variation(): {}",
                choice.variation() != null ? choice.variation().getName() : "null");
        log.trace("  currentVariation BEFORE: {} (id={}, isMainLine={})",
                currentVariation != null ? currentVariation.getName() : "null",
                currentVariation != null ? currentVariation.getId() : -1,
                currentVariation != null && currentVariation.isMainLine());
        log.trace("  currentNode BEFORE: {}",
                currentNode != null ? currentNode.getSan() : "null");

        ParentNode newCurrentNode;

        if (choice.isNewVariation()) {
            log.trace("  → BRANCH: createNewVariation");
            Variation newVar = variationManager.createNewVariation(move, piece, isCapture, promotionPiece,
                    currentVariation, currentNode);

            if (newVar != null) {
                log.trace("  createNewVariation returned: {} (id={})",
                        newVar.getName(), newVar.getId());
                currentVariation = newVar;
                currentNode = newVar.getFirstNode();

                // ========== ЗАГРУЖАЕМ ПОДВАРИАНТЫ ДЛЯ НОВОГО УЗЛА ==========
                if (navigationMode == NavigationMode.BOOK && bookParser != null) {
                    loadVariationsForNode(currentNode);
                    updateCurrentVariations();
                    selectedVariationIndex = 0;

                    // ========== ПРИНУДИТЕЛЬНОЕ ОБНОВЛЕНИЕ ВИЗИТЕРА ==========
                    if (notationView != null) {
                        Platform.runLater(() -> {
                            notationView.refreshFromMainLine();
                            notationView.updateNotationDisplayWithVisitor();
                        });
                    }
                }
            }
        } else if (choice.variation() != null) {
            log.trace("  → BRANCH: overwriteInSpecificVariation with var='{}'",
                    choice.variation().getName());
            newCurrentNode = variationManager.overwriteInSpecificVariation(
                    choice.variation(), move, piece, isCapture, promotionPiece,
                    currentVariation, currentNode);

            if (newCurrentNode != null) {
                if (choice.variation() != currentVariation) {
                    currentVariation = choice.variation();
                }
                currentNode = newCurrentNode;
            }
        }

        log.trace("  currentVariation AFTER: {} (id={}, isMainLine={})",
                currentVariation != null ? currentVariation.getName() : "null",
                currentVariation != null ? currentVariation.getId() : -1,
                currentVariation != null && currentVariation.isMainLine());
        log.trace("  currentNode AFTER: {}",
                currentNode != null ? currentNode.getSan() : "null");

        rootVariation = variationManager.getRootVariation();
        rootNode = variationManager.getRootNode();
        mainLine = variationManager.getMainLine();

        restoreBoardFromCurrentNode();
        updateNotationView();
        updatePathBuilder();
        resetOpening();
        updateOpeningAfterNewMove();
        notifyTreeChanged();

        if (notationView != null) {
            notationView.refreshFromMainLine();
            notationView.updateNotationDisplayWithVisitor();
            notationView.requestLayout();
        }
    }

    /**
     * Публичный метод для удаления варианта
     * Удаляет текущий вариант целиком (если он не главная линия)
     */
    public void deleteCurrentVariation() {
        log.trace("deleteCurrentVariation START");

        if (currentVariation == mainLine || currentVariation == rootVariation) {
            log.warn("Cannot delete main line or root variation");
            return;
        }

        Variation variationToDelete = currentNode.getOwningVariation();

        if (variationToDelete == null) {
            ParentNode temp = currentNode;
            while (temp != null && !temp.isRoot()) {
                if (temp.getOwningVariation() != null) {
                    variationToDelete = temp.getOwningVariation();
                    break;
                }
                temp = temp.getParent();
            }
        }

        if (variationToDelete == null) {
            log.warn("No variation found to delete");
            return;
        }

        ParentNode parentNode = variationToDelete.getParentNodeRef();
        Variation parentVariation = variationToDelete.getParentVariation();

        if (parentNode == null || parentVariation == null) {
            log.error("Cannot delete - parentNodeRef or parentVariation is null");
            return;
        }

        log.trace("Deleting variation: {}", variationToDelete.getName());

        variationManager.deleteCurrentVariation(variationToDelete);

        rootVariation = variationManager.getRootVariation();
        rootNode = variationManager.getRootNode();
        mainLine = variationManager.getMainLine();

        if (parentVariation == rootVariation) {
            currentVariation = mainLine;
        } else {
            currentVariation = parentVariation;
        }
        currentNode = parentNode;

        restoreBoardFromCurrentNode();
        updateNotationView();
        sendCurrentPositionToEngine();
        notifyTreeChanged();

        if (boardView != null) {
            boardView.notifyPositionChanged();
        }

        log.trace("deleteCurrentVariation COMPLETED");
    }

    /**
     * Восстанавливает доску из корня
     */
    private void restoreBoardFromRoot() {
        Board board = getStartBoard();
        boardView.setBoard(board);
        boardView.refreshBoard();
    }

    /**
     * Восстанавливает доску из текущего узла
     */
    public void restoreBoardFromCurrentNode() {
        Board board = boardReconstructor.reconstruct(currentVariation, currentNode);
        boardView.setBoard(board);
        boardView.refreshBoard();
    }

    /**
     * Воссоздает доску в позиции указанного узла (публичный метод для NotationView)
     */
    public Board recreateBoardAtNode(Variation variation, ParentNode targetNode) {
        return boardReconstructor.reconstruct(variation, targetNode);
    }

    /**
     * Получает начальную доску
     */
    private Board getStartBoard() {
        if (initialPosition != null) {
            return initialPosition.clone();
        }
        Board board = new Board();
        if (startWithBlack) {
            board.setSideToMove(Side.BLACK);
        }
        return board;
    }

    /**
     * Проверяет, является ли стартовая позиция текущей партии/дерева
     * стандартной начальной расстановкой шахмат.
     * <p>
     * Дебют определяется ТОЛЬКО для стандартной начальной позиции.
     * Для расставленных позиций, FEN-позиций и PGN с [SetUp "1"]+[FEN]
     * определение дебюта не имеет смысла.
     * <p>
     * Сравниваем позиционную часть FEN (первые 4 поля: позиция, сторона хода,
     * рокировки, en passant). Счётчики halfmove/fullmove игнорируем — они
     * не влияют на «стартовость» позиции.
     */
    public boolean isStandardStartingPosition() {
        // Партия с хода чёрных — не стандартный старт
        if (startWithBlack) {
            return false;
        }

        Board start = getStartBoard();
        if (start == null) {
            return false;
        }

        return extractPositionPart(start.getFen())
                .equals(extractPositionPart(new Board().getFen()));
    }

    /**
     * Извлекает позиционную часть FEN (первые 4 поля).
     */
    private String extractPositionPart(String fen) {
        if (fen == null || fen.isEmpty()) {
            return "";
        }
        String[] parts = fen.trim().split("\\s+");
        if (parts.length < 4) {
            return fen;
        }
        return parts[0] + " " + parts[1] + " " + parts[2] + " " + parts[3];
    }

    /**
     * Очищает информацию о дебюте (для нестандартных позиций).
     * В отличие от resetOpening(), явно вызывается в PGN-режиме,
     * чтобы гарантировать, что дебют не будет показан.
     */
    private void clearOpeningInfo() {
        currentEco = "";
        currentOpeningName = "";
        openingFound = false;
        if (notationView != null) {
            notationView.updateOpeningDisplay("", "");
        }
    }

    private String getPromotionChar(Piece piece) {
        return switch (piece) {
            case WHITE_QUEEN, BLACK_QUEEN -> "q";
            case WHITE_ROOK, BLACK_ROOK -> "r";
            case WHITE_BISHOP, BLACK_BISHOP -> "b";
            case WHITE_KNIGHT, BLACK_KNIGHT -> "n";
            default -> "";
        };
    }

    /**
     * Обновляет отображение нотации
     */
    private void updateNotationView() {
        if (notationView != null) {
            log.trace("updateNotationView called");
            Platform.runLater(() -> {
                notationView.refreshFromMainLine();
                notationView.updateNotationDisplayWithVisitor();
                log.trace("updateNotationView completed");
            });
        } else {
            log.error("notationView is NULL in updateNotationView");
        }
    }

    private void notifyPositionChanged() {
        if (onPositionChanged != null) onPositionChanged.run();
    }

    /**
     * Отправляет текущую позицию в движок
     */
    void sendCurrentPositionToEngine() {
        if (boardView.getAnalysisPanel() != null &&
                boardView.getAnalysisPanel().isAnalyzingActive() &&
                engineManager != null && engineManager.isEngineRunning()) {

            long now = System.currentTimeMillis();

            long lastEngineUpdateTime = 0;
            if (now - lastEngineUpdateTime < ENGINE_UPDATE_DELAY_MS) {
                if (!engineUpdateScheduled) {
                    engineUpdateScheduled = true;
                    Platform.runLater(() -> {
                        try {
                            Thread.sleep(ENGINE_UPDATE_DELAY_MS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        engineUpdateScheduled = false;
                        sendCurrentPositionToEngineImmediate();
                    });
                }
                return;
            }

            sendCurrentPositionToEngineImmediate();
        }
    }

    private void sendCurrentPositionToEngineImmediate() {
        if (engineManager == null || !engineManager.isEngineRunning()) {
            log.debug("Engine not running, skipping position update");
            return;
        }

        Board currentBoard = boardView.getCurrentBoard();

        engineManager.stopAnalysis();
        engineManager.clearAnalysisInfo();

        int searchMultiPv = Math.max(2,
                boardView.getAnalysisPanel() != null
                        ? boardView.getAnalysisPanel().getCurrentMultiPvForSearch()
                        : 2);
        engineManager.setMultiPV(searchMultiPv);

        engineManager.sendPosition(currentBoard);
        engineManager.startAnalysisWithTime(5000);
    }

    /**
     * Проверяет, находится ли навигация в корневой позиции
     */
    private boolean isAtRoot() {
        if (currentNode == null || currentNode.isRoot()) {
            return true;
        }
        return currentVariation == rootVariation && currentNode != null && currentNode.isRoot();
    }

    /**
     * Проверяет, есть ли развилка на узле
     */
    private boolean hasForkAtNode(ParentNode node) {
        if (node == null) return false;
        if (node.getSubVariations() == null || node.getSubVariations().isEmpty()) {
            return false;
        }
        for (Variation var : node.getSubVariations()) {
            if (var != null && !var.isEmpty()) {
                return true;
            }
        }
        return false;
    }


    /**
     * Создает панель навигации (кнопки)
     */
    public HBox createNavigationPanel() {
        HBox navButtons = new HBox(10);
        navButtons.setAlignment(Pos.CENTER);
        navButtons.setPadding(new Insets(5, 0, 10, 0));
        navButtons.setStyle("-fx-background-color: transparent;");

        ImageView whiteKingIcon = boardView.getWhiteKingIcon();
        ImageView blackKingIcon = boardView.getBlackKingIcon();

        updateTurnIndicators(whiteKingIcon, blackKingIcon);

        Region leftSpacer = new Region();
        HBox.setHgrow(leftSpacer, Priority.ALWAYS);

        Region rightSpacer = new Region();
        HBox.setHgrow(rightSpacer, Priority.ALWAYS);

        HBox navCenterBox = new HBox(10);
        navCenterBox.setAlignment(Pos.CENTER);

        Button firstBtn = createNavButton("⏮", languageManager.get(NAV_TOOLTIP_FIRST));
        Button prevBtn = createNavButton("◀", languageManager.get(NAV_TOOLTIP_PREV));
        Button nextBtn = createNavButton("▶", languageManager.get(NAV_TOOLTIP_NEXT));
        Button lastBtn = createNavButton("⏭", languageManager.get(NAV_TOOLTIP_LAST));

        double buttonWidth = 60;
        firstBtn.setPrefWidth(buttonWidth);
        prevBtn.setPrefWidth(buttonWidth);
        nextBtn.setPrefWidth(buttonWidth);
        lastBtn.setPrefWidth(buttonWidth);

        // ========== ПРОВЕРКА РЕЖИМА ПРИ НАЖАТИИ ==========
        firstBtn.setOnAction(e -> Platform.runLater(() -> {
            if (!canNavigate()) return;
            if (navigationMode == NavigationMode.BOOK) {
                moveSelectionUp();
            } else {
                goToFirstMove();
            }
        }));

        prevBtn.setOnAction(e -> Platform.runLater(() -> {
            if (!canNavigate()) return;
            if (navigationMode == NavigationMode.BOOK) {
                goToParentLevel();
            } else {
                goToPreviousMove();
            }
        }));

        nextBtn.setOnAction(e -> Platform.runLater(() -> {
            if (!canNavigate()) return;
            if (navigationMode == NavigationMode.BOOK) {
                selectCurrentVariation();
            } else {
                goToNextMove();
            }
        }));

        lastBtn.setOnAction(e -> Platform.runLater(() -> {
            if (!canNavigate()) return;
            if (navigationMode == NavigationMode.BOOK) {
                moveSelectionDown();
            } else {
                goToLastMove();
            }
        }));

        navCenterBox.getChildren().addAll(firstBtn, prevBtn, nextBtn, lastBtn);

        navButtons.getChildren().addAll(whiteKingIcon, leftSpacer, navCenterBox, rightSpacer, blackKingIcon);

        return navButtons;
    }

    /**
     * Обновляет информацию о дебюте для текущей позиции.
     * Вызывается ТОЛЬКО из BOOK-методов навигации, т.к. в BOOK-режиме
     * каждая позиция дерева — это отдельная дебютная линия со своим
     * названием и ECO-кодом.
     * В PGN-режиме дебют привязан к главной линии партии и обновляется
     * отдельно через updateOpeningAfterNewMove().
     */
    public void updateOpeningForCurrentPosition() {
        if (notationView == null) return;

        EcoEntry entry = EcoService.getInstance().findOpeningForNode(rootNode, currentNode);

        if (entry != null) {
            currentEco = entry.eco();
            currentOpeningName = entry.name();
            openingFound = true;
        } else {
            currentEco = "";
            currentOpeningName = "";
            openingFound = false;
        }
        updateOpeningDisplay();
    }

    private Button createNavButton(String symbol, String tooltip) {
        Button btn = new Button(symbol);
        btn.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-min-width: 60px; -fx-min-height: 40px;");
        btn.setTooltip(new Tooltip(tooltip));
        btn.setFocusTraversable(true);
        return btn;
    }

    public void updateTurnIndicators(ImageView whiteIcon, ImageView blackIcon) {
        Side sideToMove = boardView.getCurrentBoard().getSideToMove();
        if (sideToMove == Side.WHITE) {
            whiteIcon.setVisible(true);
            blackIcon.setVisible(false);
        } else {
            whiteIcon.setVisible(false);
            blackIcon.setVisible(true);
        }
    }

    /**
     * Обрабатывает нажатия клавиш для навигации
     * Разделяет логику в зависимости от режима
     */
    public void handleKeyPress(KeyEvent event) {
        log.trace("handleKeyPress: code={}, mode={}", event.getCode(), navigationMode);

        if (navigationMode == NavigationMode.BOOK) {
            handleBookKeyPress(event);
        } else {
            handlePgnKeyPress(event);
        }
    }

    /**
     * Обработка клавиш в режиме PGN
     * Текущее поведение
     */
    private void handlePgnKeyPress(KeyEvent event) {
        switch (event.getCode()) {
            case LEFT -> {
                if (!canNavigate()) return;
                log.trace("LEFT pressed (PGN mode)");
                goToPreviousMove();
            }
            case RIGHT -> {
                if (!canNavigate()) return;
                log.trace("RIGHT pressed (PGN mode)");
                goToNextMove();
            }
            case UP -> {
                if (!canNavigate()) return;
                log.trace("UP pressed (PGN mode)");
                goToFirstMove();
            }
            case DOWN -> {
                if (!canNavigate()) return;
                log.trace("DOWN pressed (PGN mode)");
                goToLastMove();
            }
            case HOME -> {
                if (!canNavigate()) return;
                log.trace("HOME pressed (PGN mode)");
                goToFirstMove();
            }
            case END -> {
                if (!canNavigate()) return;
                log.trace("END pressed (PGN mode)");
                goToLastMove();
            }
            case ENTER -> log.trace("ENTER pressed (PGN mode) - ignored");
            default -> {}
        }
    }

    /**
     * Debounce: не чаще одного раза в NAV_DEBOUNCE_MS.
     * Защита от auto-repeat при зажатой клавише.
     */
    private boolean canNavigate() {
        long now = System.currentTimeMillis();
        if (now - lastNavTime < NAV_DEBOUNCE_MS) {
            log.trace("Navigation debounced ({} ms)", now - lastNavTime);
            return false;
        }
        lastNavTime = now;
        return true;
    }

    /**
     * Обработка клавиш в режиме BOOK
     * Новая логика для навигации по уровням
     */
    private void handleBookKeyPress(KeyEvent event) {
        switch (event.getCode()) {
            case UP -> {
                if (!canNavigate()) return;
                moveSelectionUp();
            }
            case DOWN -> {
                if (!canNavigate()) return;
                moveSelectionDown();
            }
            case LEFT -> {
                if (!canNavigate()) return;
                goToParentLevel();
            }
            case RIGHT, ENTER -> {
                if (!canNavigate()) return;
                selectCurrentVariation();
            }
            case HOME -> {
                if (!canNavigate()) return;
                goToRootLevel();
            }
            default -> {}
        }
    }

    /**
     * BOOK: переход в корневую позицию (Home).
     * Здесь ФАКТИЧЕСКИ меняется позиция — обновляем дебют.
     */
    private void goToRootLevel() {
        log.trace("goToRootLevel");
        currentNode = rootNode;
        currentVariation = rootVariation;

        loadVariationsForNode(currentNode);
        updateCurrentVariations();
        selectedVariationIndex = 0;

        restoreBoardFromRoot();
        updateNotationView();
        updateOpeningForCurrentPosition();   // <-- ОБНОВЛЯЕМ ДЕБЮТ
        sendCurrentPositionToEngine();

        if (boardView != null) {
            boardView.notifyPositionChanged();
        }
    }

    /**
     * BOOK: выбор текущего варианта из списка (→ / Enter).
     * Здесь ФАКТИЧЕСКИ меняется позиция — обновляем дебют.
     */
    public void selectCurrentVariation() {
        if (currentVariations.isEmpty()) return;
        Variation selected = currentVariations.get(selectedVariationIndex);
        if (selected == null || selected.isEmpty()) return;

        ParentNode firstNode = selected.getFirstNode();
        if (firstNode != null && !firstNode.isRoot()) {

            // ========== ПРОВЕРКА 5-КРАТНОГО ПОВТОРЕНИЯ ==========
            if (isThreefoldRepetition(firstNode)) {
                Platform.runLater(this::showDrawByRepetitionAlert);
                return;
            }

            currentNode = firstNode;
            currentVariation = selected;

            loadVariationsForNode(currentNode);
            updateCurrentVariations();
            selectedVariationIndex = 0;

            restoreBoardFromCurrentNode();
            updateNotationView();
            updateOpeningForCurrentPosition();
            sendCurrentPositionToEngine();
        }
    }

    private void showDrawByRepetitionAlert() {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(languageManager.get(LanguageKeys.DRAW_BY_REPETITION_TITLE));
        alert.setHeaderText(null);
        alert.setContentText(languageManager.get(LanguageKeys.DRAW_BY_REPETITION_3FOLD));
        alert.showAndWait();
    }

    /**
     * Поиск варианта для узла
     */
    private Variation findVariationForNode(ParentNode node) {
        if (node == null || node.isRoot()) return null;

        // ========== 1. ПРОСТОЙ ПУТЬ: owningVariation ==========
        Variation owning = node.getOwningVariation();
        if (owning != null) {
            return owning;
        }

        // ========== 2. FALLBACK: идём вверх по parent до первого узла с owningVariation ==========
        ParentNode current = node.getParent();
        while (current != null && !current.isRoot()) {
            if (current.getOwningVariation() != null) {
                return current.getOwningVariation();
            }
            current = current.getParent();
        }

        // ========== 3. FALLBACK: ищем по всем вариантам ==========
        if (currentVariation != null && currentVariation.getMoves().contains(node)) {
            return currentVariation;
        }

        for (Variation var : rootNode.getSubVariations()) {
            if (var.getMoves().contains(node)) {
                return var;
            }
            Variation found = findVariationRecursive(var, node);
            if (found != null) return found;
        }

        return null;
    }

    /**
     * Рекурсивный поиск варианта для узла
     */
    private Variation findVariationRecursive(Variation variation, ParentNode targetNode) {
        if (variation == null) return null;

        for (ParentNode node : variation.getMoves()) {
            if (node == targetNode) {
                return variation;
            }
            for (Variation subVar : node.getSubVariations()) {
                Variation found = findVariationRecursive(subVar, targetNode);
                if (found != null) return found;
            }
        }
        return null;
    }

    /**
     * Возвращает текущий общий полуход (ply) от начала партии
     */
    public int getCurrentTotalPly() {
        if (currentNode == null || currentNode.isRoot()) {
            return 0;
        }
        return currentNode.getAbsolutePly();
    }

    /**
     * Обновляет PathBuilder после изменения mainLine или дерева
     */
    private void updatePathBuilder() {
        if (pathBuilder != null) {
            this.pathBuilder = new PathBuilder(rootVariation, mainLine);
            this.boardReconstructor = new BoardReconstructor(pathBuilder, initialPosition, startWithBlack);
            this.dialogCoordinator = new DialogCoordinator(boardView, rootNode, rootVariation, mainLine);

            variationManager.updateState(rootNode, rootVariation, mainLine);

            log.trace("PathBuilder updated with new mainLine: {}, currentNode: {}",
                    mainLine != null ? mainLine.getName() : "null",
                    currentNode != null ? currentNode.getSan() : "null");
        }
    }

    public void loadGameTree(RootNode newRootNode, Variation newMainLine,
                             Variation newRootVariation, Board initialBoard) {

        this.rootNode = newRootNode;
        this.rootVariation = newRootVariation;
        this.mainLine = newMainLine;
        this.initialPosition = initialBoard != null ? initialBoard.clone() : null;

        this.currentVariation = rootVariation;
        this.currentNode = rootNode;

        this.pathBuilder = new PathBuilder(rootVariation, mainLine);
        this.boardReconstructor = new BoardReconstructor(pathBuilder, initialPosition, startWithBlack);

        this.pathBuilder = new PathBuilder(rootVariation, mainLine);
        this.boardReconstructor = new BoardReconstructor(pathBuilder, initialPosition, startWithBlack);
        this.dialogCoordinator = new DialogCoordinator(boardView, rootNode, rootVariation, mainLine);
        this.variationManager = new VariationManager(rootNode, rootVariation, mainLine,
                boardReconstructor, namingService);
        this.variationManager.setNavigationMode(this.navigationMode);

        restoreBoardFromCurrentNode();
        updateNotationView();
        notifyPositionChanged();
        resetOpening();
        if (navigationMode == NavigationMode.BOOK) {
            updateOpeningForCurrentPosition();
        } else {
            updateOpeningAfterNewMove();
        }
        updateCurrentVariations();
        selectedVariationIndex = 0;

        log.debug("Game tree loaded successfully, main line moves: {}", mainLine.getMoveCount());
    }

    /**
     * Устанавливает режим навигации и обновляет отображение
     */
    public void setNavigationMode(NavigationMode mode) {
        this.navigationMode = mode;
        log.debug("Navigation mode set to: {}", mode);

        // ========== ОБНОВЛЯЕМ РЕЖИМ В VARIATION_MANAGER ==========
        if (variationManager != null) {
            variationManager.setNavigationMode(mode);
        }

        // Обновляем отображение нотации
        if (notationView != null) {
            notationView.refreshFromMainLine();
            notationView.updateNotationDisplayWithVisitor();
        }

        // Обновляем индикатор в UI
        if (boardView != null) {
            boardView.updateNavigationModeIndicator(mode);
        }
    }

    /**
     * Обновляет дебют после добавления нового хода
     * Дебют может ТОЛЬКО уточняться (меняться на более точный)
     */
    private void updateOpeningAfterNewMove() {
        if (notationView == null || mainLine == null || mainLine.isEmpty()) {
            return;
        }

        // ========== НЕ ОПРЕДЕЛЯЕМ ДЕБЮТ ДЛЯ НЕСТАНДАРТНЫХ СТАРТОВЫХ ПОЗИЦИЙ ==========
        // (расстановка, FEN, PGN с [SetUp "1"]+[FEN] и т.п.)
        if (!isStandardStartingPosition()) {
            clearOpeningInfo();
            return;
        }

        try {
            EcoService ecoService = EcoService.getInstance();
            EcoEntry entry = ecoService.findOpeningByPgn(rootNode, mainLine);

            if (entry != null) {
                currentEco = entry.eco();
                currentOpeningName = entry.name();
                openingFound = true;
                notationView.updateOpeningDisplay(currentEco, currentOpeningName);
                log.debug("Opening found: {} - {}", currentEco, currentOpeningName);
            }
        } catch (Exception e) {
            log.error("Error updating opening: {}", e.getMessage(), e);
        }
    }

    /**
     * Обновляет отображение дебюта при навигации
     * (показывает сохраненный дебют, не ищет заново)
     */
    private void updateOpeningDisplay() {
        if (notationView == null) return;

        if (openingFound && !currentEco.isEmpty()) {
            notationView.updateOpeningDisplay(currentEco, currentOpeningName);
        } else {
            notationView.updateOpeningDisplay("", "");
        }
    }

    /**
     * Сбрасывает дебют (при новой партии)
     */
    public void resetOpening() {
        currentEco = "";
        currentOpeningName = "";
        openingFound = false;
        if (notationView != null) {
            notationView.updateOpeningDisplay("", "");
        }
    }

    /**
     * Обновляет список вариантов для текущего уровня
     */
    void updateCurrentVariations() {
        if (currentNode == null) {
            currentVariations = new ArrayList<>();
            return;
        }

        List<Variation> variations = new ArrayList<>();
        for (Variation var : currentNode.getSubVariations()) {
            if (var != null && !var.isEmpty()) {
                variations.add(var);
            }
        }
        currentVariations = variations;
        if (selectedVariationIndex >= currentVariations.size()) {
            selectedVariationIndex = Math.max(0, currentVariations.size() - 1);
        }
    }

    /**
     * Перемещение выделения вверх
     */
    public void moveSelectionUp() {
        if (currentVariations.isEmpty()) return;
        selectedVariationIndex = Math.max(0, selectedVariationIndex - 1);

        showSelectedPosition();
        updateNotationView();
    }

    /**
     * Перемещение выделения вниз
     */
    public void moveSelectionDown() {
        if (currentVariations.isEmpty()) return;
        selectedVariationIndex = Math.min(currentVariations.size() - 1, selectedVariationIndex + 1);

        showSelectedPosition();
        updateNotationView();
    }

    private void showSelectedPosition() {
        if (currentVariations.isEmpty() || selectedVariationIndex >= currentVariations.size()) return;
        Variation selected = currentVariations.get(selectedVariationIndex);
        if (selected == null || selected.isEmpty()) return;

        ParentNode firstNode = selected.getFirstNode();
        if (firstNode != null && !firstNode.isRoot()) {
            Board board = boardReconstructor.reconstruct(currentVariation, firstNode);
            boardView.setBoard(board);
            boardView.refreshBoard();
        }
    }

    /**
     * BOOK: возврат на уровень выше (←).
     * Здесь ФАКТИЧЕСКИ меняется позиция — обновляем дебют.
     */
    private void goToParentLevel() {
        log.trace("goToParentLevel - current node: {}",
                currentNode != null ? currentNode.getSan() : "null");

        if (currentNode == null || currentNode.isRoot()) {
            log.trace("Already at root - cannot go up");
            return;
        }

        ParentNode parent = currentNode.getParent();
        if (parent == null || parent.isRoot()) {
            currentNode = rootNode;
            currentVariation = rootVariation;
        } else {
            currentNode = parent;
            Variation parentVariation = findVariationForNode(parent);
            if (parentVariation != null) {
                currentVariation = parentVariation;
            }
        }

        loadVariationsForNode(currentNode);
        updateCurrentVariations();
        selectedVariationIndex = 0;

        restoreBoardFromCurrentNode();
        updateNotationView();
        updateOpeningForCurrentPosition();
        sendCurrentPositionToEngine();

        if (boardView != null) {
            boardView.notifyPositionChanged();
        }
    }

    /**
     * Ленивая загрузка продолжений из книги для узла.
     * Восстанавливает доску и делегирует в BookManager.
     */
    private void loadVariationsForNode(ParentNode node) {
        if (node == null) return;
        if (bookParser == null) return;

        BookManager bookManager = BookManager.getInstance();
        if (!bookManager.isBookLoaded()) return;

        // Проверяем только по узлу
        if (!node.getSubVariations().isEmpty()) {
            return;
        }

        Board board = boardReconstructor.reconstruct(currentVariation, node);
        bookManager.loadVariationsForNode(node, board);
    }

    /**
     * BOOK: принудительная загрузка корневого уровня при открытии книги.
     * Здесь позиция сбрасывается в корень — обновляем дебют.
     */
    public void loadRootLevel() {
        if (navigationMode != NavigationMode.BOOK) return;
        loadVariationsForNode(rootNode);
        updateCurrentVariations();
        selectedVariationIndex = 0;
        updateOpeningForCurrentPosition();   // <-- ОБНОВЛЯЕМ ДЕБЮТ
    }

    /**
     * Рекурсивно обходит дерево и очищает все аннотации/комментарии.
     * @return количество удалённых элементов
     */
    public int clearAllAnnotationsAndComments() {
        if (rootNode == null) {
            return 0;
        }
        Set<ParentNode> visited = new HashSet<>();
        int removed = clearRecursive(rootNode, visited);

        // Обновляем нотацию
        if (notationView != null) {
            Platform.runLater(() -> {
                notationView.refreshFromMainLine();
                notationView.updateNotationDisplayWithVisitor();
            });
        }

        log.debug("Cleared {} annotations/comments from tree", removed);
        return removed;
    }

    private int clearRecursive(ParentNode node, Set<ParentNode> visited) {
        if (node == null || !visited.add(node)) {
            return 0;
        }
        int removed = node.clearAnnotationsAndComments();

        // next
        removed += clearRecursive(node.getNext(), visited);

        // subVariations
        if (node.getSubVariations() != null) {
            for (Variation var : node.getSubVariations()) {
                if (var == null) continue;
                for (ParentNode moveNode : var.getMoves()) {
                    removed += clearRecursive(moveNode, visited);
                }
            }
        }
        return removed;
    }

    /**
     * Проверяет, приведёт ли переход к узлу targetNode к 3-кратному повторению позиции.
     * Возвращает true, если это 3-е вхождение (нужно остановить навигацию).
     */
    private boolean isThreefoldRepetition(ParentNode targetNode) {
        if (targetNode == null) return false;
        String newFen = normalizeFenForRepetition(targetNode.getSavedFenAfter());
        if (newFen == null) return false;
        return countFenInPath(currentNode, newFen) >= 2;
    }

    /**
     * Считает, сколько раз позиция (нормализованный FEN без halfMoveClock/fullMoveNumber)
     * уже встречалась в пути от currentNode к корню (включительно).
     *
     * @param startNode узел, от которого идём вверх
     * @param fen       нормализованный FEN искомой позиции
     * @return количество вхождений
     */
    private int countFenInPath(ParentNode startNode, String fen) {
        if (fen == null) return 0;
        int count = 0;
        ParentNode p = startNode;
        while (p != null) {
            String pFen = normalizeFenForRepetition(p.getSavedFenAfter());
            if (fen.equals(pFen)) count++;
            p = p.getParent();
        }
        return count;
    }

    private String normalizeFenForRepetition(String fen) {
        if (fen == null || fen.isEmpty()) return null;
        String[] parts = fen.trim().split("\\s+");
        if (parts.length < 4) return fen;
        return parts[0] + " " + parts[1] + " " + parts[2] + " " + parts[3];
    }
}