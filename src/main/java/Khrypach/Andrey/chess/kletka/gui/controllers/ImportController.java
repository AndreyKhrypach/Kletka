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

package Khrypach.Andrey.chess.kletka.gui.controllers;

import Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageManager;
import Khrypach.Andrey.chess.kletka.gui.settings.AppPreferences;
import Khrypach.Andrey.chess.kletka.kbf.KbfFormat;
import Khrypach.Andrey.chess.kletka.kbf.KletkaVersion;
import Khrypach.Andrey.chess.kletka.kbf.PgnToKbfImporter;
import Khrypach.Andrey.chess.kletka.pgn.index.ui.ProgressDialog;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Импорт PGN → .kbf из меню и по авто-порогу (фоновый поток, прогресс, отмена). */
public class ImportController {

    private static final Logger log = LoggerFactory.getLogger(ImportController.class);
    private final LanguageManager lang = LanguageManager.getInstance();

    private final Stage ownerStage;
    private final Consumer<Path> openSource;

    public ImportController(Stage ownerStage, Consumer<Path> openSource) {
        this.ownerStage = ownerStage;
        this.openSource = openSource;
    }

    // ========== МЕНЮ «БАЗА → ИМПОРТ PGN В БАЗУ…» ==========

    public void importFromMenu() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(lang.get(LanguageKeys.IMPORT_DIALOG_TITLE));
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(lang.get(LanguageKeys.FILE_FILTER_PGN), "*.pgn"));

        String lastDir = AppPreferences.getLastOpenDirectory();
        File dir = findDirectory(lastDir);
        if (dir == null) {
            Path bases = AppPreferences.getBasesDirectory();
            if (bases != null && Files.isDirectory(bases)) dir = bases.toFile();
        }
        if (dir != null) chooser.setInitialDirectory(dir);

        File pgn = chooser.showOpenDialog(ownerStage);
        if (pgn == null) return;

        AppPreferences.saveLastOpenDirectory(pgn.getParent());
        convertOrRefuse(pgn.toPath());
    }

    /** Авто-порог: файл выбран при открытии — .kbf рядом с .pgn, затем открыть. */
    public void importLargePgn(Path pgnPath) {
        convertOrRefuse(pgnPath);
    }

    /** Целевой файл — ровно `<base>.kbf` рядом с .pgn (без (1), (2): конфликт решает пользователь). */
    private static Path kbfTarget(Path pgnPath) {
        return pgnPath.resolveSibling(baseName(pgnPath) + KbfFormat.EXTENSION);
    }

    /** Если рядом уже лежит `<base>.kbf` — отказ с показом пути; иначе запуск конвертации. */
    private void convertOrRefuse(Path pgnPath) {
        Path target = kbfTarget(pgnPath);

        if (Files.exists(target)) {
            UiFeedback.error(lang.get(LanguageKeys.IMPORT_EXISTS_TITLE),
                    String.format(lang.get(LanguageKeys.IMPORT_EXISTS),
                            target.toAbsolutePath().toString()));
            return;
        }
        importInBackground(pgnPath, target, true);
    }

    // ========== ИМПОРТ В ФОНЕ ==========

    private void importInBackground(Path pgnPath, Path targetKbf, boolean askToOpen) {
        final Path part = targetKbf.resolveSibling(targetKbf.getFileName() + ".part");

        ProgressDialog dialog = new ProgressDialog(
                lang.get(LanguageKeys.IMPORT_PROGRESS_TITLE),
                lang.get(LanguageKeys.IMPORT_PROGRESS_STARTING));
        AtomicBoolean cancelled = new AtomicBoolean(false);
        dialog.setOnCancel(() -> cancelled.set(true));
        dialog.show();

        PgnToKbfImporter.Listener listener = new PgnToKbfImporter.Listener() {
            private long indexesStart = -1;
            private int indexesDone = -1;

            @Override
            public void onProgress(PgnToKbfImporter.Progress p) {
                if (p.phase() != null) {
                    // индексы: пошаговый прогресс (12 шагов) + ETA по среднему времени на индекс
                    if ("indexes".equals(p.phase()) && p.steps() > 0) {
                        long now = System.currentTimeMillis();
                        if (indexesStart < 0) indexesStart = now;
                        indexesDone = Math.max(indexesDone, p.step());

                        String detail = "";
                        if (indexesDone > 0) {
                            long perIndex = (now - indexesStart) / indexesDone;
                            long remain = perIndex * (p.steps() - indexesDone);
                            detail = String.format(lang.get(LanguageKeys.IMPORT_PHASE_INDEXES_ETA),
                                    remain / 60_000, (remain / 1000) % 60);
                        }
                        dialog.updateProgress((double) Math.max(indexesDone, 0) / p.steps(),
                                String.format(lang.get(LanguageKeys.IMPORT_PHASE_INDEXES_ITEM),
                                        p.step() + 1, p.steps(), p.stepName()),
                                detail);
                        return;
                    }

                    String text = switch (p.phase()) {
                        case "indexes" -> lang.get(LanguageKeys.IMPORT_PHASE_INDEXES);
                        case "analyze" -> lang.get(LanguageKeys.IMPORT_PHASE_ANALYZE);
                        case "vacuum" -> lang.get(LanguageKeys.IMPORT_PHASE_VACUUM);
                        default -> lang.get(LanguageKeys.IMPORT_PROGRESS_STARTING);
                    };
                    dialog.updateProgress(-1, text, "");
                    return;
                }

                long eta = p.etaSeconds();
                String etaText = (eta < 0) ? "?" : (eta / 60) + ":" + String.format("%02d", eta % 60);

                dialog.updateProgress(p.percent() / 100.0,
                        String.format(lang.get(LanguageKeys.IMPORT_PROGRESS_STATUS), p.games(), p.skipped()),
                        String.format(lang.get(LanguageKeys.IMPORT_PROGRESS_DETAIL),
                                Math.max(p.percent(), 0), p.gamesPerSecond(), etaText));
            }

            @Override
            public boolean isCancelled() {
                return cancelled.get();
            }
        };

        new Thread(() -> {
            PgnToKbfImporter.Result result = null;
            try {
                result = PgnToKbfImporter.importFile(
                        pgnPath, part,
                        PgnToKbfImporter.Options.defaults(
                                KletkaVersion.appVersion(), baseName(pgnPath)),
                        listener);

                dialog.close();

                if (result.cancelled()) {
                    Platform.runLater(() -> UiFeedback.notification(lang.get(LanguageKeys.IMPORT_CANCELLED)));
                    return;
                }

                Files.move(part, targetKbf, StandardCopyOption.REPLACE_EXISTING);
                final long kbfBytes = Files.size(targetKbf);

                final PgnToKbfImporter.Result done = result;
                Platform.runLater(() -> {
                    UiFeedback.info(lang.get(LanguageKeys.IMPORT_SUCCESS_TITLE),
                            String.format(lang.get(LanguageKeys.IMPORT_SUCCESS),
                                    done.imported(), done.skipped(),
                                    targetKbf.toAbsolutePath(),
                                    kbfBytes / (1024.0 * 1024.0),
                                    done.elapsedMs() / 1000.0));
                    if (askToOpen) {
                        askToOpen(targetKbf);
                    }
                });

            } catch (Exception e) {
                log.error("Импорт PGN не удался: {}", pgnPath, e);
                dialog.close();
                try {
                    Files.deleteIfExists(part);
                } catch (IOException ignored) {
                }
                Platform.runLater(() -> UiFeedback.error(
                        lang.get(LanguageKeys.IMPORT_ERROR_TITLE),
                        String.format(lang.get(LanguageKeys.IMPORT_ERROR), e.getMessage())));
            }
        }, "pgn-import").start();
    }

    private void askToOpen(Path kbf) {
        Alert ask = new Alert(Alert.AlertType.CONFIRMATION);
        ask.setTitle(lang.get(LanguageKeys.IMPORT_OPEN_AFTER_TITLE));
        ask.setHeaderText(null);
        ask.setContentText(String.format(lang.get(LanguageKeys.IMPORT_OPEN_AFTER),
                kbf.getFileName().toString()));

        ButtonType yes = new ButtonType(lang.get(LanguageKeys.CONFIRM_YES), ButtonBar.ButtonData.YES);
        ButtonType no = new ButtonType(lang.get(LanguageKeys.CONFIRM_NO), ButtonBar.ButtonData.NO);
        ask.getButtonTypes().setAll(yes, no);

        ask.showAndWait().ifPresent(r -> {
            if (r == yes && openSource != null) {
                openSource.accept(kbf);
            }
        });
    }

    private static File findDirectory(String path) {
        if (path == null || path.isEmpty()) return null;
        File dir = new File(path);
        return (dir.exists() && dir.isDirectory()) ? dir : null;
    }

    private static String baseName(Path pgnPath) {
        String name = pgnPath.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }
}
