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

package Khrypach.Andrey.chess.kletka.database.parser;

import Khrypach.Andrey.chess.kletka.database.parser.enums.PgnTokenType;
import Khrypach.Andrey.chess.kletka.gui.model.MoveAnnotation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Токенизатор PGN
 * Разбивает PGN строку на токены
 */
public class PgnTokenizer {

    private static final Logger log = LoggerFactory.getLogger(PgnTokenizer.class);

    // Регулярные выражения для различных элементов PGN
    private static final Pattern TOKEN_PATTERN = Pattern.compile(
            "\\[|]|" +
                    "\"[^\"]*\"|" +
                    "\\d+\\s*\\.\\.\\.|" +
                    "\\d+\\s*\\.|" +
                    "\\{([^}]*)}|" +
                    "\\(|\\)|" +
                    "\\$\\d+|" +
                    "[!?]+|" +
                    "[+−]?[−+][+−]?|" +
                    " ± | ∓ | ∞ | ≅ |" +
                    " \\+– | \\+= | = | =\\+ | –\\+ |" +
                    "1-0|0-1|1/2-1/2|\\*|" +
                    "O-O-O|O-O|" +
                    "[A-Za-z]?[a-h]?[1-8]?[xX]?[a-h][1-8]=[QRBN][+#*]{0,2}|" +
                    "[A-Za-z]?[a-h]?[1-8]?[xX]?[a-h][1-8][+#*]{0,2}|" +
                    "[A-Za-z][a-z]?[1-8]?[xX]?[a-h][1-8]=[QRBN][+#*]{0,2}|" +
                    "[A-Za-z][a-z]?[1-8]?[xX]?[a-h][1-8][+#*]{0,2}|" +
                    "\\S+"
    );

    private static final Pattern RE_CYRILLIC = Pattern.compile("[А-Яа-я]");
    private static final Pattern RE_WORD = Pattern.compile("[А-Яа-яA-Za-z]+");
    private static final Pattern RE_MOVE_STAR =
            Pattern.compile("^[A-Za-z]?[a-h]?[1-8]?[xX]?[a-h][1-8]=?[QRBN]?\\*");
    private static final Pattern RE_RESULT = Pattern.compile("1-0|0-1|1/2-1/2|\\*");
    private static final Pattern RE_NUMBER_ELLIPSIS = Pattern.compile("\\d+\\s*\\.\\.\\.");
    private static final Pattern RE_NUMBER_DOT = Pattern.compile("\\d+\\s*\\.");
    private static final Pattern RE_NAG = Pattern.compile("\\$\\d+");
    private static final Pattern RE_CHECK_MARKS = Pattern.compile("[#+]+");
    private static final Pattern RE_MOVE_SUFFIXED =
            Pattern.compile("^[A-Za-z]?[a-h]?[1-8]?[xX]?[a-h][1-8]=?[QRBN]?[+#]{0,2}$");
    private static final Pattern RE_MOVE_SUFFIXED_2 =
            Pattern.compile("^[A-Za-z][a-h]?[1-8]?[xX]?[a-h][1-8]=?[QRBN]?[+#]{0,2}$");
    private static final Pattern RE_PIECE_LETTERS =
            Pattern.compile("[A-Za-z][a-h]?[1-8]?");
    private static final Pattern RE_PAWN_PLAIN = Pattern.compile("^[a-h][1-8]$");
    private static final Pattern RE_PAWN_CAPTURE = Pattern.compile("^[a-h]x[a-h][1-8]$");
    private static final Pattern RE_PAWN_PROMO = Pattern.compile("^[a-h][1-8]=[QRBN]$");
    private static final Pattern RE_PAWN_CAPTURE_PROMO = Pattern.compile("^[a-h]x[a-h][1-8]=[QRBN]$");
    private static final Pattern RE_HEADER_LIKE = Pattern.compile("[A-Z][a-zA-Z]+");

    private static final String[] HEADER_KEYS = {
            "Event", "Site", "Date", "Round", "White", "Black", "Result",
            "WhiteElo", "BlackElo", "ECO", "Opening", "Variation",
            "Annotator", "WhiteTeam", "BlackTeam", "Source",
            "WhiteFideId", "BlackFideId", "TimeControl", "PlyCount",
            "EventDate", "Subround", "FEN", "SetUp", "EventType"
    };

