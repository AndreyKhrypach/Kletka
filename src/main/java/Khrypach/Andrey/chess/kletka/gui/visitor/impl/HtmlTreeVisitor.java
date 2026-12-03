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

package Khrypach.Andrey.chess.kletka.gui.visitor.impl;

import Khrypach.Andrey.chess.kletka.gui.board.ChessSymbols;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageManager;
import Khrypach.Andrey.chess.kletka.gui.model.*;
import Khrypach.Andrey.chess.kletka.gui.visitor.VariationTreeVisitor;
import lombok.Getter;
import lombok.Setter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * Визитер для генерации HTML-представления дерева вариантов
 * Новая версия: все продолжения хранятся в subVariations,
 * главная линия помечена флагом isMainLine
 */
public class HtmlTreeVisitor implements VariationTreeVisitor<String> {

    private static final Logger log = LoggerFactory.getLogger(HtmlTreeVisitor.class);
    private static final int HTML_INITIAL_CAPACITY = 1 << 22;
    private static final int WINDOW_PREVIEW_LIMIT = 8;
    private static final int WINDOW_PEEK_DEPTH = 8;

    private final LanguageManager languageManager = LanguageManager.getInstance();

    private final StringBuilder html = new StringBuilder(HTML_INITIAL_CAPACITY);
    @Getter
    private final Map<String, ParentNode> windowIndex = new HashMap<>();

    private final MoveNode activeNode;
    private final int fontSize;

    private final Stack<Integer> depthStack = new Stack<>();
    private final Stack<Boolean> isLastStack = new Stack<>();
    private int currentDepth = 0;
    private boolean currentIsLast = false;
    private boolean hasContent = false;
    private boolean isMainLine = true;

    private Variation currentVariation = null;
    private final Stack<Variation> variationStack = new Stack<>();

    @Getter
    @Setter
    private boolean firstMainMoveProcessed = false;
    private boolean hasRootVariations = false;
    @Getter
    @Setter
    private boolean isInVariation = false;
    private boolean isStartOfVariation = false;
    private boolean lastMoveWasWhite = false;
    private boolean isResumeAfterVariation = false;
    @Getter
    @Setter
    private int lastMoveNumber = 0;

    private boolean isFirstMainLineMove = true;
    @Getter
    @Setter
    private boolean isFirstRootVariation = true;
    private boolean wasResumeLine = false;
    private String gameResult;

    // счётчики нумерации для режима окна
    private int lastShownNumber = 0;
    private boolean lastShownWhite = false;
    private boolean windowLineOpen = false;
    private boolean windowAltPrinted = false;


    public HtmlTreeVisitor(MoveNode activeNode, int fontSize) {
        this.activeNode = activeNode;
        this.fontSize = fontSize;
        this.gameResult = "*";
    }

    @Override
    public void visitRootStart(RootNode rootNode) {
        log.trace("visitRootStart: subVariations size = {}",
                rootNode.getSubVariations() != null ? rootNode.getSubVariations().size() : 0);
        html.setLength(0);
        depthStack.clear();
        isLastStack.clear();
        variationStack.clear();
        currentDepth = 0;
        currentIsLast = false;
        hasContent = false;
        firstMainMoveProcessed = false;
        hasRootVariations = false;
        isInVariation = false;
        isStartOfVariation = false;
        lastMoveWasWhite = false;
        isResumeAfterVariation = false;
        lastMoveNumber = 0;
        isFirstMainLineMove = true;
        isFirstRootVariation = true;
        wasResumeLine = false;

        html.append("<!DOCTYPE html>\n");
        html.append("<html>\n");
        html.append("<head>\n");
        html.append("    <meta charset=\"UTF-8\">\n");
        html.append("    <style>\n");
        html.append(getCssStyles());
        html.append("    </style>\n");
        html.append("</head>\n");
        html.append("<body>\n");
        html.append("    <div class=\"tree-container\">\n");
    }

    @Override
    public void visitRootEnd(RootNode rootNode) {
        html.append("    </div>\n");
        html.append("    <script>\n");
        html.append(getJavaScript());
        html.append("    </script>\n");
        html.append("</body>\n");
        html.append("</html>\n");
    }

