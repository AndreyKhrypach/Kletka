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
import Khrypach.Andrey.chess.kletka.kbf.KbaArchive;
import Khrypach.Andrey.chess.kletka.kbf.KbfFormat;
import Khrypach.Andrey.chess.kletka.pgn.index.ui.ProgressDialog;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** «База → Открыть KletkaGigaBase / Сжать базу данных… / Распаковать базу…». */
public class CompressController {

    private static final Logger log = LoggerFactory.getLogger(CompressController.class);
    private static final String GIGABASE_PREFIX = "kletkagigabase";

    private final LanguageManager lang = LanguageManager.getInstance();
    private final Stage ownerStage;
    private final Consumer<Path> openSource;

    public CompressController(Stage ownerStage, Consumer<Path> openSource) {
        this.ownerStage = ownerStage;
        this.openSource = openSource;
    }

    // ========== ОТКРЫТЬ KLETKAGIGABASE ==========

    public void openGigabase() {
        Path base = resolveGigabaseFile();

        if (base == null) {
            // не нашли — предлагаем сразу указать папку (без похода в настройки)
            if (!askGigabaseFolder()) return;

            base = resolveGigabaseFile();
            if (base == null) {
                UiFeedback.info(lang.get(LanguageKeys.GIGABASE_NOT_FOUND_TITLE),
                        String.format(lang.get(LanguageKeys.GIGABASE_NOT_FOUND),
                                AppPreferences.getGigabaseDirectory().toAbsolutePath().toString()));
                return;
            }
        }

        // запоминаем конкретный файл — при следующем запуске откроем именно его
        AppPreferences.saveGigabaseFile(base.toAbsolutePath().toString());

        if (openSource != null) {
            openSource.accept(base);
        }
    }