    private static final Set<String> ANNOTATION_SYMBOLS =
            Arrays.stream(MoveAnnotation.values())
                    .map(MoveAnnotation::getSymbol)
                    .collect(Collectors.toUnmodifiableSet());

    private static final Set<String> ANNOTATION_SYMBOLS_TRIMMED =
            Arrays.stream(MoveAnnotation.values())
                    .map(a -> a.getSymbol().trim())
                    .collect(Collectors.toUnmodifiableSet());

    /**
     * Аннотации по убыванию длины символа: "++" (DOUBLE_CHECK) должен
     * проверяться раньше "+" (CHECK), иначе двойной шах распадается на два шаха.
     */
    private static final List<MoveAnnotation> ANNOTATIONS_LONGEST_FIRST =
            Arrays.stream(MoveAnnotation.values())
                    .sorted(Comparator.comparingInt((MoveAnnotation a) -> a.getSymbol().length()).reversed())
                    .toList();

    private String input;
    private int position;
    private int line;
    private int column;
    private List<PgnToken> tokens;
    private Matcher tokenMatcher;

    /**
     * Токенизирует PGN строку
     */
    public List<PgnToken> tokenize(String input) {
        log.debug("START TOKENIZATION - Input length: {} characters", input != null ? input.length() : 0);

        if (input == null || input.isEmpty()) {
            log.warn("Input is null or empty!");
            return new ArrayList<>();
        }

        if (RE_CYRILLIC.matcher(input).find()) {
            log.warn("PGN contains Russian characters - may cause issues!");
        }

        long startTime = System.currentTimeMillis();

        this.input = input;
        this.position = 0;
        this.line = 1;
        this.column = 1;
        this.tokens = new ArrayList<>();
        this.tokenMatcher = TOKEN_PATTERN.matcher(input);

        int tokenCount = 0;
        int maxIterations = input.length() * 2;
        int iterations = 0;

        while (position < input.length() && iterations < maxIterations) {
            iterations++;
            char current = input.charAt(position);

            if (Character.isWhitespace(current)) {
                boolean isPartOfPositionAnnotation = false;
                for (MoveAnnotation ann : ANNOTATIONS_LONGEST_FIRST) {
                    String symbol = ann.getSymbol();
                    if (!symbol.isEmpty() && symbol.charAt(0) == ' '
                            && input.startsWith(symbol, position)) {
                        isPartOfPositionAnnotation = true;
                        break;
                    }
                }

                if (!isPartOfPositionAnnotation) {
                    skipWhitespace();
                    continue;
                }
            }

            PgnToken token = parseNextToken();
            if (token != null) {
                tokens.add(token);
                tokenCount++;
            }
        }

        if (iterations >= maxIterations) {
            log.error("Max iterations reached! Possible infinite loop. Position: {}, tokens: {}, last char: '{}'",
                    position, tokens.size(), position < input.length() ? input.charAt(position) : "EOF");
        }

        tokens.add(new PgnToken(PgnTokenType.EOF, "", line, column));

        long endTime = System.currentTimeMillis();
        log.debug("TOKENIZATION COMPLETE - Total tokens: {}, iterations: {}, time: {} ms",
                tokens.size(), iterations, endTime - startTime);
        log.trace("First 10 tokens: {}", getFirstTokens());

        return tokens;
    }

    private String getFirstTokens() {
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(10, tokens.size());
        for (int i = 0; i < limit; i++) {
            if (i > 0) sb.append(", ");
            sb.append(tokens.get(i));
        }
        return sb.toString();
    }