    @Override
    public void visitMainLineStart(Variation mainLine) {
        currentVariation = mainLine;
        isFirstMainLineMove = true;
        isMainLine = true;
    }

    @Override
    public void visitMainLineMove(MoveNode moveNode, int moveNumber, boolean isWhiteMove, boolean isFirstInLine) {
        log.trace("visitMainLineMove: moveNode={}, moveNumber={}, isWhiteMove={}, isFirstInLine={}, hasContent={}, isFirstMainLineMove={}",
                moveNode.getSan(), moveNumber, isWhiteMove, isFirstInLine, hasContent, isFirstMainLineMove);

        isMainLine = true;
        hasContent = true;
        isInVariation = false;
        isStartOfVariation = false;

        if (isFirstMainLineMove) {
            isFirstMainLineMove = false;
        } else {
            html.append(" ");
        }

        if (isWhiteMove) {
            html.append("<span class=\"move-number\">").append(moveNumber).append(".</span>");
            lastMoveWasWhite = true;
            lastMoveNumber = moveNumber;
            isResumeAfterVariation = false;
        } else {
            boolean needEllipsis = false;

            ParentNode parent = moveNode.getParent();
            if (parent != null && parent.isRoot() && isFirstInLine) {
                needEllipsis = true;
            } else if (isResumeAfterVariation) {
                needEllipsis = true;
                isResumeAfterVariation = false;
            }

            if (needEllipsis) {
                html.append("<span class=\"move-number\">").append(moveNumber).append("...</span>");
            }
            lastMoveWasWhite = false;
            lastMoveNumber = moveNumber;
        }

        String san = ChessSymbols.convertToChessSymbols(moveNode.getSan());
        boolean isActive = moveNode == activeNode;

        html.append("<span class=\"move");
        if (isActive) html.append(" active");
        html.append(" main-line-move\" data-move-id=\"")
                .append(moveNode.getNodeUuid())
                .append("\">")
                .append(san)
                .append("</span>");

        appendAnnotations(moveNode);
    }

    @Override
    public void visitMainLineMoveEnd(MoveNode moveNode) {
        // Ничего
    }

    @Override
    public void visitMainLineEnd(Variation mainLine) {
        if (gameResult != null && !gameResult.isEmpty()) {
            if (!gameResult.contains("*")) {
                html.append("<br>");
            } else {
                html.append(" ");
            }
            html.append("<span class=\"game-result\">")
                    .append(gameResult)
                    .append("</span>");
        }
    }

    @Override
    public void visitRootVariationsStart(RootNode rootNode, List<Variation> rootVariations) {
        hasRootVariations = !rootVariations.isEmpty();
        isFirstRootVariation = true;
        if (hasRootVariations) {
            html.append(" ");
        }
    }

    @Override
    public void visitRootVariationStart(Variation variation) {
        if (variation.isMainLine()) return;

        html.append("<br>");

        isFirstRootVariation = false;
        wasResumeLine = false;

        isInVariation = true;
        isStartOfVariation = true;
        isMainLine = false;

        variationStack.push(currentVariation);
        currentVariation = variation;

        List<Variation> siblings = getSiblings(variation);
        boolean isLast = siblings.indexOf(variation) == siblings.size() - 1;
        currentIsLast = isLast;
        isLastStack.push(isLast);

        String varName = variation.getName();
        if (varName == null || varName.isEmpty() || varName.equals("~") || varName.equals(languageManager.get(LanguageKeys.MAIN_LINE))) {
            varName = "";
        }

        String indentClass = "depth-" + currentDepth;
        String collapsedClass = "expanded";
        String toggleIcon = "▼";

        html.append("<span class=\"variation ").append(indentClass).append(" ").append(collapsedClass).append("\" data-depth=\"").append(currentDepth).append("\">");
        html.append("<span class=\"toggle-icon\" onclick=\"toggleVariation(this)\">").append(toggleIcon).append("</span>");
        if (!varName.isEmpty()) {
            html.append("<span class=\"variation-label\">").append(varName).append("</span>");
            html.append(" ");
        }
        html.append(" ");

        html.append("<span class=\"variation-preview\">");
        List<ParentNode> moves = variation.getMoves();
        if (!moves.isEmpty() && moves.get(0) instanceof MoveNode) {
            String firstSan = ChessSymbols.convertToChessSymbols(moves.get(0).getSan());
            html.append("(").append(firstSan).append(" ...)");
        }
        html.append("</span>");

        html.append("<span class=\"variation-content\" style=\"display:inline;\">");

        String symbol = currentIsLast ? "└─" : "├─";
        html.append("<span class=\"tree-symbol\">").append(symbol).append("</span>");
        html.append(" ");
    }

