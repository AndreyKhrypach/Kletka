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

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Кодек тела партии (формат 1.1, «структурный SAN»): 2 байта на полуход.
 * <p>
 * moves_blob: [u8 version=1] + записи по 2 байта (+1 байт при уточнении):
 * <pre>
 *   15..13 piece: 0=P 1=N 2=B 3=R 4=Q 5=K 6=O-O 7=O-O-O
 *   12..10 promotion: 0=нет 1=N 2=B 3=R 4=Q
 *   9      capture (x)
 *   8      check (+)
 *   7      mate (#)
 *   6..4   to-file (0..7)
 *   3..1   to-rank (0..7)
 *   0      есть байт уточнения: bit7 hasFile, bit6 hasRank, 5..3 file, 2..0 rank
 * </pre>
 * notes_blob: [u8 version=1] + записи {varint ply, u8 kind, varint len, UTF-8}.
 * Номера ходов и результат не хранятся — восстанавливаются (результат из Games.result).
 */
public final class KbfMovesCodec {

    public static final int VERSION = 1;

    private static final int KIND_COMMENT = 1;
    private static final int KIND_NAG = 2;
    private static final int KIND_VARIATION = 3;
    private static final int KIND_GLUE = 4;
    private static final int KIND_RAW = 5;

    private static final int P_PAWN = 0;
    private static final int P_KNIGHT = 1;
    private static final int P_BISHOP = 2;
    private static final int P_ROOK = 3;
    private static final int P_QUEEN = 4;
    private static final int P_KING = 5;
    private static final int P_CASTLE_SHORT = 6;
    private static final int P_CASTLE_LONG = 7;

    private static final String[] PIECE_LETTER = {"", "N", "B", "R", "Q", "K"};
    private static final String[] PROMO_LETTER = {"", "N", "B", "R", "Q"};

    private KbfMovesCodec() {
    }

    public record Encoded(byte[] moves, byte[] notes, int moveCount) {
    }

    private record Note(int ply, int kind, String text) {
    }

    private record Move(int piece, int promo, boolean capture, boolean check, boolean mate,
                        int toFile, int toRank, int disambFile, int disambRank) {
    }

    private record Parsed(Move move, String suffix) {
    }

    // ========== ENCODE ==========

    public static Encoded encode(String body) {
        if (body == null || body.isBlank()) {
            return new Encoded(new byte[]{VERSION}, null, 0);
        }

        ByteArrayOutputStream moves = new ByteArrayOutputStream(256);
        moves.write(VERSION);
        List<Note> notes = new ArrayList<>();
        int ply = 0;

        String text = body.replace("\r\n", "\n").replace('\r', '\n');
        int n = text.length();
        int i = 0;

        while (i < n) {
            char c = text.charAt(i);

            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (c == '{') {
                int end = text.indexOf('}', i);
                end = (end < 0) ? n : end + 1;
                notes.add(new Note(ply, KIND_COMMENT, text.substring(i, end)));
                i = end;
                continue;
            }
            if (c == ';') {
                int end = text.indexOf('\n', i);
                end = (end < 0) ? n : end;
                notes.add(new Note(ply, KIND_COMMENT, text.substring(i, end)));
                i = end;
                continue;
            }
            if (c == '(') {
                int end = matchingParen(text, i);
                notes.add(new Note(ply, KIND_VARIATION, text.substring(i, end)));
                i = end;
                continue;
            }
            if (c == ')') {
                notes.add(new Note(ply, KIND_RAW, ")"));
                i++;
                continue;
            }

            int start = i;
            while (i < n) {
                char ch = text.charAt(i);
                if (Character.isWhitespace(ch) || ch == '{' || ch == '(' || ch == ')' || ch == ';') break;
                i++;
            }
            String token = text.substring(start, i);
            if (token.isEmpty()) continue;

            // «1.e4», «2...Nf3» — отрезаем префикс номера хода на уровне токена
            token = stripMoveNumberPrefix(token);
            if (token.isEmpty()) continue;

            if (isMoveNumber(token) || isResultToken(token)) continue;

            if (token.charAt(0) == '$') {
                notes.add(new Note(ply, KIND_NAG, token));
                continue;
            }

            Parsed parsed = parseToken(token);
            if (parsed == null) {
                notes.add(new Note(ply, KIND_RAW, token));
                continue;
            }

            writeMove(moves, parsed.move());
            ply++;
            if (!parsed.suffix().isEmpty()) {
                notes.add(new Note(ply, KIND_GLUE, parsed.suffix()));
            }
        }

        return new Encoded(moves.toByteArray(), notes.isEmpty() ? null : encodeNotes(notes), ply);
    }

    // ========== DECODE ==========

    /**
     * @param startsWithBlack позиция из FEN, где ход чёрных (первый токен — «1...»)
     */
    public static String decode(byte[] movesBlob, byte[] notesBlob, int resultCode, boolean startsWithBlack) {
        List<String> sans = decodeMoves(movesBlob);
        List<Note> notes = decodeNotes(notesBlob);

        StringBuilder sb = new StringBuilder(32 + sans.size() * 5);
        int ni = 0;

        for (int ply = 0; ply <= sans.size(); ply++) {
            while (ni < notes.size() && notes.get(ni).ply() <= ply) {
                Note note = notes.get(ni++);
                appendToken(sb, note.text(), note.kind() == KIND_GLUE);
            }
            if (ply == sans.size()) break;

            boolean whiteMove = startsWithBlack ? (ply % 2 == 1) : (ply % 2 == 0);
            int number = (ply + (startsWithBlack ? 1 : 0)) / 2 + 1;
            if (whiteMove) {
                appendToken(sb, number + ".", false);
            } else if (ply == 0) {
                appendToken(sb, number + "...", false);
            }
            appendToken(sb, sans.get(ply), false);
        }

        appendToken(sb, KbfFormat.decodeResult(resultCode), false);
        return sb.toString();
    }

    public static List<String> decodeMoves(byte[] movesBlob) {
        List<String> sans = new ArrayList<>();
        if (movesBlob == null || movesBlob.length == 0) return sans;

        int version = movesBlob[0] & 0xFF;
        if (version != VERSION) {
            throw new IllegalArgumentException("Неизвестная версия кодека ходов KBF: " + version);
        }

        int pos = 1;
        while (pos + 1 < movesBlob.length) {
            int h = (movesBlob[pos] & 0xFF) | ((movesBlob[pos + 1] & 0xFF) << 8);
            pos += 2;

            int disamb = -1;
            if ((h & 1) != 0) {
                if (pos >= movesBlob.length) break;
                disamb = movesBlob[pos++] & 0xFF;
            }
            sans.add(sanOf(h, disamb));
        }
        return sans;
    }

    // ========== ЗАПИСЬ/ЧТЕНИЕ ХОДА ==========

    private static void writeMove(ByteArrayOutputStream out, Move m) {
        boolean hasDisamb = m.disambFile() >= 0 || m.disambRank() >= 0;
        int h = (m.piece() << 13)
                | (m.promo() << 10)
                | (m.capture() ? 1 << 9 : 0)
                | (m.check() ? 1 << 8 : 0)
                | (m.mate() ? 1 << 7 : 0)
                | (m.toFile() << 4)
                | (m.toRank() << 1)
                | (hasDisamb ? 1 : 0);
        out.write(h & 0xFF);
        out.write((h >> 8) & 0xFF);

        if (hasDisamb) {
            int d = 0;
            if (m.disambFile() >= 0) d |= 0x80 | (m.disambFile() << 3);
            if (m.disambRank() >= 0) d |= 0x40 | m.disambRank();
            out.write(d);
        }
    }

    private static String sanOf(int h, int d) {
        int piece = (h >> 13) & 7;
        int promo = (h >> 10) & 7;
        boolean capture = ((h >> 9) & 1) != 0;
        boolean check = ((h >> 8) & 1) != 0;
        boolean mate = ((h >> 7) & 1) != 0;
        int toFile = (h >> 4) & 7;
        int toRank = (h >> 1) & 7;

        StringBuilder sb = new StringBuilder(8);
        if (piece == P_CASTLE_SHORT) {
            sb.append("O-O");
        } else if (piece == P_CASTLE_LONG) {
            sb.append("O-O-O");
        } else {
            sb.append(PIECE_LETTER[piece]);
            if (d >= 0) {
                if (((d >> 7) & 1) != 0) sb.append((char) ('a' + ((d >> 3) & 7)));
                if (((d >> 6) & 1) != 0) sb.append((char) ('1' + (d & 7)));
            }
            if (capture) sb.append('x');
            sb.append((char) ('a' + toFile)).append((char) ('1' + toRank));
            if (promo != 0) sb.append('=').append(PROMO_LETTER[promo]);
        }
        if (mate) sb.append('#');
        else if (check) sb.append('+');
        return sb.toString();
    }

    // ========== РАЗБОР SAN ==========

    private static Parsed parseToken(String token) {
        int end = token.length();
        boolean check = false;
        boolean mate = false;
        StringBuilder suffix = new StringBuilder();

        while (end > 0) {
            char c = token.charAt(end - 1);
            if (c == '#') {
                mate = true;
                end--;
            } else if (c == '+') {
                check = true;
                end--;
            } else if (c == '!') {
                suffix.insert(0, '!');
                end--;
            } else if (c == '?') {
                suffix.insert(0, '?');
                end--;
            } else {
                break;
            }
        }
        if (end == 0) return null;

        Move move = parseSan(token.substring(0, end), check, mate);
        return move == null ? null : new Parsed(move, suffix.toString());
    }

    private static Move parseSan(String san, boolean check, boolean mate) {
        if (san.equals("O-O") || san.equals("0-0")) {
            return new Move(P_CASTLE_SHORT, 0, false, check, mate, 0, 0, -1, -1);
        }
        if (san.equals("O-O-O") || san.equals("0-0-0")) {
            return new Move(P_CASTLE_LONG, 0, false, check, mate, 0, 0, -1, -1);
        }

        int piece = P_PAWN;
        int i = 0;
        int pieceIdx = pieceIndex(san.charAt(0));
        if (pieceIdx >= 0) {
            piece = pieceIdx;
            i = 1;
        }

        int promo = 0;
        int eq = san.indexOf('=');
        if (eq >= 0) {
            if (eq + 1 >= san.length()) return null;
            promo = promoIndex(san.charAt(eq + 1));
            if (promo <= 0) return null;
            san = san.substring(0, eq);
        } else if (piece == P_PAWN && san.length() >= 3) {
            int p = promoIndex(san.charAt(san.length() - 1));
            if (p > 0) {
                promo = p;
                san = san.substring(0, san.length() - 1);
            }
        }

        String rest = san.substring(i);
        boolean capture = false;
        int x = rest.indexOf('x');
        if (x >= 0) {
            capture = true;
            rest = rest.substring(0, x) + rest.substring(x + 1);
        }
        if (rest.length() < 2) return null;

        char fileChar = rest.charAt(rest.length() - 2);
        char rankChar = rest.charAt(rest.length() - 1);
        if (fileChar < 'a' || fileChar > 'h' || rankChar < '1' || rankChar > '8') return null;

        int toFile = fileChar - 'a';
        int toRank = rankChar - '1';

        int disambFile = -1;
        int disambRank = -1;
        String dis = rest.substring(0, rest.length() - 2);
        if (dis.length() == 1) {
            char c = dis.charAt(0);
            if (c >= 'a' && c <= 'h') disambFile = c - 'a';
            else if (c >= '1' && c <= '8') disambRank = c - '1';
            else return null;
        } else if (dis.length() == 2) {
            char f = dis.charAt(0);
            char r = dis.charAt(1);
            if (f < 'a' || f > 'h' || r < '1' || r > '8') return null;
            disambFile = f - 'a';
            disambRank = r - '1';
        } else if (!dis.isEmpty()) {
            return null;
        }

        return new Move(piece, promo, capture, check, mate, toFile, toRank, disambFile, disambRank);
    }

    private static int pieceIndex(char c) {
        return switch (c) {
            case 'N' -> P_KNIGHT;
            case 'B' -> P_BISHOP;
            case 'R' -> P_ROOK;
            case 'Q' -> P_QUEEN;
            case 'K' -> P_KING;
            default -> -1;
        };
    }

    private static int promoIndex(char c) {
        return switch (c) {
            case 'N' -> 1;
            case 'B' -> 2;
            case 'R' -> 3;
            case 'Q' -> 4;
            default -> 0;
        };
    }

    // ========== ЗАМЕТКИ ==========

    private static byte[] encodeNotes(List<Note> notes) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(64);
        out.write(VERSION);
        for (Note note : notes) {
            writeVarInt(out, note.ply());
            out.write(note.kind());
            byte[] text = note.text().getBytes(StandardCharsets.UTF_8);
            writeVarInt(out, text.length);
            out.writeBytes(text);
        }
        return out.toByteArray();
    }

    private static List<Note> decodeNotes(byte[] blob) {
        List<Note> notes = new ArrayList<>();
        if (blob == null || blob.length == 0) return notes;

        int version = blob[0] & 0xFF;
        if (version != VERSION) {
            throw new IllegalArgumentException("Неизвестная версия кодека заметок KBF: " + version);
        }

        int[] pos = {1};
        while (pos[0] < blob.length) {
            int ply = readVarInt(blob, pos);
            if (pos[0] >= blob.length) break;
            int kind = blob[pos[0]++] & 0xFF;
            int len = readVarInt(blob, pos);
            if (len < 0 || pos[0] + len > blob.length) break;
            notes.add(new Note(ply, kind, new String(blob, pos[0], len, StandardCharsets.UTF_8)));
            pos[0] += len;
        }
        return notes;
    }

    // ========== СЛУЖЕБНОЕ ==========

    /**
     * «1.e4» → «e4», «2...Nf3» → «Nf3», «12.» → «».
     * «1-0», «1/2-1/2», «0-0» возвращаются без изменений.
     */
    private static String stripMoveNumberPrefix(String token) {
        int i = 0;
        int n = token.length();
        while (i < n && token.charAt(i) >= '0' && token.charAt(i) <= '9') i++;
        int dots = 0;
        while (i < n && token.charAt(i) == '.') {
            i++;
            dots++;
        }
        if (i == 0 || dots == 0) return token;
        if (i < n && (token.charAt(i) == '-' || token.charAt(i) == '/')) return token;
        return token.substring(i);
    }

    private static int matchingParen(String text, int open) {
        int depth = 0;
        for (int i = open; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{') {
                int end = text.indexOf('}', i);
                if (end < 0) return text.length();
                i = end;
                continue;
            }
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) return i + 1;
            }
        }
        return text.length();
    }

    private static boolean isMoveNumber(String token) {
        boolean hasDot = false;
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            if (c == '.') {
                hasDot = true;
                continue;
            }
            if (c < '0' || c > '9') return false;
        }
        return hasDot;
    }

    private static boolean isResultToken(String token) {
        return switch (token) {
            case "1-0", "0-1", "1/2-1/2", "½-½", "1/2", "*" -> true;
            default -> false;
        };
    }

    private static void appendToken(StringBuilder sb, String token, boolean glue) {
        if (token == null || token.isEmpty()) return;
        if (!glue && sb.length() > 0) sb.append(' ');
        sb.append(token);
    }

    private static void writeVarInt(ByteArrayOutputStream out, int value) {
        int v = value;
        while ((v & ~0x7F) != 0) {
            out.write((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        out.write(v);
    }

    private static int readVarInt(byte[] buf, int[] pos) {
        int result = 0;
        int shift = 0;
        while (pos[0] < buf.length) {
            int b = buf[pos[0]++] & 0xFF;
            result |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return result;
            shift += 7;
            if (shift > 28) return -1;
        }
        return -1;
    }
}