    /**
     * Парсит следующий токен
     */
    private PgnToken parseNextToken() {
        char current = input.charAt(position);

        int startLine = line;
        int startColumn = column;

        if (current == '[') {
            position++;
            column++;
            return new PgnToken(PgnTokenType.HEADER_START, "[", startLine, startColumn);
        }

        if (current == ']') {
            position++;
            column++;
            return new PgnToken(PgnTokenType.HEADER_END, "]", startLine, startColumn);
        }

        if (current == '"') {
            return parseQuotedString();
        }

        if (current == '{') {
            return parseComment();
        }

        if (current == '(') {
            position++;
            column++;
            return new PgnToken(PgnTokenType.VARIATION_START, "(", startLine, startColumn);
        }

        if (current == ')') {
            position++;
            column++;
            return new PgnToken(PgnTokenType.VARIATION_END, ")", startLine, startColumn);
        }

        if (current == '=' && position + 1 < input.length() && input.charAt(position + 1) == ')') {
            position++;
            column++;
            return new PgnToken(PgnTokenType.VARIATION_END, ")", startLine, startColumn);
        }

        if (position + 2 <= input.length()) {
            char c1 = input.charAt(position);
            char c2 = position + 1 < input.length() ? input.charAt(position + 1) : '\0';
            if ((c1 == '!' || c1 == '?') && (c2 == '!' || c2 == '?')) {
                String twoChars = new String(new char[]{c1, c2});

                // Проверяем, что это не часть хода
                boolean isPartOfMove = false;
                if (position + 2 < input.length()) {
                    char nextChar = input.charAt(position + 2);
                    if (Character.isLetterOrDigit(nextChar) || nextChar == 'x') {
                        isPartOfMove = true;
                    }
                }

                if (!isPartOfMove) {
                    position += 2;
                    column += 2;
                    return new PgnToken(PgnTokenType.ANNOTATION, twoChars, startLine, startColumn);
                }
            }
        }

        for (MoveAnnotation ann : ANNOTATIONS_LONGEST_FIRST) {
            String symbol = ann.getSymbol();
            if (input.startsWith(symbol, position)) {
                boolean isPartOfMove = false;
                if (!symbol.startsWith(" ")) {
                    if (position + symbol.length() < input.length()) {
                        char nextChar = input.charAt(position + symbol.length());
                        if (Character.isLetterOrDigit(nextChar) || nextChar == 'x') {
                            if (symbol.length() == 1 && (symbol.equals("!") || symbol.equals("?"))) {
                                if (position + symbol.length() + 1 < input.length()) {
                                    String nextTwo = input.substring(position, position + symbol.length() + 1);
                                    if (nextTwo.equals("!?") || nextTwo.equals("?!")) {
                                        continue;
                                    }
                                }
                            }
                            isPartOfMove = true;
                        }
                    }
                }

                if (!isPartOfMove) {
                    position += symbol.length();
                    column += symbol.length();
                    return new PgnToken(PgnTokenType.ANNOTATION, symbol, startLine, startColumn);
                }
            }
        }


        tokenMatcher.region(position, input.length());
        if (tokenMatcher.lookingAt()) {
            String tokenValue = tokenMatcher.group();

            if (tokenValue.startsWith("=") || (tokenValue.matches("[#+]+") && !tokenValue.isEmpty())) {
                position += tokenValue.length();
                column += tokenValue.length();
                return null;
            }

            position += tokenValue.length();
            column += tokenValue.length();

            // ========== createToken может вернуть null для "--" ==========
            // Токен пропущен (например, "--"), уже сдвинули позицию
            return createToken(tokenValue, startLine, startColumn);
        }

        position++;
        column++;
        return null;
    }

    /**
     * Парсит строку в кавычках
     */
    private PgnToken parseQuotedString() {
        int startLine = line;
        int startColumn = column;

        position++;
        column++;

        StringBuilder value = new StringBuilder();
        while (position < input.length() && input.charAt(position) != '"') {
            if (input.charAt(position) == '\n') {
                line++;
                column = 1;
            } else {
                column++;
            }
            value.append(input.charAt(position));
            position++;
        }

        if (position < input.length() && input.charAt(position) == '"') {
            position++;
            column++;
        }

        String quotedValue = value.toString();
        log.trace("Quoted string: '{}'", quotedValue);
        return new PgnToken(PgnTokenType.HEADER_VALUE, quotedValue, startLine, startColumn);
    }

    /**
     * Парсит комментарий
     */
    private PgnToken parseComment() {
        int startLine = line;
        int startColumn = column;

        position++;
        column++;

        StringBuilder comment = new StringBuilder();
        while (position < input.length() && input.charAt(position) != '}') {
            if (input.charAt(position) == '\n') {
                line++;
                column = 1;
            } else {
                column++;
            }
            comment.append(input.charAt(position));
            position++;
        }

        if (position < input.length() && input.charAt(position) == '}') {
            position++;
            column++;
        }

        String commentText = comment.toString().trim();
        log.trace("Comment: '{}'", commentText);
        return new PgnToken(PgnTokenType.COMMENT_TEXT, commentText, startLine, startColumn);
    }