    @Override
    public void visitRootVariationMove(MoveNode moveNode, Variation variation,
                                       int moveNumber, boolean isWhiteMove, boolean isFirstInVariation) {
        if (variation.isMainLine()) return;
        hasContent = true;

        if (!isFirstInVariation) {
            html.append(" ");
        }

        log.trace("visitRootVariationMove: moveNumber={}, isWhiteMove={}, isFirstInVariation={}, isStartOfVariation={}, isMainLine={}",
                moveNumber, isWhiteMove, isFirstInVariation, isStartOfVariation, isMainLine);

        appendMove(moveNode, moveNumber, isWhiteMove, false);
    }

    @Override
    public void visitRootVariationEnd(Variation variation) {
        if (variation.isMainLine()) return;

        html.append("<span class=\"variation-end\">;</span>");
        html.append("</span>"); // variation-content
        html.append("</span>"); // variation

        wasResumeLine = true;

        isResumeAfterVariation = true;
        isInVariation = false;
        isStartOfVariation = false;
        isMainLine = true;

        if (!variationStack.isEmpty()) {
            currentVariation = variationStack.pop();
        }
    }

    @Override
    public void visitRootVariationsEnd(RootNode rootNode) {
        if (hasRootVariations) {
            isResumeAfterVariation = true;
        }
    }

    @Override
    public void visitVariationStart(Variation variation, int depth, ParentNode forkNode) {
        if (variation == null || variation.isMainLine()) return;

        if (!wasResumeLine) {
            html.append("<br>");
        }

        depthStack.push(currentDepth);
        isLastStack.push(currentIsLast);
        variationStack.push(currentVariation);

        currentDepth = depth;
        isInVariation = true;
        isStartOfVariation = true;
        isMainLine = false;

        List<Variation> siblings = getSiblings(variation);
        currentIsLast = siblings.indexOf(variation) == siblings.size() - 1;

        currentVariation = variation;

        String varName = variation.getName();
        if (varName == null || varName.isEmpty() || varName.equals("~") || varName.equals(languageManager.get(LanguageKeys.MAIN_LINE))) {
            varName = "";
        }

        String indentClass = "depth-" + currentDepth;
        String collapsedClass = "expanded";
        String toggleIcon = "▼";

        html.append("<span class=\"variation ").append(indentClass).append(" ").append(collapsedClass).append("\" data-depth=\"").append(currentDepth).append("\">");
        html.append("<span class=\"toggle-icon\" onclick=\"toggleVariation(this)\">").append(toggleIcon).append("</span>");
        if (!varName.isEmpty()) {
            html.append("<span class=\"variation-label\">").append(varName).append("</span>");
            html.append(" ");
        }
        html.append(" ");

        html.append("<span class=\"variation-preview\">");
        List<ParentNode> moves = variation.getMoves();
        if (!moves.isEmpty() && moves.get(0) instanceof MoveNode) {
            String firstSan = ChessSymbols.convertToChessSymbols(moves.get(0).getSan());
            html.append("(").append(firstSan).append(" ...)");
        }
        html.append("</span>");

        html.append("<span class=\"variation-content\" style=\"display:inline;\">");

        String symbol = currentIsLast ? "└─" : "├─";
        html.append("<span class=\"tree-symbol\">").append(symbol).append("</span>");
        html.append(" ");
    }