    /** Предлагает выбрать папку с базой; при выборе сохраняет её и сбрасывает запомненный файл. */
    private boolean askGigabaseFolder() {
        Alert ask = new Alert(Alert.AlertType.CONFIRMATION);
        ask.setTitle(lang.get(LanguageKeys.GIGABASE_NOT_FOUND_TITLE));
        ask.setHeaderText(String.format(lang.get(LanguageKeys.GIGABASE_NOT_FOUND),
                AppPreferences.getGigabaseDirectory().toAbsolutePath().toString()));
        ask.setContentText(lang.get(LanguageKeys.GIGABASE_CHOOSE_FOLDER));

        ButtonType choose = new ButtonType(lang.get(LanguageKeys.GIGABASE_CHOOSE_BUTTON),
                ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType(lang.get(LanguageKeys.CONFIRM_NO),
                ButtonBar.ButtonData.CANCEL_CLOSE);
        ask.getButtonTypes().setAll(choose, cancel);

        if (ask.showAndWait().orElse(cancel) != choose) return false;

        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle(lang.get(LanguageKeys.PREFERENCES_SELECT_GIGABASE_DIR));

        Path current = AppPreferences.getGigabaseDirectory();
        if (Files.isDirectory(current)) {
            chooser.setInitialDirectory(current.toFile());
        }

        File dir = chooser.showDialog(ownerStage);
        if (dir == null) return false;

        AppPreferences.saveGigabaseDirectory(dir.getAbsolutePath());
        AppPreferences.saveGigabaseFile(null);      // ищем в новой папке, а не старый файл
        return true;
    }

    /** Запомненный файл → иначе самый свежий KletkaGigaBase*.kbf (или любой .kbf) в папке. */
    private Path resolveGigabaseFile() {
        String saved = AppPreferences.getGigabaseFile();
        if (saved != null && !saved.isBlank()) {
            Path p = Path.of(saved);
            if (Files.isRegularFile(p)) return p;
        }
        return findNewestBase(AppPreferences.getGigabaseDirectory());
    }

    private static Path findNewestBase(Path dir) {
        if (dir == null || !Files.isDirectory(dir)) return null;

        Path byPrefix = newestKbf(dir, true);
        return byPrefix != null ? byPrefix : newestKbf(dir, false);
    }

    private static Path newestKbf(Path dir, boolean prefixOnly) {
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)
                            .endsWith(KbfFormat.EXTENSION))
                    .filter(p -> !prefixOnly
                            || p.getFileName().toString().toLowerCase(Locale.ROOT).startsWith(GIGABASE_PREFIX))
                    .max(Comparator.comparingLong(CompressController::lastModified))
                    .orElse(null);
        } catch (IOException e) {
            log.debug("Не удалось прочитать папку Gigabase: {}", e.getMessage());
            return null;
        }
    }

    private static long lastModified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }

    // ========== СЖАТИЕ .kbf → .kba ==========

    public void compressFromMenu() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(lang.get(LanguageKeys.COMPRESS_DIALOG_TITLE));
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(lang.get(LanguageKeys.FILE_FILTER_KBF), "*.kbf"));

        File dir = initialDirectory();
        if (dir != null) chooser.setInitialDirectory(dir);

        File kbfFile = chooser.showOpenDialog(ownerStage);
        if (kbfFile == null) return;

        Path kbf = kbfFile.toPath();
        Path kba = kbf.resolveSibling(stripExt(kbf.getFileName().toString()) + ".kba");

        if (Files.exists(kba) && !confirmOverwrite(kba)) return;

        long size;
        try {
            size = Files.size(kbf);
        } catch (IOException e) {
            UiFeedback.error(lang.get(LanguageKeys.COMPRESS_ERROR_TITLE), e.getMessage());
            return;
        }

        Integer level = askLevel(size);
        if (level == null) return;

        compress(kbf, kba, level);
    }

    /** Выбор уровня zstd: 19 (быстро) / 22 + long=27 (максимум). */
    private Integer askLevel(long kbfSize) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(lang.get(LanguageKeys.COMPRESS_LEVEL_TITLE));
        dialog.setHeaderText(String.format(lang.get(LanguageKeys.COMPRESS_LEVEL_HEADER),
                formatSize(kbfSize)));

        ButtonType ok = new ButtonType(lang.get(LanguageKeys.COMPRESS_LEVEL_OK),
                ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ok, ButtonType.CANCEL);

        ComboBox<Integer> combo = new ComboBox<>();
        combo.getItems().addAll(19, 22);
        combo.setValue(kbfSize > 2L * 1024 * 1024 * 1024 ? 19 : 22);

        Label hint = new Label(lang.get(LanguageKeys.COMPRESS_LEVEL_HINT));
        hint.setWrapText(true);
        hint.setMaxWidth(420);

        VBox box = new VBox(10,
                new Label(lang.get(LanguageKeys.COMPRESS_LEVEL_LABEL)), combo, hint);
        box.setPadding(new Insets(16));
        dialog.getDialogPane().setContent(box);

        ButtonType result = dialog.showAndWait().orElse(null);
        return result == ok ? combo.getValue() : null;
    }

    private void compress(Path kbf, Path kba, int level) {
        final long kbfSize;
        try {
            kbfSize = Files.size(kbf);
        } catch (IOException e) {
            UiFeedback.error(lang.get(LanguageKeys.COMPRESS_ERROR_TITLE), e.getMessage());
            return;
        }

        long free = kbf.toFile().getFreeSpace();
        long need = (long) (kbfSize * 1.5);            // VACUUM-копия + архив
        if (free < need) {
            UiFeedback.error(lang.get(LanguageKeys.COMPRESS_NO_SPACE_TITLE),
                    String.format(lang.get(LanguageKeys.COMPRESS_NO_SPACE),
                            formatSize(need), formatSize(free)));
            return;
        }

        ProgressDialog dialog = new ProgressDialog(
                lang.get(LanguageKeys.COMPRESS_PROGRESS_TITLE),
                lang.get(LanguageKeys.COMPRESS_PHASE_VACUUM));
        AtomicBoolean cancelled = new AtomicBoolean(false);
        dialog.setOnCancel(() -> cancelled.set(true));
        dialog.show();

        KbaArchive.Listener listener = new KbaArchive.Listener() {
            @Override
            public void onProgress(KbaArchive.Progress p) {
                if ("vacuum".equals(p.phase())) {
                    dialog.updateProgress(-1, lang.get(LanguageKeys.COMPRESS_PHASE_VACUUM), "");
                    return;
                }
                dialog.updateProgress(p.percent() / 100.0,
                        String.format(lang.get(LanguageKeys.COMPRESS_PHASE_COMPRESS), level),
                        String.format(lang.get(LanguageKeys.COMPRESS_PROGRESS_STATUS),
                                Math.max(p.percent(), 0)));
            }

            @Override
            public boolean isCancelled() {
                return cancelled.get();
            }
        };

        new Thread(() -> {
            try {
                KbaArchive.PackResult r = KbaArchive.pack(kbf, kba, level, listener);
                dialog.close();

                if (r.cancelled()) {
                    Platform.runLater(() -> UiFeedback.notification(
                            lang.get(LanguageKeys.COMPRESS_CANCELLED)));
                    return;
                }

                Platform.runLater(() -> UiFeedback.info(lang.get(LanguageKeys.COMPRESS_SUCCESS_TITLE),
                        String.format(lang.get(LanguageKeys.COMPRESS_SUCCESS),
                                formatSize(r.kbaSize()), formatSize(r.kbfSize()),
                                formatSize(kbfSize),
                                (double) kbfSize / Math.max(1, r.kbaSize()),
                                r.parts(), kba.toAbsolutePath(),
                                r.elapsedMs() / 1000.0)));

            } catch (Exception e) {
                log.error("Сжатие базы не удалось: {}", kbf, e);
                dialog.close();
                Platform.runLater(() -> UiFeedback.error(
                        lang.get(LanguageKeys.COMPRESS_ERROR_TITLE),
                        String.format(lang.get(LanguageKeys.COMPRESS_ERROR), e.getMessage())));
            }
        }, "kba-pack").start();
    }

    // ========== РАСПАКОВКА .kba → .kbf ==========

    public void unpackFromMenu() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(lang.get(LanguageKeys.UNPACK_DIALOG_TITLE));
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(lang.get(LanguageKeys.FILE_FILTER_KBA),
                        "*.kba", "*.kba.*"));

        File dir = initialDirectory();
        if (dir != null) chooser.setInitialDirectory(dir);

        File kbaFile = chooser.showOpenDialog(ownerStage);
        if (kbaFile == null) return;
        unpackArchive(kbaFile.toPath());
    }

    /** Распаковка конкретного архива (из меню «Открыть…» или Ctrl+O). */
    public void unpackArchive(Path kbaFile) {
        Path kba = KbaArchive.basePartPath(kbaFile);
        Path kbf = kba.resolveSibling(stripExt(kba.getFileName().toString()) + KbfFormat.EXTENSION);

        long need;
        try {
            need = (long) (KbaArchive.uncompressedSize(kba) * 1.1);
        } catch (IOException e) {
            UiFeedback.error(lang.get(LanguageKeys.UNPACK_ERROR_TITLE), e.getMessage());
            return;
        }

        long free = kba.toFile().getFreeSpace();
        if (free < need) {
            UiFeedback.error(lang.get(LanguageKeys.COMPRESS_NO_SPACE_TITLE),
                    String.format(lang.get(LanguageKeys.COMPRESS_NO_SPACE),
                            formatSize(need), formatSize(free)));
            return;
        }

        if (Files.exists(kbf) && !confirmOverwrite(kbf)) return;

        unpack(kba, kbf);
    }

    private void unpack(Path kba, Path kbf) {
        ProgressDialog dialog = new ProgressDialog(
                lang.get(LanguageKeys.UNPACK_PROGRESS_TITLE),
                lang.get(LanguageKeys.UNPACK_PHASE_UNPACK));
        AtomicBoolean cancelled = new AtomicBoolean(false);
        dialog.setOnCancel(() -> cancelled.set(true));
        dialog.show();

        KbaArchive.Listener listener = new KbaArchive.Listener() {
            @Override
            public void onProgress(KbaArchive.Progress p) {
                dialog.updateProgress(p.percent() / 100.0,
                        lang.get(LanguageKeys.UNPACK_PHASE_UNPACK),
                        String.format(lang.get(LanguageKeys.UNPACK_PROGRESS_STATUS),
                                Math.max(p.percent(), 0)));
            }

            @Override
            public boolean isCancelled() {
                return cancelled.get();
            }
        };

        new Thread(() -> {
            try {
                KbaArchive.UnpackResult r = KbaArchive.unpack(kba, kbf, listener);
                dialog.close();

                if (r.cancelled()) {
                    Platform.runLater(() -> UiFeedback.notification(
                            lang.get(LanguageKeys.UNPACK_CANCELLED)));
                    return;
                }

                Platform.runLater(() -> {
                    UiFeedback.info(lang.get(LanguageKeys.UNPACK_SUCCESS_TITLE),
                            String.format(lang.get(LanguageKeys.UNPACK_SUCCESS),
                                    formatSize(r.kbfSize()), kbf.toAbsolutePath().toString(),
                                    r.elapsedMs() / 1000.0));
                    askToOpen(kbf);
                });

            } catch (Exception e) {
                log.error("Распаковка базы не удалась: {}", kba, e);
                dialog.close();
                Platform.runLater(() -> UiFeedback.error(
                        lang.get(LanguageKeys.UNPACK_ERROR_TITLE),
                        String.format(lang.get(LanguageKeys.UNPACK_ERROR), e.getMessage())));
            }
        }, "kba-unpack").start();
    }

    private void askToOpen(Path kbf) {
        Alert ask = new Alert(Alert.AlertType.CONFIRMATION);
        ask.setTitle(lang.get(LanguageKeys.UNPACK_OPEN_AFTER_TITLE));
        ask.setHeaderText(null);
        ask.setContentText(String.format(lang.get(LanguageKeys.UNPACK_OPEN_AFTER),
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

    private boolean confirmOverwrite(Path target) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(lang.get(LanguageKeys.COMPRESS_OVERWRITE_HEADER));
        alert.setHeaderText(lang.get(LanguageKeys.COMPRESS_OVERWRITE_HEADER));
        alert.setContentText(String.format(lang.get(LanguageKeys.COMPRESS_OVERWRITE_CONTENT),
                target.getFileName().toString()));

        ButtonType yes = new ButtonType(lang.get(LanguageKeys.CONFIRM_YES), ButtonBar.ButtonData.YES);
        ButtonType no = new ButtonType(lang.get(LanguageKeys.CONFIRM_NO), ButtonBar.ButtonData.NO);
        alert.getButtonTypes().setAll(yes, no);

        return alert.showAndWait().orElse(no) == yes;
    }

    private File initialDirectory() {
        Path dir = AppPreferences.getGigabaseDirectory();
        if (dir != null && Files.isDirectory(dir)) return dir.toFile();

        String last = AppPreferences.getLastOpenDirectory();
        if (last != null && !last.isEmpty()) {
            File f = new File(last);
            if (f.exists() && f.isDirectory()) return f;
        }
        return null;
    }

    private static String stripExt(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    static String formatSize(long size) {
        if (size < 1024) return size + " B";
        if (size < 1024L * 1024) return String.format("%.1f KB", size / 1024.0);
        if (size < 1024L * 1024 * 1024) return String.format("%.1f MB", size / (1024.0 * 1024.0));
        return String.format("%.2f GB", size / (1024.0 * 1024.0 * 1024.0));
    }
}