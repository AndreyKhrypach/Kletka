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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Headless-режим: Kletka --import <file.pgn> (без JavaFX). */
public final class ImportCli {

    private ImportCli() {
    }

    /** @return exit code, либо null если это не CLI-режим (запускаем GUI) */
    public static Integer tryRun(String[] args) {
        if (args == null || args.length == 0) return null;
        return switch (args[0]) {
            case "--import", "--convert" -> importCommand(args);
            case "--pack" -> packCommand(args);
            case "--unpack" -> unpackCommand(args);
            default -> null;
        };
    }

    private static Integer importCommand(String[] args) {
        if (args.length < 2) {
            System.err.println("Использование: Kletka --import <file.pgn>");
            return 2;
        }
        Path pgn = Path.of(args[1]).toAbsolutePath();
        Path target = pgn.resolveSibling(baseName(pgn) + KbfFormat.EXTENSION);
        Path part = target.resolveSibling(target.getFileName() + ".part");

        if (Files.exists(target)) {
            System.err.println("База уже существует: " + target);
            System.err.println("Переименуйте, удалите или переместите файл и повторите конвертацию.");
            return 1;
        }

        System.out.println("Импорт: " + pgn);
        System.out.println("Результат: " + target);

        try {
            PgnToKbfImporter.Result result = PgnToKbfImporter.importFile(
                    pgn, part,
                    PgnToKbfImporter.Options.defaults(KletkaVersion.appVersion(), baseName(pgn)),
                    new ConsoleProgress());

            if (result.cancelled()) {
                System.err.println("Импорт отменён");
                return 1;
            }

            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);

            System.out.printf("%nГотово: %d партий (пропущено %d), %.1f МБ, %.1f с%n",
                    result.imported(), result.skipped(),
                    result.bytes() / (1024.0 * 1024.0), result.elapsedMs() / 1000.0);
            return 0;

        } catch (IOException e) {
            System.err.println("Ошибка импорта: " + e.getMessage());
            try {
                Files.deleteIfExists(part);
            } catch (IOException ignored) {
            }
            return 1;
        }
    }

    private static Integer packCommand(String[] args) {
        if (args.length < 2) {
            System.err.println("Использование: Kletka --pack <file.kbf> [out.kba]");
            return 2;
        }
        Path kbf = Path.of(args[1]).toAbsolutePath();
        Path kba = (args.length >= 3)
                ? Path.of(args[2]).toAbsolutePath()
                : kbf.resolveSibling(baseName(kbf) + ".kba");

        try {
            KbaArchive.PackResult r = KbaArchive.pack(kbf, kba, KbaArchive.DEFAULT_LEVEL, archiveListener("Сжатие"));
            System.out.printf("%nГотово: %s — %.1f МБ из %.1f МБ (x%.2f), частей: %d, %.1f с%n",
                    kba.getFileName(),
                    r.kbaSize() / (1024.0 * 1024.0),
                    r.kbfSize() / (1024.0 * 1024.0),
                    (double) r.kbfSize() / Math.max(1, r.kbaSize()),
                    r.parts(),
                    r.elapsedMs() / 1000.0);
            return 0;
        } catch (IOException e) {
            System.err.println("Ошибка упаковки: " + e.getMessage());
            return 1;
        }
    }

    private static Integer unpackCommand(String[] args) {
        if (args.length < 2) {
            System.err.println("Использование: Kletka --unpack <file.kba> [out.kbf]");
            return 2;
        }
        Path kba = KbaArchive.basePartPath(Path.of(args[1]).toAbsolutePath());
        Path kbf = (args.length >= 3)
                ? Path.of(args[2]).toAbsolutePath()
                : kba.resolveSibling(baseName(kba) + KbfFormat.EXTENSION);

        try {
            KbaArchive.UnpackResult r = KbaArchive.unpack(kba, kbf, archiveListener("Распаковка"));
            System.out.printf("%nГотово: %s — %.1f МБ, %.1f с%n",
                    kbf.getFileName(), r.kbfSize() / (1024.0 * 1024.0), r.elapsedMs() / 1000.0);
            return 0;
        } catch (IOException e) {
            System.err.println("Ошибка распаковки: " + e.getMessage());
            return 1;
        }
    }

    private static KbaArchive.Listener archiveListener(String label) {
        return new KbaArchive.Listener() {
            private long last;

            @Override
            public void onProgress(KbaArchive.Progress p) {
                long now = System.currentTimeMillis();
                if (now - last < 500) return;
                last = now;
                System.out.printf("\r%s: %.1f%%   ", label, Math.max(p.percent(), 0));
            }

            @Override
            public boolean isCancelled() {
                return false;
            }
        };
    }

    /** <name>.kbf; при конфликте — <name>(1).kbf, <name>(2).kbf, ... */
    public static Path resolveTarget(Path pgnPath) {
        Path dir = pgnPath.toAbsolutePath().getParent();
        String base = baseName(pgnPath);
        Path candidate = dir.resolve(base + KbfFormat.EXTENSION);
        int n = 1;
        while (Files.exists(candidate) && n < 10_000) {
            candidate = dir.resolve(base + "(" + n + ")" + KbfFormat.EXTENSION);
            n++;
        }
        return candidate;
    }

    private static String baseName(Path pgnPath) {
        String name = pgnPath.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static final class ConsoleProgress implements PgnToKbfImporter.Listener {
        private long lastPrint;

        @Override
        public void onProgress(PgnToKbfImporter.Progress p) {
            long now = System.currentTimeMillis();
            if (now - lastPrint < 500) return;
            lastPrint = now;

            long eta = p.etaSeconds();
            System.out.printf("\r%d партий | %.1f%% | %.0f гр/с | ETA %s   ",
                    p.games(), Math.max(p.percent(), 0),
                    p.gamesPerSecond(),
                    eta < 0 ? "?" : (eta / 60) + " мин " + (eta % 60) + " с");
        }

        @Override
        public boolean isCancelled() {
            return false;
        }
    }
}