    @Override
    public void visitVariationMove(MoveNode moveNode, Variation variation, int depth,
                                   int moveNumber, boolean isWhiteMove, boolean isFirstInVariation) {
        if (variation.isMainLine()) return;
        hasContent = true;

        if (!isFirstInVariation) {
            html.append(" ");
        }

        if (isFirstInVariation) {
            isStartOfVariation = true;
            isResumeAfterVariation = false;
        }

        appendMove(moveNode, moveNumber, isWhiteMove, false);
    }

    @Override
    public void visitVariationEnd(Variation variation) {
        if (variation == null || variation.isMainLine()) return;

        html.append("<span class=\"variation-end\">;</span>");
        html.append("</span>"); // variation-content
        html.append("</span>"); // variation

        wasResumeLine = true;

        isInVariation = false;
        isStartOfVariation = false;
        isMainLine = true;

        if (!variationStack.isEmpty()) {
            currentVariation = variationStack.pop();
        }
        if (!depthStack.isEmpty()) {
            currentDepth = depthStack.pop();
            currentIsLast = isLastStack.pop();
        }
    }

    @Override
    public void visitAnnotation(MoveNode moveNode, MoveAnnotation annotation) {
        // Обрабатывается в appendMove
    }

    @Override
    public void visitComment(MoveNode moveNode, String comment) {
        // Обрабатывается в appendMove
    }

    @Override
    public String getResult() {
        return html.toString();
    }

    /**
     * Окно вокруг текущего хода: путь корень→currentNode + превью альтернатив
     * на каждом узле пути + forwardCount ходов вперёд по next.
     * Для больших деревьев (книга) — вместо traverse(): ~1500 узлов DOM вместо 510k.
     */
    public String buildWindow(RootNode rootNode, ParentNode currentNode, int forwardCount) {
        visitRootStart(rootNode);

        lastShownNumber = 0;
        lastShownWhite = false;

        windowIndex.clear();

        windowLineOpen = false;
        windowAltPrinted = false;

        List<ParentNode> path = new ArrayList<>();
        ParentNode n = (currentNode == null || currentNode.isRoot()) ? null : currentNode;
        while (n != null && !n.isRoot()) {
            path.add(n);
            n = n.getParent();
        }
        Collections.reverse(path);

        ParentNode fork = rootNode;

        // 1. Путь корень → currentNode; если мы в корне — начинаем с первого хода главной линии
        if (path.isEmpty()) {
            ParentNode rootNext = rootNode.getNext();
            if (rootNext != null && !rootNext.isRoot()) {
                appendWindowMove(rootNext);
                appendAlternativeLines(rootNode, rootNext);
                fork = rootNext;
            }
        } else {
            for (ParentNode node : path) {
                appendWindowMove(node);
                appendAlternativeLines(fork, node);
                fork = node;
            }
        }

        // 2. Ходы вперёд по next
        ParentNode fwd = fork == null ? null : fork.getNext();
        int shown = 0;
        while (fwd != null && !fwd.isRoot() && shown < forwardCount) {
            appendWindowMove(fwd);
            appendAlternativeLines(fork, fwd);
            fork = fwd;
            shown++;
            fwd = fwd.getNext();
        }
        if (fwd != null && !fwd.isRoot()) {
            closeWindowLine();
            html.append("<div class=\"win-more\"><span class=\"more-forward\">▼ ещё ")
                    .append(forwardCount).append("</span></div>");
        }

        closeWindowLine();
        visitRootEnd(rootNode);
        return html.toString();
    }

    private void closeWindowLine() {
        if (windowLineOpen) {
            html.append("</div>");
            windowLineOpen = false;
        }
    }

