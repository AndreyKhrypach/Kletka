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

package Khrypach.Andrey.chess.kletka.browser;

import Khrypach.Andrey.chess.kletka.browser.kbf.SqliteDataSource;
import Khrypach.Andrey.chess.kletka.browser.pgn.PgnFileDataSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;

/** Выбор реализации источника по расширению файла. */
public final class GameDataSourceFactory {

    public static final String EXT_PGN = ".pgn";
    public static final String EXT_KLT = ".klt";
    public static final String EXT_KBF = ".kbf";

    private GameDataSourceFactory() {
    }

    public static String extension(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(dot) : "";
    }

    public static boolean isSupported(Path path) {
        return switch (extension(path)) {
            case EXT_PGN, EXT_KLT, EXT_KBF -> true;
            default -> false;
        };
    }

    public static GameDataSource open(Path path) throws IOException {
        return switch (extension(path)) {
            case EXT_PGN -> new PgnFileDataSource(path);
            case EXT_KLT -> new PgnFileDataSource(toPgnPath(path));
            case EXT_KBF -> new SqliteDataSource(path);
            default -> throw new IllegalArgumentException(
                    "Unsupported file type: " + path.getFileName());
        };
    }

    /** .klt -> парный .pgn в той же папке. */
    public static Path toPgnPath(Path kltPath) {
        String name = kltPath.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        Path parent = kltPath.getParent();
        return parent == null ? Path.of(base + EXT_PGN) : parent.resolve(base + EXT_PGN);
    }
}