    /**
     * Создает токен на основе значения
     */
    private PgnToken createToken(String value, int line, int column) {
        if (value == null || value.trim().isEmpty()) {
            log.warn("Skipping empty token at line {}, column {}", line, column);
            return null;
        }

        PgnTokenType type = determineTokenType(value);

        // Если тип null - пропускаем токен (например, для "--")
        if (type == null) {
            log.trace("Skipping token with null type: '{}'", value);
            return null;
        }

        PgnToken token = new PgnToken(type, value, line, column);
        log.trace("Created token: type={}, value='{}', line={}, col={}", type, value, line, column);

        if (type == PgnTokenType.VARIATION_START || type == PgnTokenType.VARIATION_END) {
            log.trace("Created token: type={}, value='{}', line={}, col={}", type, value, line, column);
        }

        return token;
    }

    /**
     * Определяет тип токена
     */
    private PgnTokenType determineTokenType(String value) {
        if (value.contains("(") || value.contains(")")) {
            switch (value) {
                case "O-O", "O-O-O" -> { return PgnTokenType.MOVE; }
                case "(" -> { return PgnTokenType.VARIATION_START; }
                case ")" -> { return PgnTokenType.VARIATION_END; }
            }
        }

        if (RE_CYRILLIC.matcher(value).find()) {
            log.warn("Russian characters detected in token: '{}'", value);
            if (RE_WORD.matcher(value).matches()) {
                return PgnTokenType.HEADER_KEY;
            }
        }

        if (isAnnotationSymbol(value)) {
            return PgnTokenType.ANNOTATION;
        }

        if (RE_MOVE_STAR.matcher(value).matches()) {
            return PgnTokenType.MOVE;
        }
        if (RE_RESULT.matcher(value).matches()) {
            return PgnTokenType.RESULT;
        }
        if (RE_NUMBER_ELLIPSIS.matcher(value).matches()) {
            return PgnTokenType.MOVE_NUMBER_ELLIPSIS;
        }
        if (RE_NUMBER_DOT.matcher(value).matches()) {
            return PgnTokenType.MOVE_NUMBER;
        }
        if (RE_NAG.matcher(value).matches()) {
            return PgnTokenType.NAG;
        }
        if (RE_CHECK_MARKS.matcher(value).matches()) {
            return null;
        }

        if (value.equals("O-O") || value.equals("O-O-O")) {
            return PgnTokenType.MOVE;
        }

        for (String key : HEADER_KEYS) {
            if (value.equals(key)) {
                return PgnTokenType.HEADER_KEY;
            }
        }

        if (RE_MOVE_SUFFIXED.matcher(value).matches() || RE_MOVE_SUFFIXED_2.matcher(value).matches()) {
            if (value.length() >= 2 || RE_PIECE_LETTERS.matcher(value).matches()) {
                return PgnTokenType.MOVE;
            }
        }

        if (RE_PAWN_PLAIN.matcher(value).matches()
                || RE_PAWN_CAPTURE.matcher(value).matches()
                || RE_PAWN_PROMO.matcher(value).matches()
                || RE_PAWN_CAPTURE_PROMO.matcher(value).matches()) {
            return PgnTokenType.MOVE;
        }

        if (RE_HEADER_LIKE.matcher(value).matches()) {
            return PgnTokenType.HEADER_KEY;
        }

        if (value.equals("--")) {
            return null;
        }

        log.warn("Unknown token type for value: '{}'", value);
        return PgnTokenType.MOVE;
    }

    /**
     * Проверяет, является ли строка символом аннотации из MoveAnnotation
     */
    private boolean isAnnotationSymbol(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        return ANNOTATION_SYMBOLS.contains(value)
                || ANNOTATION_SYMBOLS_TRIMMED.contains(value.trim());
    }

    /**
     * Пропускает пробельные символы
     */
    private void skipWhitespace() {
        while (position < input.length() && Character.isWhitespace(input.charAt(position))) {
            if (input.charAt(position) == '\n') {
                line++;
                column = 1;
            } else {
                column++;
            }
            position++;
        }
    }
}