    private void appendWindowMove(ParentNode node) {
        if (!(node instanceof MoveNode moveNode)) return;

        int ply = node.getAbsolutePly();
        boolean isWhite;
        int number;
        if (ply > 0) {
            isWhite = (ply % 2 == 1);
            number = (ply + 1) / 2;
        } else {
            isWhite = true;
            number = lastShownNumber > 0 ? lastShownNumber : 1;
        }

        boolean isMain = node.getOwningVariation() != null
                && node.getOwningVariation().isMainLine();

        windowIndex.put(node.getNodeUuid(), node);

        // перенос строки — ТОЛЬКО после списка вариантов или в начале окна
        boolean needBreak = windowAltPrinted || !windowLineOpen;

        if (needBreak) {
            closeWindowLine();
            html.append("<div class=\"win-line");
            if (isMain) html.append(" win-main");
            if (!isWhite) html.append(" win-cont");
            html.append("\">");
            windowLineOpen = true;
            windowAltPrinted = false;
        } else {
            html.append(" ");
        }

        if (isWhite) {
            html.append("<span class=\"move-number\">").append(number).append(".</span>");
        } else if (needBreak || lastShownNumber != number) {
            html.append("<span class=\"move-number\">").append(number).append("...</span>");
        }

        lastShownWhite = isWhite;
        lastShownNumber = number;

        html.append("<span class=\"move");
        if (moveNode == activeNode) html.append(" active");
        html.append(isMain ? " main-line-move" : " variation-move");
        html.append("\" data-move-id=\"").append(node.getNodeUuid()).append("\">")
                .append(ChessSymbols.convertToChessSymbols(moveNode.getSan())).append("</span>");
        appendAnnotations(moveNode);
    }

    private void appendAlternativeLines(ParentNode forkNode, ParentNode continuation) {
        if (forkNode == null) return;

        List<Variation> alts = new ArrayList<>();
        for (Variation v : forkNode.getSubVariations()) {
            if (v == null || v.isEmpty()) continue;
            ParentNode f = v.getFirstNode();
            if (f == null || f.isRoot()) continue;
            if (continuation != null && f == continuation) continue;
            alts.add(v);
        }
        if (alts.isEmpty()) return;

        closeWindowLine();

        List<Variation> preview = new ArrayList<>();
        for (Variation v : alts) {
            if (preview.size() >= WINDOW_PREVIEW_LIMIT) break;
            preview.add(v);
        }
        int rest = alts.size() - preview.size();
        int total = preview.size() + (rest > 0 ? 1 : 0);
        int idx = 0;

        html.append("<div class=\"alt-block\">");

        for (Variation v : preview) {
            ParentNode first = v.getFirstNode();
            windowIndex.put(first.getNodeUuid(), first);
            boolean isMain = isMainLineNode(first, v);

            List<ParentNode> peek = new ArrayList<>();
            ParentNode m = first.getNext();
            while (m != null && !m.isRoot() && peek.size() < WINDOW_PEEK_DEPTH) {
                if (m instanceof MoveNode) {
                    peek.add(m);
                    windowIndex.put(m.getNodeUuid(), m);
                }
                m = m.getNext();
            }
            boolean hasTail = !peek.isEmpty();

            int ply = first.getAbsolutePly();
            boolean altIsBlack = ply > 0 && ply % 2 == 0;
            boolean isLast = (idx == total - 1);
            idx++;

            html.append("<div class=\"win-alt");
            if (altIsBlack) html.append(" win-alt-black");
            html.append("\">");
            html.append("<span class=\"tl\">")
                    .append(isLast ? "\u2514\u2500" : "\u251C\u2500")
                    .append("</span>");

            if (ply > 0) {
                int number = (ply + 1) / 2;
                html.append("<span class=\"move-number\">").append(number)
                        .append(ply % 2 == 1 ? "." : "...").append("</span>");
            }

            html.append(hasTail
                    ? "<span class=\"var-toggle\" onclick=\"toggleAlt(this)\">\u25B8</span>"
                    : "<span class=\"var-toggle var-toggle-leaf\">\u25B8</span>");

            html.append("<span class=\"var-mark\">\u22A2</span>");
            html.append("<span class=\"var-preview").append(isMain ? " var-main" : "")
                    .append("\" data-move-id=\"")
                    .append(first.getNodeUuid()).append("\">")
                    .append(ChessSymbols.convertToChessSymbols(first.getSan()))
                    .append("</span>");

            if (hasTail) {
                html.append("<span class=\"var-content\" style=\"display:none\">");
                for (ParentNode pm : peek) {
                    boolean pmMain = pm.getOwningVariation() != null
                            && pm.getOwningVariation().isMainLine();
                    html.append(" <span class=\"var-move").append(pmMain ? " var-main" : "")
                            .append("\" data-move-id=\"")
                            .append(pm.getNodeUuid()).append("\">")
                            .append(ChessSymbols.convertToChessSymbols(pm.getSan()))
                            .append("</span>");
                }
                if (m != null && !m.isRoot()) {
                    html.append(" <span class=\"var-ellipsis\">\u2026</span>");
                }
                html.append("</span>");
            }

            html.append("</div>");
        }

        if (rest > 0) {
            int forkPly = forkNode.getAbsolutePly();
            boolean restIsBlack = forkPly > 0 && forkPly % 2 == 1;
            html.append("<div class=\"win-alt");
            if (restIsBlack) html.append(" win-alt-black");
            html.append("\"><span class=\"tl\">\u2514\u2500</span>");
            html.append("<span class=\"var-count\" data-alts=\"")
                    .append(forkNode.getNodeUuid()).append("\">(+").append(rest).append(")</span></div>");
        }

        html.append("</div>");
        windowAltPrinted = true;
    }

    private boolean isMainLineNode(ParentNode node, Variation owner) {
        if (owner != null && owner.isMainLine()) return true;
        Variation ov = node != null ? node.getOwningVariation() : null;
        return ov != null && ov.isMainLine();
    }

    public void setGameResult(String result) {
        this.gameResult = result != null ? result : "*";
    }

    // ========== ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ ==========

    private void appendMove(MoveNode moveNode, int moveNumber, boolean isWhiteMove, boolean isMainLineParam) {
        if (moveNode == null) return;

        boolean isActive = moveNode == activeNode;
        String san = ChessSymbols.convertToChessSymbols(moveNode.getSan());

        boolean isMainLineMove = isMainLineParam;

        if (!isMainLineMove && currentVariation != null && currentVariation.isMainLine()) {
            isMainLineMove = true;
        }
        if (moveNode.getOwningVariation() != null && !moveNode.getOwningVariation().isMainLine()) {
            isMainLineMove = false;
        }

        String activeClass = isActive ? " active" : "";
        String mainClass = isMainLineMove ? " main-line-move" : " variation-move";

        if (isWhiteMove) {
            html.append("<span class=\"move-number\">").append(moveNumber).append(".</span>");
            if (isStartOfVariation) {
                isStartOfVariation = false;
            }
            if (isResumeAfterVariation) {
                isResumeAfterVariation = false;
            }
            lastMoveWasWhite = true;
        } else {
            boolean needNumber = false;

            if (moveNumber == 1 && isMainLineMove && !lastMoveWasWhite && !hasContent) {
                needNumber = true;
            } else if (isStartOfVariation && !isMainLineMove) {
                needNumber = true;
                isStartOfVariation = false;
            } else if (isResumeAfterVariation) {
                needNumber = true;
                isResumeAfterVariation = false;
            }

            if (needNumber) {
                html.append("<span class=\"move-number\">").append(moveNumber).append("...</span>");
            }
            lastMoveWasWhite = false;
        }
        lastMoveNumber = moveNumber;

        html.append("<span class=\"move").append(activeClass).append(mainClass)
                .append("\" data-move-id=\"").append(moveNode.getNodeUuid())
                .append("\">").append(san).append("</span>");

        appendAnnotations(moveNode);
    }

    private void appendAnnotations(MoveNode moveNode) {
        if (moveNode.getAnnotation() != null) {
            String ann = moveNode.getAnnotation().getSymbol();
            if (ann != null && !ann.isEmpty()) {
                html.append("<span class=\"annotation\">").append(ann).append("</span>");
            }
        }
        for (MoveAnnotation ann : moveNode.getAdditionalAnnotations()) {
            String symbol = ann.getSymbol();
            if (symbol != null && !symbol.isEmpty()) {
                html.append("<span class=\"annotation\">").append(symbol).append("</span>");
            }
        }
        if (moveNode.getComment() != null && !moveNode.getComment().trim().isEmpty()) {
            html.append("<span class=\"comment\">{").append(moveNode.getComment()).append("}</span>");
        }
    }

    private List<Variation> getSiblings(Variation variation) {
        List<Variation> siblings = new ArrayList<>();
        if (variation == null) return siblings;

        ParentNode parentNode = variation.getParentNodeRef();
        if (parentNode == null) return siblings;

        for (Variation var : parentNode.getSubVariations()) {
            if (var != null && !var.isMainLine() && !var.isEmpty()) {
                siblings.add(var);
            }
        }
        return siblings;
    }

    // ========== CSS СТИЛИ ==========

    private String getCssStyles() {
        return """
                * { margin: 0; padding: 0; box-sizing: border-box; }
                body { font-family: 'Consolas', 'Segoe UI', monospace; background-color: white; padding: 4px 8px; overflow-x: auto; }
                .tree-container { font-size: %dpx; line-height: 1.6; color: #2c3e50; display: block; max-width: 100%%; word-wrap: break-word; padding: 2px 0; contain: layout style; }
                .main-line-move { font-family: 'Segoe UI', 'Liberation Sans', 'Arial', sans-serif; font-weight: 900; color: #1a1a1a; display: inline; white-space: normal; }
                .variation-move { font-weight: normal; color: #2c3e50; display: inline; white-space: normal; }
                .variation.depth-0 { padding-left: 0px; }
                .variation.depth-1 { padding-left: 14px; }
                .variation.depth-2 { padding-left: 12px; }
                .variation.depth-3 { padding-left: 10px; }
                .variation.depth-4 { padding-left: 8px; }
                .variation.depth-5 { padding-left: 6px; }
                .variation.depth-6 { padding-left: 4px; }
                .variation.depth-7 { padding-left: 3px; }
                .variation.depth-8 { padding-left: 2px; }
                .variation.depth-9 { padding-left: 1px; }
                .variation.depth-10 { padding-left: 0px; }
                .variation { display: inline-block; white-space: normal; word-wrap: break-word; max-width: 100%%; contain: layout style paint; }
                .variation-content { display: inline; white-space: normal; word-wrap: break-word; }
                .tree-symbol { color: #8b5a2b; font-weight: bold; font-family: 'Consolas', monospace; font-size: 12px; display: inline; white-space: nowrap; }
                .move-number { color: #6b5a3b; font-weight: normal; display: inline; white-space: nowrap; }
                .move { display: inline; cursor: pointer; padding: 0 2px; border-radius: 2px; white-space: nowrap; }
                .move:hover { background-color: #f0e8d8; }
                .move.active { background-color: #d4c4a8; color: #5a3e1b; font-weight: bold; padding: 0 4px; }
                .variation-label { color: #8b5a2b; font-weight: bold; display: inline; margin-right: 2px; white-space: nowrap; }
                .toggle-icon { cursor: pointer; color: #8b5a2b; font-size: 11px; margin-right: 2px; user-select: none; display: inline; white-space: nowrap; }
                .toggle-icon:hover { color: #5a3e1b; font-weight: bold; }
                .variation.collapsed .variation-content { display: none !important; }
                .variation.collapsed .variation-preview { display: inline; color: #666; font-style: italic; white-space: nowrap; }
                .variation.expanded .variation-preview { display: none; }
                .variation.expanded .variation-content { display: inline !important; }
                .annotation { color: #cc3333; font-weight: bold; display: inline; white-space: nowrap; }
                .comment { color: #666666; font-style: italic; display: inline; margin-left: 2px; white-space: normal; }
                .variation-end { color: #8b5a2b; font-weight: bold; display: inline; white-space: nowrap; margin-left: 0px; }
                .game-result {\s
                                 font-weight: bold;\s
                                 color: #1a1a1a;\s
                                 display: inline-block;\s
                                 white-space: nowrap;
                                 margin-top: 4px;
                                 padding: 2px 4px;
                                 background-color: #f5f0e8;
                                 border-radius: 3px;
                             }
                .win-line { display: block; padding: 2px 0; }
                .win-line .move-number { color: #6b5a3b; }
                .win-cont { padding-left: 44px; }
                .win-cont .move-number { color: #8a7350; }
                .win-main .move { font-weight: 900; color: #111111; }
                .alt-block { display: block; margin-left: 18px; padding-left: 10px; border-left: 1px solid #d9c9b4; }
                .tl { color: #b39b7a; font-family: 'Consolas', monospace; margin-right: 3px; }
                .win-alt { display: block; padding-left: 0; line-height: 1.6; }
                .win-alt.win-alt-black { padding-left: 22px; }
                .win-alt .move-number { color: #8a7350; font-size: 11px; }
                .win-alt .var-preview.var-main { font-weight: 900; color: #111111; }
                .win-alt .var-preview.active { background-color: #d4c4a8; border-radius: 2px; padding: 0 3px; }
                .win-alt .var-move.var-main { font-weight: 900; color: #111111; }
                .var-toggle { display: inline-block; width: 14px; color: #8b5a2b; cursor: pointer; user-select: none; font-size: 11px; }
                .var-toggle:hover { color: #5a3e1b; font-weight: bold; }
                .var-toggle-leaf { cursor: default; color: #c9b79c; }
                .var-mark { color: #8b5a2b; font-weight: bold; margin-right: 3px; }
                .var-preview { color: #6d4c2f; font-weight: 600; cursor: pointer; white-space: nowrap; }
                .var-preview:hover { text-decoration: underline; }
                .var-content { color: #4a4a4a; }
                .var-move { cursor: pointer; padding: 0 1px; border-radius: 2px; white-space: nowrap; }
                .var-move:hover { background-color: #f0e8d8; text-decoration: underline; }
                .var-ellipsis { color: #999; }
                .var-count { color: #8b5a2b; font-weight: bold; cursor: pointer; }
                .var-count:hover { text-decoration: underline; }
                .win-more { padding-left: 22px; }
                .more-forward { color: #2e6da4; font-weight: bold; cursor: pointer; display: inline-block; padding: 6px 0; }
                .more-forward:hover { text-decoration: underline; }
                """.formatted(fontSize);
    }

    private String getJavaScript() {
        return """
                document.addEventListener('click', function(e) {
                    var t = e.target;
                    if (!t || !t.closest || !window.javaBridge) return;

                    var mv = t.closest('.move, .var-preview');
                    if (mv && mv.dataset && mv.dataset.moveId) {
                        javaBridge.onMoveSelected(mv.dataset.moveId);
                        return;
                    }
                    var cnt = t.closest('.var-count');
                    if (cnt && cnt.dataset && cnt.dataset.alts) {
                        javaBridge.onShowAlternatives(cnt.dataset.alts);
                        return;
                    }
                    if (t.closest('.more-forward')) {
                        javaBridge.onLoadMore();
                    }
                });
                function toggleVariation(element) {
                    var variation = element.closest('.variation');
                    if (!variation) return;
                    var content = variation.querySelector('.variation-content');
                    var preview = variation.querySelector('.variation-preview');
                    var collapsed = variation.classList.contains('collapsed');
                    if (collapsed) {
                        variation.classList.remove('collapsed');
                        variation.classList.add('expanded');
                        element.textContent = '▼';
                        if (content) content.style.display = 'inline';
                        if (preview) preview.style.display = 'none';
                    } else {
                        variation.classList.remove('expanded');
                        variation.classList.add('collapsed');
                        element.textContent = '▶';
                        if (content) content.style.display = 'none';
                        if (preview) preview.style.display = 'inline';
                    }
                }
                function toggleAlt(el) {
                    var line = el.closest('.win-alt');
                    if (!line) return;
                    var body = line.querySelector('.var-content');
                    if (!body) return;
                    var open = body.style.display !== 'none';
                    body.style.display = open ? 'none' : 'inline';
                    el.textContent = open ? '▸' : '▾';
                }
                """;
    }
}