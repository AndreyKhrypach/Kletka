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

import Khrypach.Andrey.chess.kletka.database.exception.PgnException;
import Khrypach.Andrey.chess.kletka.database.model.GameData;
import Khrypach.Andrey.chess.kletka.database.model.GameTree;
import Khrypach.Andrey.chess.kletka.database.parser.PgnParser;
import Khrypach.Andrey.chess.kletka.database.repository.FileSystemRepository;
import Khrypach.Andrey.chess.kletka.database.repository.GameRepository;
import Khrypach.Andrey.chess.kletka.database.service.PgnService;
import Khrypach.Andrey.chess.kletka.engine.UciEngineManager;
import Khrypach.Andrey.chess.kletka.gui.KletkaGui;
import Khrypach.Andrey.chess.kletka.gui.board.*;
import Khrypach.Andrey.chess.kletka.gui.book.*;
import Khrypach.Andrey.chess.kletka.gui.dialogs.EngineSetupDialog;
import Khrypach.Andrey.chess.kletka.gui.dialogs.PositionSetupDialog;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageManager;
import Khrypach.Andrey.chess.kletka.gui.logo.LogoGenerator;
import Khrypach.Andrey.chess.kletka.gui.menu.CustomMenuBarFactory;
import Khrypach.Andrey.chess.kletka.gui.dialogs.SaveGameDialog;
import Khrypach.Andrey.chess.kletka.gui.model.NavigationMode;
import Khrypach.Andrey.chess.kletka.gui.model.ParentNode;
import Khrypach.Andrey.chess.kletka.gui.model.RootNode;
import Khrypach.Andrey.chess.kletka.gui.model.Variation;
import Khrypach.Andrey.chess.kletka.gui.settings.AppPreferences;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnFileEditor;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnIndexManager;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnIndexingFacade;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.BinaryIndexReader;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.LazyPgnIndex;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.LightGameEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.clean.PgnCleanOperation;
import Khrypach.Andrey.chess.kletka.pgn.index.manager.PgnBrowserManager;
import Khrypach.Andrey.chess.kletka.pgn.index.model.GameIndexEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.model.IndexStatus;
import Khrypach.Andrey.chess.kletka.pgn.index.model.IndexingProgress;
import Khrypach.Andrey.chess.kletka.pgn.index.model.PgnIndex;
import Khrypach.Andrey.chess.kletka.pgn.index.ui.IndexingProgressDialog;
import Khrypach.Andrey.chess.kletka.pgn.index.ui.PgnFileBrowser;
import Khrypach.Andrey.chess.kletka.pgn.index.ui.ProgressDialog;
import Khrypach.Andrey.chess.kletka.pgn.index.util.HashUtils;
import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.move.Move;
import javafx.animation.Animation;
import javafx.application.HostServices;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.Button;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import javafx.util.Duration;
import lombok.Getter;
import lombok.Setter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys.*;

public class MainController {

    private static final Logger log = LoggerFactory.getLogger(MainController.class);
    private static final String DEFAULT_DATABASE_DIR = "chess_games";

    private final LanguageManager lang = LanguageManager.getInstance();

    @Getter
    private final UciEngineManager engineManager = UciEngineManager.getInstance();
    @Getter
    private final ChessBoardView boardView;
    private final Stage primaryStage;
    @Getter
    private final BoardSizeController sizeController;
    @Getter
    @Setter
    private CustomMenuBarFactory menuFactory;
    @Setter
    private NotationView notationView;

    private PgnService pgnService;

    private IndexingProgressDialog progressDialog;
    @Getter
    private int loadedGameHash;
    @Getter
    private int startBodyHash = 0;
    private int loadedFullHash = 0;
    /**
     * Флаг: пользователь расставил позицию через setupPosition(),
     * но ещё ни разу её не сохранял.
     * Сбрасывается после сохранения (в PGN или в БД) или после resetGame().
     * Используется, чтобы при уходе (новая партия, загрузка файла, закрытие)
     * предложить сохранить РАССТАНОВКУ, даже если ходов нет
     * (hasBodyChanges() в этом случае вернёт false).
     */
    private boolean isSetupPositionUnsaved = false;

    /**
     * Флаг: пользователь очистил комментарии, но ещё не сохранял.
     * Сбрасывается после сохранения (в PGN или БД) или после resetGame().
     * Нужен, т.к. calculateBodyHash может не увидеть изменений
     * (комментарии в {} и $N убираются при подсчёте хеша тела).
     */
    private boolean isCommentsClearedUnsaved = false;

    /** Инкремент при каждом запросе загрузки партии; защищает от применения устаревшего дерева. */
    private long gameLoadGeneration = 0;

    private javafx.animation.PauseTransition treeChangeDebounce;

    public MainController(ChessBoardView boardView, Stage primaryStage) {
        log.info("Initializing MainController");
        this.boardView = boardView;
        this.primaryStage = primaryStage;
        this.sizeController = new BoardSizeController(primaryStage, boardView::refreshBoard);

        PgnBrowserManager.getInstance().setOwnerStage(primaryStage);

        initPgnService();

        this.menuFactory = new CustomMenuBarFactory(this, primaryStage, sizeController);

        if (engineManager == null || !engineManager.isEngineRunning()) {
            initEngine();
        }

        boardView.getNavController().setOnTreeChanged(() -> {
            if (treeChangeDebounce != null) treeChangeDebounce.stop();
            treeChangeDebounce = new javafx.animation.PauseTransition(Duration.millis(300));
            treeChangeDebounce.setOnFinished(e -> updateCurrentGameData());
            treeChangeDebounce.play();
        });

        primaryStage.addEventFilter(WindowEvent.WINDOW_CLOSE_REQUEST, event -> {

            if (BookManager.getInstance().isPgnConversionInProgress()) {
                event.consume();
                showNotification(lang.get(LanguageKeys.BOOK_PGN_BUSY));
                return;
            }

            if (treeChangeDebounce != null && treeChangeDebounce.getStatus() == Animation.Status.RUNNING) {
                treeChangeDebounce.stop();
                updateCurrentGameData();
            }

            BookManager bookManager = BookManager.getInstance();
            if (hasAnyUnsavedChanges()) {
                event.consume();
                showSaveDialogBeforeNewGameWithCallback(() -> {
                    closePgnBrowser();
                    if (engineManager != null) {
                        engineManager.stopEngine();
                    }
                    Platform.exit();
                });
                return;
            }

            if (bookManager.isTemporaryMultiBook() ||
                    (bookManager.isBookLoaded() && bookManager.hasUnsavedChanges()))  {
                event.consume();
                showSaveBookDialogBeforeExit(() -> {
                    closePgnBrowser();
                    if (engineManager != null) {
                        engineManager.stopEngine();
                    }
                    Platform.exit();
                });
                return;
            }

            closePgnBrowser();
            if (engineManager != null) {
                engineManager.stopEngine();
            }
            Platform.exit();
        });
    }

    private void initPgnService() {
        Path fallbackPath = Paths.get(DEFAULT_DATABASE_DIR);
        GameRepository gameRepository;
        try {
            String userHome = System.getProperty("user.home");
            String dbPath = userHome + File.separator + ".chess-kletka" + File.separator + DEFAULT_DATABASE_DIR;

            Path dbDirPath = Paths.get(dbPath);
            try {
                Files.createDirectories(dbDirPath);
            } catch (IOException e) {
                log.warn("Could not create directory in user home: {}", e.getMessage());
                // Используем текущую директорию как fallback
                dbDirPath = fallbackPath;
                Files.createDirectories(dbDirPath);
            }

            gameRepository = new FileSystemRepository(dbDirPath.toString());
            pgnService = new PgnService(gameRepository);
            log.debug("PGN Service initialized at: {}", dbDirPath);
        } catch (PgnException | IOException e) {
            log.error("Failed to initialize PGN service", e);
            // Пытаемся использовать текущую директорию
            try {
                Files.createDirectories(fallbackPath);
                gameRepository = new FileSystemRepository(DEFAULT_DATABASE_DIR);
                pgnService = new PgnService(gameRepository);
            } catch (Exception ex) {
                log.error("Failed to initialize fallback PGN service", ex);
            }
        }
    }

    private NotationView getNotationView() {
        if (notationView == null) {
            notationView = boardView.getNotationView();
        }
        return notationView;
    }

    /**
     * Показывает диалог сохранения книги перед выходом
     */
    private void showSaveBookDialogBeforeExit(Runnable onComplete) {
        if (handleLoadedBookBeforeAction()) {
            if (onComplete != null) onComplete.run();
        }
    }

    public void resetGame() {
        log.debug("Resetting game via MainController");

        if (isBookPgnBusy()) return;

        forceStopAndClearEngine();

        if (treeChangeDebounce != null && treeChangeDebounce.getStatus() == Animation.Status.RUNNING) {
            treeChangeDebounce.stop();
            updateCurrentGameData();
        }

        // ========== ЕСЛИ ЗАГРУЖЕНА КНИГА — ВЫГРУЖАЕМ ==========
        BookManager bookManager = BookManager.getInstance();
        if (bookManager.isBookLoaded()) {
            if (!handleLoadedBookBeforeAction()) return;
            clearBookInternal();
        }

        // ========== СНАЧАЛА ПРОВЕРЯЕМ НЕСОХРАНЁННЫЕ ИЗМЕНЕНИЯ ==========
        // Это должно быть ДО проверок isPositionIlLegal()/isTerminalPosition(),
        // иначе пользователь теряет возможность сохранить свою работу.
        if (hasAnyUnsavedChanges()) {
            showSaveDialogBeforeNewGame();
            return;
        }

        // ========== ДАЛЬШЕ — СЦЕНАРИИ БЕЗ СОХРАНЕНИЯ ==========
        // Если позиция нелегальная или терминальная — просто сбрасываем

        if (boardView.isPositionIlLegal()) {
            log.debug("Illegal position detected, resetting to initial position");
            if (boardView.getNavController() != null) {
                boardView.getNavController().resetInitialPosition();
            }
            boardView.forceResetGame();
            if (notationView != null) {
                notationView.clearGameData();
            }
            startBodyHash = 0;
            loadedFullHash = 0;
            isSetupPositionUnsaved = false;
            isCommentsClearedUnsaved = false;
            return;
        }

        if (boardView.isTerminalPosition()) {
            Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
            alert.setTitle(lang.get(NEW_GAME_TITLE));
            alert.setHeaderText(lang.get(NEW_GAME_HEADER));
            alert.setContentText(lang.get(NEW_GAME_CONTENT));

            ButtonType yesButton = new ButtonType(lang.get(CONFIRM_YES), ButtonBar.ButtonData.YES);
            ButtonType noButton = new ButtonType(lang.get(CONFIRM_NO), ButtonBar.ButtonData.NO);
            alert.getButtonTypes().setAll(yesButton, noButton);

            if (alert.showAndWait().orElse(noButton) == yesButton) {
                if (boardView.getNavController() != null) {
                    boardView.getNavController().resetInitialPosition();
                }
                boardView.forceResetGame();
                if (notationView != null) {
                    notationView.clearGameData();
                }
                startBodyHash = 0;
                loadedFullHash = 0;
                isSetupPositionUnsaved = false;
                isCommentsClearedUnsaved = false;
            }
            return;
        }

        // ========== ОБЫЧНЫЙ СБРОС БЕЗ ИЗМЕНЕНИЙ ==========
        if (boardView.getNavController() != null) {
            boardView.getNavController().resetInitialPosition();
        }
        boardView.resetGame();
        if (notationView != null) {
            notationView.clearGameData();
        }
        startBodyHash = 0;
        loadedFullHash = 0;
        isSetupPositionUnsaved = false;
        isCommentsClearedUnsaved = false;
    }

    /**
     * Экспортирует текущее дерево вариантов в новую Polyglot-книгу.
     * Создаёт .bin файл, который можно загрузить обратно в Kletka или
     * использовать в любом движке/GUI, поддерживающем Polyglot.
     */
    public void exportTreeToPolyglotBook() {
        // ========== ПРОВЕРКА: ЕСТЬ ЛИ ЧТО ЭКСПОРТИРОВАТЬ ==========
        if (boardView == null || boardView.getNavController() == null) {
            showNotification(lang.get(BOOK_EXPORT_NO_TREE));
            return;
        }

        MoveNavigationController nav = boardView.getNavController();
        RootNode rootNode = nav.getRootNode();

        if (rootNode == null) {
            showNotification(lang.get(BOOK_EXPORT_NO_TREE));
            return;
        }

        // Проверяем, что в дереве есть хотя бы один ход
        boolean hasMoves = !rootNode.getSubVariations().isEmpty();
        if (!hasMoves && (rootNode.getNext() == null || rootNode.getNext().isRoot())) {
            showNotification(lang.get(BOOK_EXPORT_EMPTY_TREE));
            return;
        }

        // ========== ДИАЛОГ СОХРАНЕНИЯ ФАЙЛА ==========
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle(lang.get(BOOK_EXPORT_DIALOG_TITLE));
        fileChooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Polyglot Book", "*.bin")
        );

        // Начальная директория — как у обычной загрузки книги
        String bookDir = AppPreferences.getBookDirectory();
        if (bookDir != null && !bookDir.isEmpty()) {
            File dir = new File(bookDir);
            if (dir.exists() && dir.isDirectory()) {
                fileChooser.setInitialDirectory(dir);
            }
        }

        // Дефолтное имя файла
        fileChooser.setInitialFileName("kletka_repertoire.bin");

        File file = fileChooser.showSaveDialog(primaryStage);
        if (file == null) {
            return;  // пользователь отменил
        }

        // ========== ЭКСПОРТ ==========
        try {
            // Собираем начальную доску
            Board initialBoard = nav.getInitialPosition();
            boolean startWithBlack = nav.isStartWithBlack();

            TreeToBookExporter.ExportResult result =
                    TreeToBookExporter.exportToBook(
                            rootNode,
                            initialBoard,
                            startWithBlack,
                            file.toPath()
                    );

            // ========== УВЕДОМЛЕНИЕ ==========
            if (result.isEmpty()) {
                showNotification(lang.get(BOOK_EXPORT_EMPTY_RESULT));
                return;
            }

            String message = String.format(
                    lang.get(BOOK_EXPORT_SUCCESS),
                    file.getName(),
                    result.entriesWritten()
            );
            showNotification(message);

        } catch (IOException e) {
            log.error("Failed to export tree to book", e);
            showError(lang.get(BOOK_EXPORT_ERROR), e.getMessage());
        } catch (Exception e) {
            log.error("Unexpected error during book export", e);
            showError(lang.get(BOOK_EXPORT_ERROR), e.getMessage());
        }
    }

    /**
     * Копирование книги в буфер обмена как PGN.
     * В книжном режиме — единственный путь получить PGN, т.к. дерево не строится.
     *
     * @param unicode true — фигуры шахматными символами
     */
    public void copyBookPgnToClipboard(boolean unicode) {
        BookManager bookManager = BookManager.getInstance();
        if (!bookManager.isBookLoaded() || bookManager.getCurrentParser() == null) {
            showNotification(lang.get(LanguageKeys.BOOK_PGN_NO_BOOK));
            return;
        }

        runBookPgnTask(pgn -> {
            String text = unicode ? toUnicodePgn(pgn) : pgn;
            ClipboardContent content = new ClipboardContent();
            content.putString(text);
            Clipboard.getSystemClipboard().setContent(content);
            showNotification(lang.get(LanguageKeys.BOOK_PGN_COPIED));
        });
    }

    /**
     * Сохранение книги в PGN-файл (пункт меню «Книги → Сохранить книгу как PGN…»).
     */
    public void saveBookAsPgn() {
        BookManager bookManager = BookManager.getInstance();
        if (!bookManager.isBookLoaded()) {
            showNotification(lang.get(LanguageKeys.BOOK_PGN_NO_BOOK));
            return;
        }

        FileChooser chooser = new FileChooser();
        chooser.setTitle(lang.get(LanguageKeys.MENU_BOOKS_SAVE_AS_PGN));
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(lang.get(LanguageKeys.FILE_FILTER_PGN), "*.pgn"));

        Path bookPath = bookManager.getCurrentBookPath();
        if (bookPath != null) {
            if (bookPath.getParent() != null) {
                chooser.setInitialDirectory(bookPath.getParent().toFile());
            }
            String base = bookPath.getFileName().toString();
            int dot = base.lastIndexOf('.');
            if (dot > 0) base = base.substring(0, dot);
            chooser.setInitialFileName(base + ".pgn");
        } else {
            chooser.setInitialFileName("book.pgn");
        }

        File target = chooser.showSaveDialog(primaryStage);
        if (target == null) {
            return;
        }

        runBookPgnTask(pgn -> {
            try {
                Files.writeString(target.toPath(), pgn, StandardCharsets.UTF_8);
                showNotification(String.format(
                        lang.get(LanguageKeys.BOOK_PGN_SAVED), target.getAbsolutePath()));
            } catch (IOException e) {
                log.error("Failed to save book as PGN", e);
                showError(lang.get(LanguageKeys.BOOK_PGN_ERROR), e.getMessage());
            }
        });
    }

    /**
     * Конвертирует книгу в PGN (или берёт готовый кэш) и отдаёт строку в onReady.
     * onReady всегда вызывается в FX-потоке; при отмене не вызывается вовсе.
     */
    private void runBookPgnTask(Consumer<String> onReady) {
        BookManager bookManager = BookManager.getInstance();

        long key = bookManager.computePgnCacheKey();
        String cached = bookManager.getCachedPgn(key);
        if (cached != null) {
            onReady.accept(cached);
            return;
        }

        if (bookManager.isPgnConversionInProgress()) {
            showNotification(lang.get(LanguageKeys.BOOK_PGN_BUSY));
            return;
        }

        PolyglotBookParser parser = bookManager.getCurrentParser();
        BookEditor editor = bookManager.getBookEditor();
        Path bookPath = bookManager.getCurrentBookPath();
        String bookName = bookPath != null
                ? bookPath.getFileName().toString()
                : "book.bin";

        bookManager.setPgnConversionInProgress(true);

        ProgressDialog dialog = new ProgressDialog(
                lang.get(LanguageKeys.BOOK_PGN_CONVERTING),
                lang.get(LanguageKeys.BOOK_PGN_STARTING));
        dialog.show();

        AtomicBoolean cancelled = new AtomicBoolean(false);
        dialog.setOnCancel(() -> cancelled.set(true));

        new Thread(() -> {
            try {
                BookToPgnConverter converter = new BookToPgnConverter(
                        BookToPgnConverter.Options.defaults(),
                        new BookToPgnConverter.Listener() {
                            @Override
                            public void onProgress(int positions, int nodes) {
                                Platform.runLater(() -> dialog.updateProgress(
                                        -1,
                                        lang.get(LanguageKeys.BOOK_PGN_CONVERTING),
                                        String.format(lang.get(LanguageKeys.BOOK_PGN_STATUS),
                                                positions, nodes)));
                            }

                            @Override
                            public boolean isCancelled() {
                                return cancelled.get();
                            }
                        });

                BookToPgnConverter.Result result = converter.convert(parser, editor, bookName);

                Platform.runLater(() -> {
                    dialog.close();
                    bookManager.setPgnConversionInProgress(false);

                    if (result.cancelled()) {
                        showNotification(lang.get(LanguageKeys.BOOK_PGN_CANCELLED));
                        return;
                    }

                    // Кэшируем только если книга не изменилась за время конвертации
                    if (bookManager.computePgnCacheKey() == key) {
                        bookManager.putCachedPgn(key, result.pgn());
                    }
                    onReady.accept(result.pgn());
                });

            } catch (Throwable t) {
                log.error("Failed to convert book to PGN", t);
                Platform.runLater(() -> {
                    dialog.close();
                    bookManager.setPgnConversionInProgress(false);
                    showError(lang.get(LanguageKeys.BOOK_PGN_ERROR), t.getMessage());
                });
            }
        }, "book-to-pgn").start();
    }

    private String toUnicodePgn(String pgn) {
        String[] parts = pgn.split("\n\n", 2);
        if (parts.length < 2) {
            return pgn;
        }
        return parts[0] + "\n\n" + ChessSymbols.convertToChessSymbols(parts[1]);
    }

    /** Блокировка операций с книгой на время конвертации в PGN. */
    private boolean isBookPgnBusy() {
        if (BookManager.getInstance().isPgnConversionInProgress()) {
            showNotification(lang.get(LanguageKeys.BOOK_PGN_BUSY));
            return true;
        }
        return false;
    }

    /**
     * Создание Polyglot-книги из PGN-файла.
     * <p>
     * Если файл не проиндексирован — автоматически индексирует
     * (как при открытии PGN в браузере), затем строит книгу.
     */
    public void createBookFromPgnFile() {
        // ========== 1. ВЫБОР PGN ==========
        FileChooser pgnChooser = new FileChooser();
        pgnChooser.setTitle(lang.get(LanguageKeys.BOOK_CREATE_DIALOG_TITLE));
        pgnChooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(
                        lang.get(LanguageKeys.BOOK_CREATE_FILE_FILTER_PGN), "*.pgn")
        );

        String lastDir = AppPreferences.getLastOpenDirectory();
        if (lastDir != null && !lastDir.isEmpty()) {
            File dir = new File(lastDir);
            if (dir.exists() && dir.isDirectory()) {
                pgnChooser.setInitialDirectory(dir);
            }
        } else {
            Path bases = AppPreferences.getBasesDirectory();
            if (bases != null && Files.exists(bases)) {
                pgnChooser.setInitialDirectory(bases.toFile());
            }
        }

        File pgnFile = pgnChooser.showOpenDialog(primaryStage);
        if (pgnFile == null) return;

        AppPreferences.saveLastOpenDirectory(pgnFile.getParent());
        Path pgnPath = pgnFile.toPath();

        // ========== 2. ПРОВЕРКА ИНДЕКСА ==========
        PgnIndexingFacade facade = new PgnIndexingFacade();
        IndexStatus status = facade.checkIndex(pgnPath);

        if (status == IndexStatus.NO_INDEX
                || status == IndexStatus.FILE_CHANGED
                || status == IndexStatus.INDEX_CORRUPTED
                || status == IndexStatus.UNSUPPORTED_VERSION) {
            // Автоматически индексируем, потом строим книгу
            log.debug("Index needed, indexing before book creation");
            indexPgnFileWithProgress(pgnPath, () -> showBookSaveDialogAndBuild(pgnPath));
        } else if (status == IndexStatus.FILE_MISSING) {
            showError(lang.get(LanguageKeys.BOOK_CREATE_ERROR_TITLE),
                    lang.get(LanguageKeys.DB_LOAD_PGN_FIRST));
        } else {
            // OK или другие состояния — пробуем строить
            showBookSaveDialogAndBuild(pgnPath);
        }
    }

    /**
     * Второй шаг: выбор .bin и запуск построения.
     */
    private void showBookSaveDialogAndBuild(Path pgnPath) {
        FileChooser binChooser = new FileChooser();
        binChooser.setTitle(lang.get(LanguageKeys.BOOK_CREATE_SAVE_DIALOG_TITLE));
        binChooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(
                        lang.get(LanguageKeys.BOOK_CREATE_FILE_FILTER_BIN), "*.bin")
        );

        String bookDir = AppPreferences.getBookDirectory();
        if (bookDir != null && !bookDir.isEmpty()) {
            File dir = new File(bookDir);
            if (dir.exists() && dir.isDirectory()) {
                binChooser.setInitialDirectory(dir);
            }
        }

        // Дефолтное имя — из имени PGN
        String baseName = pgnPath.getFileName().toString();
        int dot = baseName.lastIndexOf('.');
        if (dot > 0) baseName = baseName.substring(0, dot);
        binChooser.setInitialFileName(baseName + ".bin");

        File binFile = binChooser.showSaveDialog(primaryStage);
        if (binFile == null) return;

        AppPreferences.saveBookDirectory(binFile.getParent());
        Path binPath = binFile.toPath();

        // ========== ЗАПУСК В ОТДЕЛЬНОМ ПОТОКЕ ==========
        Platform.runLater(() -> {
            progressDialog = new IndexingProgressDialog();
            progressDialog.setTitle(lang.get(LanguageKeys.BOOK_CREATE_BUILDING));
            progressDialog.show();
            progressDialog.updateProgress(IndexingProgress.builder()
                    .status(lang.get(LanguageKeys.BOOK_CREATE_BUILDING))
                    .build());
        });

        // ========== ЗАРАНЕЕ УЗНАЁМ КОЛИЧЕСТВО ПАРТИЙ ДЛЯ ПРОГРЕССА ==========
        int totalGamesForProgress;
        try {
            PgnIndexManager indexManager = new PgnIndexManager();
            Path kltPath = indexManager.getIndexPath(pgnPath);
            totalGamesForProgress = new BinaryIndexReader().readHeader(kltPath).activeCount();
        } catch (Exception e) {
            totalGamesForProgress = 0;
        }

        final int total = totalGamesForProgress;

        if (!checkMemoryForBookBuild(total)) {
            return;
        }

        new Thread(() -> {
            try {
                // ========== ЭТАП 1: ОБРАБОТКА ПАРТИЙ И СБОРКА СТАТИСТИКИ ==========
                StatsResult statsResult = PgnToBookConverter.buildStats(
                        pgnPath,
                        PgnToBookConverter.BuildOptions.defaults(),
                        (progress, statusText) -> Platform.runLater(() -> {
                            if (progressDialog != null) {
                                int processed = (int) (progress * total);
                                IndexingProgress ip = IndexingProgress.builder()
                                        .totalGames(total)
                                        .processedGames(processed)
                                        .status(statusText)  // ← всегда statusText, от buildStats
                                        .build();
                                progressDialog.updateProgress(ip);
                            }
                        })
                );

                // ========== ЭТАП 2: ПАУЗА ДЛЯ ОТОБРАЖЕНИЯ "100% ОБРАБОТАНО" ==========
                // Даём UI шанс отрисовать финальное состояние
                Thread.sleep(500);

                // ========== ЭТАП 3: ЗАПИСЬ ФАЙЛА ==========
                Platform.runLater(() -> {
                    if (progressDialog != null) {
                        progressDialog.updateProgress(IndexingProgress.builder()
                                .totalGames(total)
                                .processedGames(total)
                                .status(lang.get(LanguageKeys.BOOK_CREATE_STATUS_WRITING))
                                .build());
                    }
                });

                if (!statsResult.entries().isEmpty()) {
                    PolyglotBookWriter.createBook(binPath, statsResult.entries());
                }

                // ========== ЭТАП 4: ФИНАЛ ==========
                Platform.runLater(() -> {
                    if (progressDialog != null) {
                        progressDialog.updateProgress(IndexingProgress.builder()
                                .totalGames(total)
                                .processedGames(total)
                                .status(lang.get(LanguageKeys.BOOK_CREATE_STATUS_COMPLETE))
                                .build());
                    }
                });

                Thread.sleep(500);

                // ========== ЭТАП 5: ЗАКРЫТИЕ ДИАЛОГА ==========
                Platform.runLater(() -> {
                    if (progressDialog != null) {
                        progressDialog.close();
                        progressDialog = null;
                    }

                    if (statsResult.entries().isEmpty()) {
                        showNotification(lang.get(LanguageKeys.BOOK_CREATE_NO_GAMES));
                        return;
                    }

                    String msg = String.format(
                            lang.get(LanguageKeys.BOOK_CREATE_COMPLETE),
                            binPath.getFileName(),
                            statsResult.entries().size(),
                            statsResult.processed(),
                            statsResult.skipped()
                    );
                    showNotification(msg);

                    // Предложение загрузить
                    Alert ask = new Alert(Alert.AlertType.CONFIRMATION);
                    ask.setTitle(lang.get(LanguageKeys.BOOK_CREATE_LOAD_AFTER_TITLE));
                    ask.setHeaderText(null);
                    ask.setContentText(lang.get(LanguageKeys.BOOK_CREATE_LOAD_AFTER));
                    ButtonType yes = new ButtonType(lang.get(LanguageKeys.CONFIRM_YES),
                            ButtonBar.ButtonData.YES);
                    ButtonType no = new ButtonType(lang.get(LanguageKeys.CONFIRM_NO),
                            ButtonBar.ButtonData.NO);
                    ask.getButtonTypes().setAll(yes, no);
                    ask.showAndWait().ifPresent(r -> {
                        if (r == yes) {
                            loadPolyglotBook(binPath.toFile());
                        }
                    });
                });

            } catch (Exception e) {
                log.error("Failed to create book from PGN", e);
                Platform.runLater(() -> {
                    if (progressDialog != null) {
                        progressDialog.close();
                        progressDialog = null;
                    }
                    showError(lang.get(LanguageKeys.BOOK_CREATE_ERROR_TITLE),
                            String.format(lang.get(LanguageKeys.BOOK_CREATE_ERROR),
                                    e.getMessage()));
                });
            }
        }).start();
    }

    public void flipBoard() {
        boardView.flipBoard();
    }

    public void toggleCoordinates(boolean show) {
        boardView.setShowCoordinates(show);
    }

    public void connectToDatabase() {
        showFutureImplementationMessage();
    }

    public void openLastDatabase() {
        showFutureImplementationMessage();
    }

    /**
     * Копирует текущую позицию в буфер обмена.
     * Формат: FEN + ASCII-диаграмма.
     * Работает в любом режиме (PGN, BOOK), с любой позицией (стартовая, расстановка).
     */
    public void copyPositionAsciiToClipboard() {
        if (boardView == null) {
            showNotification(lang.get(POSITION_COPY_NO_BOARD));
            return;
        }

        Board currentBoard = boardView.getCurrentBoard();
        if (currentBoard == null) {
            showNotification(lang.get(POSITION_COPY_NO_BOARD));
            return;
        }

        String text = PositionAsciiFormatter.format(currentBoard);

        ClipboardContent content = new ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);

        showNotification(lang.get(POSITION_COPY_SUCCESS));
    }

    /**
     * Внутренний метод для выгрузки книги без показа уведомлений
     * Используется при сбросе игры
     */
    private void clearBookInternal() {
        // 1. Останавливаем анализ
        if (boardView.getAnalysisPanel() != null &&
                boardView.getAnalysisPanel().isAnalyzingActive()) {
            boardView.getAnalysisPanel().stopAnalysis();
        }

        // 2. Очищаем книгу из менеджера
        BookManager.getInstance().clearBook();

        if (menuFactory != null) {
            menuFactory.updateBooksMenu();
        }

        // 3. Переключаем режим на PGN
        if (boardView.getNavController() != null) {
            boardView.getNavController().setNavigationMode(NavigationMode.PGN);
            boardView.getNavController().setBookParser(null);
            boardView.updateNavigationModeIndicator(NavigationMode.PGN);
        }

        // 4. Сбрасываем доску в начальную позицию
        boardView.resetGame();
        // ========== СБРАСЫВАЕМ ФЛАГ РАССТАНОВКИ ==========
        isSetupPositionUnsaved = false;
        startBodyHash = 0;
        loadedFullHash = 0;

        // 5. Очищаем нотацию
        if (notationView != null) {
            notationView.clearGameData();
            notationView.refreshDisplay();
        }

        // 6. Восстанавливаем заголовок
        primaryStage.setTitle(lang.get(APP_TITLE));

        // 7. Обновляем индикатор режима
        boardView.updateBookUnsavedIndicator(false);
    }

    private void showFutureImplementationMessage() {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(lang.get(PREFERENCES_TITLE));
        alert.setHeaderText(null);
        alert.setContentText(lang.get(FEATURE_NOT_IMPLEMENTED));
        alert.showAndWait();
    }

    public void searchDatabase() {
        if (pgnService == null) {
            showNotification(lang.get(DB_NOT_INITIALIZED));
            return;
        }

        Dialog<List<GameData>> dialog = new Dialog<>();
        dialog.setTitle(lang.get(DB_SEARCH_TITLE));
        dialog.setHeaderText(lang.get(DB_SEARCH_HEADER));

        ButtonType searchButtonType = new ButtonType(lang.get(DB_SEARCH_BUTTON), ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(searchButtonType, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(20));

        TextField whiteField = new TextField();
        whiteField.setPromptText(lang.get(DB_SEARCH_WHITE));
        TextField blackField = new TextField();
        blackField.setPromptText(lang.get(DB_SEARCH_BLACK));
        TextField resultField = new TextField();
        resultField.setPromptText(lang.get(DB_SEARCH_RESULT));
        TextField ecoField = new TextField();
        ecoField.setPromptText(lang.get(DB_SEARCH_ECO));
        TextField openingField = new TextField();
        openingField.setPromptText(lang.get(DB_SEARCH_OPENING));

        grid.add(new Label(lang.get(DB_SEARCH_WHITE) + ":"), 0, 0);
        grid.add(whiteField, 1, 0);
        grid.add(new Label(lang.get(DB_SEARCH_BLACK) + ":"), 0, 1);
        grid.add(blackField, 1, 1);
        grid.add(new Label(lang.get(DB_SEARCH_RESULT) + ":"), 0, 2);
        grid.add(resultField, 1, 2);
        grid.add(new Label(lang.get(DB_SEARCH_ECO) + ":"), 0, 3);
        grid.add(ecoField, 1, 3);
        grid.add(new Label(lang.get(DB_SEARCH_OPENING) + ":"), 0, 4);
        grid.add(openingField, 1, 4);

        dialog.getDialogPane().setContent(grid);

        dialog.setResultConverter(dialogButton -> {
            if (dialogButton == searchButtonType) {
                try {
                    String white = whiteField.getText().trim();
                    String black = blackField.getText().trim();
                    String result = resultField.getText().trim();
                    String eco = ecoField.getText().trim();
                    String opening = openingField.getText().trim();

                    List<GameData> results;
                    if (!white.isEmpty() || !black.isEmpty()) {
                        results = pgnService.searchByPlayers(
                                white.isEmpty() ? null : white,
                                black.isEmpty() ? null : black
                        );
                    } else if (!result.isEmpty()) {
                        results = pgnService.searchByResult(result);
                    } else if (!eco.isEmpty()) {
                        results = pgnService.searchByEco(eco);
                    } else if (!opening.isEmpty()) {
                        results = pgnService.searchByOpening(opening);
                    } else {
                        results = pgnService.loadAllGames();
                    }
                    return results;
                } catch (PgnException e) {
                    showError(lang.get(DB_SEARCH_ERROR), e.getMessage());
                    return null;
                }
            }
            return null;
        });

        dialog.showAndWait().ifPresent(results -> {
            if (!results.isEmpty()) {
                showSearchResults(results);
            } else {
                showNotification(lang.get(DB_NO_RESULTS));
            }
        });
    }

    private void showSearchResults(List<GameData> results) {
        Dialog<GameData> dialog = new Dialog<>();
        dialog.setTitle(lang.get(DB_RESULTS_TITLE));
        dialog.setHeaderText(String.format(lang.get(DB_RESULTS_HEADER), results.size()));

        ListView<GameData> listView = new ListView<>();
        listView.getItems().addAll(results);

        listView.setCellFactory(param -> new ListCell<>() {
            @Override
            protected void updateItem(GameData game, boolean empty) {
                super.updateItem(game, empty);
                if (empty || game == null) {
                    setText(null);
                } else {
                    setText(String.format("%s vs %s | %s | %s",
                            game.whitePlayer(), game.blackPlayer(),
                            game.result(), game.event()));
                }
            }
        });

        listView.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                GameData selected = listView.getSelectionModel().getSelectedItem();
                if (selected != null) {
                    loadGameFromDatabase(selected);
                    dialog.close();
                }
            }
        });

        ButtonType loadButton = new ButtonType(lang.get(DB_LOAD_BUTTON), ButtonBar.ButtonData.OK_DONE);
        ButtonType closeButton = new ButtonType(lang.get(LanguageKeys.MAIN_CLOSE_BUTTON), ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().addAll(loadButton, closeButton);

        dialog.setResultConverter(dialogButton -> {
            if (dialogButton == loadButton) {
                return listView.getSelectionModel().getSelectedItem();
            }
            return null;
        });

        dialog.getDialogPane().setContent(listView);
        dialog.getDialogPane().setPrefWidth(600);
        dialog.getDialogPane().setPrefHeight(400);

        dialog.showAndWait().ifPresent(this::loadGameFromDatabase);
    }

    private void loadGameFromDatabase(GameData gameData) {
        if (gameData == null) {
            showNotification(lang.get(DB_LOAD_ERROR));
            return;
        }

        forceStopAndClearEngine();

        if (!handleLoadedBookBeforeAction()) return;

        clearBookInternal();

        try {
            String pgn = gameData.pgn();
            log.trace("PGN from GameData:\n{}", pgn);
            if (pgn == null || pgn.isEmpty()) {
                showNotification(lang.get(DB_LOAD_ERROR) + ": " + lang.get(LanguageKeys.MAIN_PGN_EMPTY));
                return;
            }

            PgnParser parser = new PgnParser();
            GameTree gameTree = parser.parseToGameTree(pgn);

            if (gameTree == null || gameTree.isEmpty()) {
                showNotification(lang.get(LanguageKeys.MAIN_LOAD_GAME_EMPTY_TREE));
                return;
            }

            MoveNavigationController navController = boardView.getNavController();
            if (navController != null) {
                navController.loadGameTree(
                        gameTree.getRootNode(),
                        gameTree.getMainLine(),
                        gameTree.getRootVariation(),
                        gameTree.getInitialBoard()
                );
            }

            updateGameHashes(gameData);
            isSetupPositionUnsaved = false;
            isCommentsClearedUnsaved = false;

            if (notationView != null) {
                notationView.updateGameData(gameData);
            }

            boardView.refreshBoard();
            notationView.refreshFromMainLine();

            showNotification(lang.get(DB_LOAD_SUCCESS) + ": " +
                    gameData.whitePlayer() + " vs " + gameData.blackPlayer());

        } catch (Exception e) {
            showError(lang.get(DB_LOAD_ERROR), e.getMessage());
        }

        updateLoadedGameHash(gameData);
    }

    public void importPgnToDatabase() {
        showFutureImplementationMessage();
    }

    public void importPgnFromClipboard() {
        if (pgnService == null) {
            showNotification(lang.get(DB_NOT_INITIALIZED));
            return;
        }

        javafx.scene.input.Clipboard clipboard = javafx.scene.input.Clipboard.getSystemClipboard();
        if (!clipboard.hasString()) {
            showNotification(lang.get(PGN_CLIPBOARD_EMPTY));
            return;
        }

        String pgnContent = clipboard.getString();
        if (pgnContent == null || pgnContent.trim().isEmpty()) {
            showNotification(lang.get(PGN_CLIPBOARD_EMPTY));
            return;
        }

        try {
            List<GameData> games = pgnService.importFromPgnString(pgnContent);
            if (games.isEmpty()) {
                showNotification(lang.get(PGN_IMPORT_NO_GAMES));
                return;
            }

            if (games.size() == 1) {
                loadGameFromDatabase(games.get(0));
                showNotification(lang.get(PGN_IMPORT_CLIPBOARD_SUCCESS));
            } else {
                showSearchResults(games);
            }
        } catch (PgnException e) {
            showError(lang.get(PGN_IMPORT_ERROR), e.getMessage());
        }
    }

    /**
     * Экспорт партии из базы данных в PGN-файл.
     * <p>
     * БУДЕТ РЕАЛИЗОВАНО В ВЕРСИИ 2.0 — когда появится SQLite-база.
     * Суть: пользователь загружает партию из БД и экспортирует её в .pgn файл.
     * <p>
     * Сейчас метод показывает заглушку.
     */
    public void exportCurrentGameToPgn() {
        showFutureImplementationMessage();
    }

    public void showOpeningStatistics() {
        // 1. Проверяем наличие браузеров
        PgnBrowserManager manager = PgnBrowserManager.getInstance();
        Collection<PgnFileBrowser> browsers = manager.getAllBrowsers();

        if (browsers.isEmpty()) {
            showNotification(lang.get(DB_LOAD_PGN_FIRST)); // "Загрузите PGN файл в программу"
            return;
        }

        // 2. Находим активный браузер или берем первый
        PgnFileBrowser activeBrowser = manager.getActiveBrowser();

        // 3. Получаем индекс
        PgnIndex index = activeBrowser.getCurrentIndex();
        if (index == null) {
            showNotification(lang.get(DB_INDEX_NOT_LOADED)); // "Индекс не загружен"
            return;
        }

        // 4. Собираем статистику по ЛЁГКИМ записям (полные не грузим)
        if (!(index instanceof LazyPgnIndex lazyIndex)) {
            showNotification(lang.get(DB_INDEX_NOT_LOADED));
            return;
        }

        List<LightGameEntry> entries = lazyIndex.getActiveLightEntries();
        if (entries.isEmpty()) {
            showNotification(lang.get(DB_NO_GAMES));
            return;
        }

        Map<String, Integer> ecoStats = new HashMap<>();
        Map<String, Integer> openingStats = new HashMap<>();

        for (LightGameEntry entry : entries) {
            String eco = entry.eco();
            if (eco != null && !eco.isEmpty() && !"?".equals(eco)) {
                ecoStats.put(eco, ecoStats.getOrDefault(eco, 0) + 1);
            }

            String opening = entry.opening();
            if (opening != null && !opening.isEmpty() && !"?".equals(opening)) {
                openingStats.put(opening, openingStats.getOrDefault(opening, 0) + 1);
            }
        }

        // 5. Формируем и показываем статистику
        StringBuilder stats = new StringBuilder();
        stats.append("=== ").append(lang.get(DB_STATS_ECO)).append(" ===\n");
        ecoStats.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(10)
                .forEach(e -> stats.append(e.getKey()).append(": ").append(e.getValue()).append("\n"));

        stats.append("\n=== ").append(lang.get(DB_STATS_OPENING)).append(" ===\n");
        openingStats.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(10)
                .forEach(e -> stats.append(e.getKey()).append(": ").append(e.getValue()).append("\n"));

        stats.append("\n").append(lang.get(DB_STATS_TOTAL)).append(": ").append(entries.size());

        showInfo(lang.get(DB_STATS_TITLE), stats.toString());
    }

    public void showDatabaseInfo() {
        // 1. Проверяем наличие браузеров
        PgnBrowserManager manager = PgnBrowserManager.getInstance();
        Collection<PgnFileBrowser> browsers = manager.getAllBrowsers();

        if (browsers.isEmpty()) {
            showNotification(lang.get(DB_LOAD_PGN_FIRST));
            return;
        }

        // 2. Находим активный браузер или берем первый
        PgnFileBrowser activeBrowser = manager.getActiveBrowser();

        // 3. Получаем индекс
        PgnIndex index = activeBrowser.getCurrentIndex();
        if (index == null) {
            showNotification(lang.get(DB_INDEX_NOT_LOADED));
            return;
        }

        // 4. Собираем информацию из индекса
        Path pgnPath = activeBrowser.getPgnPath();
        String fileName = pgnPath.getFileName().toString();
        String filePath = pgnPath.getParent().toString();

        int totalGames = index.getGameCount();
        int activeGames = index.getActiveCount();
        int deletedGames = totalGames - activeGames;

        // Размер файла
        String fileSize = "?";
        try {
            long size = Files.size(pgnPath);
            fileSize = formatFileSize(size);
        } catch (IOException e) {
            log.warn("Failed to get file size", e);
        }

        // Информация о версии индекса
        int version = index.getVersion();
        boolean needsRepack = index.needsRepack();
        double growthRatio = index.getGrowthRatio();

        // 5. Формируем информацию
        String info = String.format(
                """
                        === %s ===
                        %s: %s
                        %s: %s
                        %s: %d
                        %s: %d
                        %s: %d
                        %s: %s
                        %s: %d
                        %s: %.1f%%
                        %s: %s""",

                lang.get(DB_INFO_TITLE),

                // Имя файла
                lang.get(DB_INFO_FILENAME), fileName,

                // Путь
                lang.get(DB_INFO_PATH), filePath,

                // Общее количество партий
                lang.get(DB_STATS_TOTAL), totalGames,

                // Активные партии
                lang.get(DB_INFO_ACTIVE_GAMES), activeGames,

                // Удаленные партии
                lang.get(DB_INFO_DELETED_GAMES), deletedGames,

                // Размер файла
                lang.get(DB_INFO_FILE_SIZE), fileSize,

                // Версия индекса
                lang.get(DB_INFO_INDEX_VERSION), version,

                // Соотношение роста
                lang.get(DB_INFO_GROWTH_RATIO), (growthRatio - 1) * 100,

                // Нужна ли перепаковка
                lang.get(PGN_BROWSER_AUTO_REPACK_TITLE), needsRepack ?
                        lang.get(CONFIRM_YES) : lang.get(CONFIRM_NO)
        );

        showInfo(lang.get(DB_INFO_TITLE), info);
    }

    /**
     * Форматирует размер файла (КБ/МБ/ГБ).
     */
    private String formatFileSize(long size) {
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) return String.format("%.1f KB", size / 1024.0);
        if (size < 1024L * 1024 * 1024) return String.format("%.1f MB", size / (1024.0 * 1024.0));
        return String.format("%.2f GB", size / (1024.0 * 1024.0 * 1024.0));
    }

    public void showBestMove() {
        analyzePosition();
    }

    public void loadPgnFile(File file) {
        if (isBookPgnBusy()) return;

        if (file == null) return;

        forceStopAndClearEngine();

        if (treeChangeDebounce != null && treeChangeDebounce.getStatus() == Animation.Status.RUNNING) {
            treeChangeDebounce.stop();
            updateCurrentGameData();
        }

        // ========== ПРОВЕРКА НЕСОХРАНЁННЫХ ИЗМЕНЕНИЙ ДО ОТКРЫТИЯ ==========
        if (hasAnyUnsavedChanges()) {
            boolean shouldContinue = showSaveDialogBeforeLoading();
            if (!shouldContinue) {
                log.debug("User cancelled opening PGN file due to unsaved changes");
                return;
            }
        }

        // ========== СОХРАНЯЕМ ПОСЛЕДНЮЮ ПАПКУ ОТКРЫТИЯ ==========
        if (file.getParent() != null) {
            AppPreferences.saveLastOpenDirectory(file.getParent());
        }

        log.debug("Opening PGN file: {}", file.getAbsolutePath());

        if (!handleLoadedBookBeforeAction()) return;

        clearBookInternal();

        try {
            Path pgnPath = file.toPath();

            PgnIndexingFacade facade = new PgnIndexingFacade();
            IndexStatus status = facade.checkIndex(pgnPath);

            if (status == IndexStatus.NO_INDEX
                    || status == IndexStatus.FILE_CHANGED
                    || status == IndexStatus.INDEX_CORRUPTED
                    || status == IndexStatus.UNSUPPORTED_VERSION) {
                log.debug("Index needed, starting automatic indexing...");
                indexPgnFileWithProgress(pgnPath, () -> openPgnWithBrowser(pgnPath));
                return;
            }

            openPgnWithBrowser(pgnPath);

        } catch (Exception e) {
            log.error("Failed to open PGN file", e);
            showError(lang.get(LanguageKeys.MAIN_OPEN_PGN_ERROR_MSG), e.getMessage());
        }
    }

    /**
     * Загружает временную мультикнигу, собранную из выбранных партий PGN.
     * Помечает книгу как temporary — при сохранении станет постоянной,
     * при отказе — будет удалена.
     */
    public void loadMultiGameBook(File tempBookFile, Path sourcePgn, int gameCount) {
        if (isBookPgnBusy()) return;

        if (tempBookFile == null || !tempBookFile.exists()) {
            showNotification(lang.get(LanguageKeys.BOOK_LOAD_ERROR));
            return;
        }

        forceStopAndClearEngine();

        if (treeChangeDebounce != null && treeChangeDebounce.getStatus() == Animation.Status.RUNNING) {
            treeChangeDebounce.stop();
            updateCurrentGameData();
        }

        // ========== ЕСЛИ УЖЕ ОТКРЫТА ВРЕМЕННАЯ МУЛЬТИКНИГА — СПРОСИТЬ ==========
        BookManager bookManager = BookManager.getInstance();
        if (!handleLoadedBookBeforeAction()) return;

        // ========== ПРОВЕРКА НЕСОХРАНЁННЫХ ИЗМЕНЕНИЙ PGN ==========
        if (hasAnyUnsavedChanges()) {
            boolean shouldContinue = showSaveDialogBeforeLoading();
            if (!shouldContinue) {
                try {
                    Files.deleteIfExists(tempBookFile.toPath());
                } catch (IOException ignored) {
                }
                return;
            }
        }

        // ========== ЗАГРУЗКА ==========
        try {
            boolean loaded = bookManager.loadBook(tempBookFile.toPath());
            if (!loaded) {
                showNotification(lang.get(LanguageKeys.BOOK_LOAD_ERROR));
                return;
            }

            bookManager.markAsTemporaryMultiBook(sourcePgn, gameCount);

            GameTree bookTree = bookManager.getCurrentBookTree();
            PolyglotBookParser parser = bookManager.getCurrentParser();
            if (bookTree == null || parser == null) {
                showNotification(lang.get(LanguageKeys.BOOK_LOAD_ERROR));
                return;
            }

            boardView.getNavController().setBookParser(parser);
            boardView.getNavController().loadGameTree(
                    bookTree.getRootNode(),
                    bookTree.getMainLine(),
                    bookTree.getRootVariation(),
                    bookTree.getInitialBoard()
            );
            boardView.getNavController().setNavigationMode(NavigationMode.BOOK);
            boardView.getNavController().loadRootLevel();

            boardView.requestFocusOnScene();
            boardView.refreshBoard();
            if (notationView != null) {
                notationView.refreshFromMainLine();
                notationView.updateNotationDisplayWithVisitor();
                notationView.getPlayersInfoLabel().setText("📖 " + tempBookFile.getName());
            }

            primaryStage.setTitle(lang.get(APP_TITLE) + " - " +
                    sourcePgn.getFileName() + " (" + gameCount + " games) " +
                    lang.get(LanguageKeys.BOOK_MODE));

            showNotification(String.format(lang.get(LanguageKeys.BOOK_LOADED),
                    tempBookFile.getName(), parser.getTotalEntries()));

            boardView.updateNavigationModeIndicator(NavigationMode.BOOK);
            boardView.updateBookUnsavedIndicator(false);

            if (boardView.getAnalysisPanel() != null &&
                    boardView.getAnalysisPanel().isAnalyzingActive()) {
                boardView.getAnalysisPanel().stopAnalysis();
            }
        } catch (Exception e) {
            log.error("Failed to load multi-game book", e);
            showError(lang.get(LanguageKeys.BOOK_LOAD_ERROR), e.getMessage());
            try {
                Files.deleteIfExists(tempBookFile.toPath());
            } catch (IOException ignored) {
            }
        }
    }

    private void openPgnWithBrowser(Path pgnPath) {
        try {
            PgnBrowserManager manager = PgnBrowserManager.getInstance();

            if (manager.isFileOpened(pgnPath)) {
                PgnFileBrowser existing = manager.getBrowser(pgnPath);
                existing.showWindow();
                return;
            }

            PgnFileBrowser browser = manager.openBrowser(pgnPath, this::onGameSelectedFromBrowser);
            if (browser != null) {
                browser.setBoardView(boardView);
            }

        } catch (IllegalStateException e) {
            showError(lang.get(LanguageKeys.MAIN_BROWSER_LIMIT_MSG), e.getMessage());
        } catch (Exception e) {
            log.error("Failed to open with browser", e);
            showError(lang.get(LanguageKeys.MAIN_OPEN_ERROR_MSG), e.getMessage());
        }
    }

    private void indexPgnFileWithProgress(Path pgnPath, Runnable onComplete) {
        log.info("Indexing with progress: {}", pgnPath);

        Platform.runLater(() -> {
            progressDialog = new IndexingProgressDialog();
            progressDialog.setTitle(lang.get(LanguageKeys.MAIN_INDEXING_TITLE_MSG));
            progressDialog.show();
        });

        try {
            Thread.sleep(200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        PgnBrowserManager manager = PgnBrowserManager.getInstance();
        if (manager.isFileOpened(pgnPath)) {
            PgnFileBrowser browser = manager.getBrowser(pgnPath);
            if (browser != null) {
                Platform.runLater(() -> manager.closeBrowser(browser));
            }
        }

        new Thread(() -> {
            try {
                releaseBrowserIndexIfOpen(pgnPath);

                PgnIndexingFacade facade = new PgnIndexingFacade();

                PgnIndex index = facade.indexFile(pgnPath, progress -> Platform.runLater(() -> {
                    if (progressDialog != null) {
                        progressDialog.updateProgress(progress);
                    }
                }));

                Platform.runLater(() -> {
                    if (progressDialog != null) {
                        progressDialog.close();
                        progressDialog = null;
                    }
                    showNotification(String.format(lang.get(LanguageKeys.MAIN_INDEXING_COMPLETE),
                            index.getGameCount(), index.getActiveCount()));
                    if (onComplete != null) {
                        onComplete.run();
                    }
                });

            } catch (IOException e) {
                log.error("Indexing failed", e);
                Platform.runLater(() -> {
                    if (progressDialog != null) {
                        progressDialog.close();
                        progressDialog = null;
                    }
                    showError(lang.get(LanguageKeys.MAIN_INDEXING_ERROR_MSG), e.getMessage());
                });
            }
        }).start();
    }

    private void onGameSelectedFromBrowser(GameData gameData) {
        if (gameData == null) {
            return;
        }

        forceStopAndClearEngine();

        if (treeChangeDebounce != null && treeChangeDebounce.getStatus() == Animation.Status.RUNNING) {
            treeChangeDebounce.stop();
            updateCurrentGameData();
        }

        log.debug("[LOAD] onGameSelectedFromBrowser: PGN length = {}",
                gameData.pgn() != null ? gameData.pgn().length() : 0);

        if (hasAnyUnsavedChanges()) {
            boolean shouldContinue = showSaveDialogBeforeLoading();
            if (!shouldContinue) {
                return;
            }
        }

        try {
            if (!handleLoadedBookBeforeAction()) return;

            // Очищаем книгу
            clearBookInternal();

            // ===== ПЕРЕКЛЮЧАЕМ РЕЖИМ НА PGN =====
            MoveNavigationController navController = boardView.getNavController();

            if (gameData.isPosition()) {
                String fen = gameData.fen();

                if (fen != null && !fen.isEmpty()) {
                    Board board = new Board();
                    board.loadFromFen(fen);
                    boolean startWithBlack = board.getSideToMove() == Side.BLACK;

                    boardView.setupNewPosition(board, startWithBlack);

                    String pgnBody = gameData.pgn();
                    if (pgnBody != null && !pgnBody.isEmpty()) {
                        String fullPgn = buildFullPgnForPosition(gameData);

                        PgnParser parser = new PgnParser();
                        GameTree gameTree = parser.parseToGameTree(fullPgn);

                        if (gameTree != null && !gameTree.isEmpty()) {
                            if (navController != null) {
                                navController.loadGameTree(
                                        gameTree.getRootNode(),
                                        gameTree.getMainLine(),
                                        gameTree.getRootVariation(),
                                        gameTree.getInitialBoard()
                                );

                                Board fenBoard = new Board();
                                fenBoard.loadFromFen(fen);
                                boardView.setBoard(fenBoard);
                            }
                        }
                    }

                    if (notationView != null) {
                        notationView.setGameResult(gameData.result());
                        notationView.updateGameData(gameData);
                        notationView.refreshDisplay();
                    }

                    boardView.refreshBoard();
                    updateGameHashes(gameData);
                    isSetupPositionUnsaved = false;
                    isCommentsClearedUnsaved = false;
                    updateLoadedGameHash(gameData);

                    if (notationView != null) {
                        notationView.runAfterNextRender(this::minimizeActiveBrowser);
                    }

                    showNotification(String.format("%s %s %s", lang.get(LanguageKeys.MAIN_LOADED_POSITION),
                            gameData.getTypeDisplay(), lang.get(LanguageKeys.MAIN_POSITION_SOLVE_HINT)));
                    return;
                }
            }

            String pgn = gameData.pgn();

            if (pgn == null || pgn.isEmpty()) {
                showNotification(lang.get(LanguageKeys.MAIN_PGN_EMPTY));
                return;
            }

            final GameData finalData = gameData;
            final long generation = ++gameLoadGeneration;

            new Thread(() -> {
                GameTree tree;
                int bodyHash;
                int fullHash;
                try {
                    tree = new PgnParser().parseToGameTree(pgn);
                    bodyHash = HashUtils.calculateBodyHash(finalData);
                    fullHash = HashUtils.calculateContentHash(finalData);
                } catch (Exception ex) {
                    log.error("Failed to parse PGN tree", ex);
                    Platform.runLater(() -> showError(lang.get(LanguageKeys.DB_LOAD_ERROR), ex.getMessage()));
                    return;
                }
                final int fBody = bodyHash;
                final int fFull = fullHash;
                Platform.runLater(() -> {
                    if (generation != gameLoadGeneration) {
                        log.debug("[LOAD] stale tree discarded (gen={}, current={})", generation, gameLoadGeneration);
                        return;
                    }
                    applyLoadedGameTree(finalData, tree, fBody, fFull);
                });
            }, "pgn-tree-parse").start();

        } catch (Exception e) {
            log.error("Failed to load game from browser", e);
            showError(lang.get(LanguageKeys.DB_LOAD_ERROR), e.getMessage());
        }
    }

    /**
     * Применяет готовое дерево к UI. Вызывается только из FX-потока.
     * Отделено от onGameSelectedFromBrowser, чтобы тяжёлый разбор PGN
     * (сотни тысяч узлов, секунды) не блокировал JavaFX Application Thread.
     */
    private void applyLoadedGameTree(GameData gameData, GameTree gameTree, int bodyHash, int fullHash) {
        if (gameTree == null || gameTree.isEmpty()) {
            showNotification(lang.get(LanguageKeys.MAIN_LOAD_GAME_EMPTY_TREE));
            return;
        }

        if (notationView != null) {
            notationView.runAfterNextRender(this::minimizeActiveBrowser);
        }

        MoveNavigationController navController = boardView.getNavController();
        if (navController != null) {
            navController.loadGameTree(
                    gameTree.getRootNode(),
                    gameTree.getMainLine(),
                    gameTree.getRootVariation(),
                    gameTree.getInitialBoard()
            );
        }

        // хеши уже посчитаны в фоновом потоке
        startBodyHash = bodyHash;
        loadedFullHash = fullHash;
        loadedGameHash = fullHash;

        if (notationView != null) {
            notationView.setGameResult(gameData.result());
            notationView.updateGameData(gameData);
        }

        boardView.refreshBoard();

        // модальный Alert держит FX-поток — только для маленьких деревьев
        if (notationView != null && !notationView.isLargeTree()) {
            showNotification(lang.get(LanguageKeys.MAIN_GAME_LOADED) +
                    gameData.whitePlayer() + " vs " + gameData.blackPlayer());
        }
    }

    /** Свернуть окно браузера, когда партия уже видна в нотации. */
    private void minimizeActiveBrowser() {
        PgnFileBrowser browser = PgnBrowserManager.getInstance().getActiveBrowser();
        if (browser == null || !browser.isShowing()) return;
        Stage s = browser.getStage();
        if (s != null && !s.isIconified()) {
            s.setIconified(true);
        }
    }

    /**
     * Показывает диалог сохранения перед загрузкой новой партии
     *
     * @return true - продолжить загрузку, false - отменить
     */
    private boolean showSaveDialogBeforeLoading() {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(lang.get(SAVE_GAME_TITLE));
        alert.setHeaderText(lang.get(SAVE_GAME_LOAD_HEADER));
        alert.setContentText(lang.get(SAVE_GAME_LOAD_CONTENT));

        ButtonType saveButton = new ButtonType(lang.get(SAVE_GAME_SAVE));
        ButtonType noSaveButton = new ButtonType(lang.get(SAVE_GAME_DONT_SAVE));
        ButtonType cancelButton = new ButtonType(lang.get(SAVE_GAME_CANCEL), ButtonBar.ButtonData.CANCEL_CLOSE);

        alert.getButtonTypes().setAll(saveButton, noSaveButton, cancelButton);

        ButtonType result = alert.showAndWait().orElse(cancelButton);

        if (result == cancelButton) {
            return false;
        }

        if (result == saveButton) {
            // СНАЧАЛА «КУДА», ПОТОМ ДАННЫЕ
            boolean saved = saveGameWithChoice();
            if (!saved) {
                // Отмена сохранения (на любом этапе) — отменяем и загрузку
                return false;
            }
            // Успешно сохранили. Хеши обновлены внутри saveToPgnFileWithCorrectOrder()
            // через updateStateAfterSave(). Для БД — обновим вручную.
            if (notationView != null) {
                GameData currentData = notationView.getCurrentGameData();
                if (currentData != null) {
                    startBodyHash = HashUtils.calculateBodyHash(currentData);
                    loadedFullHash = HashUtils.calculateContentHash(currentData);
                }
            }
        } else if (result == noSaveButton) {
            // Синхронизируем хеши с текущим состоянием
            if (notationView != null) {
                GameData currentData = notationView.getCurrentGameData();
                if (currentData != null) {
                    startBodyHash = HashUtils.calculateBodyHash(currentData);
                    loadedFullHash = HashUtils.calculateContentHash(currentData);
                    log.debug("User chose not to save — hashes synced: startBodyHash={}", startBodyHash);
                } else {
                    startBodyHash = 0;
                    loadedFullHash = 0;
                }
            } else {
                startBodyHash = 0;
                loadedFullHash = 0;
            }
        }

        return true;
    }

    private String buildFullPgnForPosition(GameData gameData) {
        StringBuilder sb = new StringBuilder();

        sb.append("[Event \"").append(gameData.event()).append("\"]\n");
        sb.append("[Site \"").append(gameData.site()).append("\"]\n");
        sb.append("[Date \"").append(gameData.date()).append("\"]\n");
        sb.append("[Round \"").append(gameData.round()).append("\"]\n");
        sb.append("[White \"").append(gameData.whitePlayer()).append("\"]\n");
        sb.append("[Black \"").append(gameData.blackPlayer()).append("\"]\n");
        sb.append("[Result \"").append(gameData.result()).append("\"]\n");

        if (gameData.isSetUp() && gameData.fen() != null && !gameData.fen().isEmpty()) {
            sb.append("[SetUp \"1\"]\n");
            sb.append("[FEN \"").append(gameData.fen()).append("\"]\n");
        }

        if (gameData.positionType() != null && !"game".equals(gameData.positionType())) {
            sb.append("[PositionType \"").append(gameData.positionType()).append("\"]\n");
        }

        if (gameData.plyCount() != null && !"?".equals(gameData.plyCount())) {
            sb.append("[PlyCount \"").append(gameData.plyCount()).append("\"]\n");
        }

        sb.append("\n");
        sb.append(gameData.pgn());

        return sb.toString();
    }

    public void showPgnBrowser() {
        PgnBrowserManager manager = PgnBrowserManager.getInstance();

        if (manager.getBrowserCount() > 0) {
            Collection<PgnFileBrowser> browsers = manager.getAllBrowsers();
            if (!browsers.isEmpty()) {
                browsers.iterator().next().showWindow();
            }
            return;
        }

        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle(lang.get(LanguageKeys.MENU_FILE_OPEN_PGN));
        fileChooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("PGN files", "*.pgn")
        );
        File file = fileChooser.showOpenDialog(primaryStage);

        if (file != null) {
            loadPgnFile(file);
        }
    }

    public void refreshPgnBrowser() {
        PgnBrowserManager manager = PgnBrowserManager.getInstance();
        PgnFileBrowser activeBrowser = manager.getActiveBrowser();

        if (activeBrowser != null && activeBrowser.isShowing()) {
            // Устанавливаем callback перед обновлением
            activeBrowser.setOnRefreshComplete(() -> showNotification(lang.get(LanguageKeys.MAIN_REFRESHED_MSG)));
            activeBrowser.refresh();
        } else {
            showNotification(lang.get(LanguageKeys.MAIN_NO_ACTIVE_BROWSER_MSG));
        }
    }

    public void closePgnBrowser() {
        log.info("Closing all PGN browsers");
        PgnBrowserManager.getInstance().closeAllBrowsers();
    }

    public void savePgnFile(File file) {
        // ========== БЛОКИРУЕМ СОХРАНЕНИЕ В РЕЖИМЕ КНИГИ ==========
        MoveNavigationController navController = boardView.getNavController();
        if (navController != null && navController.getNavigationMode() == NavigationMode.BOOK) {
            showNotification(lang.get(BOOK_MODE_NO_SAVE));
            return;
        }
        log.debug(">>> savePgnFile called with file: {}", file);

        boolean preliminaryIsPosition = isCurrentContextPosition();

        if (file == null) {
            FileChooser fileChooser = new FileChooser();
            fileChooser.setTitle(lang.get(MENU_FILE_SAVE_PGN));
            fileChooser.getExtensionFilters().add(
                    new FileChooser.ExtensionFilter("PGN files", "*.pgn")
            );

            File initialDir = getInitialSaveDirectory(preliminaryIsPosition);
            if (initialDir != null) {
                fileChooser.setInitialDirectory(initialDir);
            }

            file = fileChooser.showSaveDialog(primaryStage);
            if (file == null) return;
        }

        try {
            NotationView nv = getNotationView();
            if (nv == null) {
                showNotification(lang.get(PGN_SAVE_ERROR));
                return;
            }

            SaveGameDialog dialog = new SaveGameDialog(primaryStage, boardView, notationView);
            GameData gameData = dialog.showAndWait();

            if (gameData == null) {
                return;
            }

            boolean finalIsPosition = isPositionGameData(gameData);

            if (notationView != null) {
                notationView.updateGameData(gameData);
            }

            String currentPgn = nv.getCurrentPGN(gameData);
            if (currentPgn == null || currentPgn.isEmpty()) {
                showNotification(lang.get(PGN_SAVE_EMPTY));
                return;
            }

            // 1. Конвертируем Unicode → ASCII
            String plainPgn = convertUnicodeToPlain(currentPgn);

            // 2. Обновляем GameData с конвертированным PGN
            GameData updatedGameData = updateGameDataWithPgn(gameData, plainPgn);

            Path path = file.toPath();

            // 3. Передаем plainPgn в updateIndexAfterSave
            updateIndexAfterSave(path, updatedGameData, plainPgn);
            updateStateAfterSave(updatedGameData);

            // 4. Обновляем соответствующую директорию (позиций или партий)
            updateDirectoryAfterSave(path, finalIsPosition);

            String fileName = file.getName();
            showNotification(lang.get(LanguageKeys.PGN_SAVE_SUCCESS) + fileName);

        } catch (Exception e) {
            showError(lang.get(PGN_SAVE_ERROR), e.getMessage());
        }
    }

    /**
     * Открывает PGN-файл через FileChooser с проверкой несохранённых изменений ДО выбора файла.
     * Используется из горячей клавиши Ctrl+O и из меню File → Open PGN.
     */
    public void openPgnFileWithCheck() {
        if (treeChangeDebounce != null && treeChangeDebounce.getStatus() == Animation.Status.RUNNING) {
            treeChangeDebounce.stop();
            updateCurrentGameData();
        }

        forceStopAndClearEngine();

        // ========== ПРОВЕРКА НЕСОХРАНЁННЫХ ИЗМЕНЕНИЙ ДО ВЫБОРА ФАЙЛА ==========
        if (hasAnyUnsavedChanges()) {
            boolean shouldContinue = showSaveDialogBeforeLoading();
            if (!shouldContinue) {
                log.debug("openPgnFileWithCheck - User cancelled opening PGN file due to unsaved changes");
                return;
            }
        }

        // ========== ВЫБОР ФАЙЛА ==========
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle(lang.get(MENU_FILE_OPEN_PGN));
        fileChooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(lang.get(FILE_FILTER_PGN), "*.pgn")
        );

        // Начальная директория — последняя открытая или bases
        String lastDir = AppPreferences.getLastOpenDirectory();
        if (lastDir != null && !lastDir.isEmpty()) {
            File dir = new File(lastDir);
            if (dir.exists() && dir.isDirectory()) {
                fileChooser.setInitialDirectory(dir);
            } else {
                setDefaultOpenDirectory(fileChooser);
            }
        } else {
            setDefaultOpenDirectory(fileChooser);
        }

        File file = fileChooser.showOpenDialog(primaryStage);
        if (file == null) {
            return;  // пользователь отменил выбор файла
        }

        // ========== СОХРАНЯЕМ ПАПКУ ==========
        if (file.getParent() != null) {
            AppPreferences.saveLastOpenDirectory(file.getParent());
        }

        // ========== ЗАГРУЖАЕМ (проверка уже пройдена, loadPgnFile() не покажет диалог) ==========
        loadPgnFile(file);
    }

    /**
     * Сохраняет текущую позицию как PGN с тегом SetUp/FEN.
     * Используется для вырезания интересных позиций из партии
     * (например, матовых комбинаций) в отдельный файл.
     */
    public void exportPositionToPgn() {
        // ========== 1. ПРОВЕРКА: ЕСТЬ ЛИ ЧТО СОХРАНЯТЬ ==========
        if (boardView == null || boardView.getNavController() == null) {
            showNotification(lang.get(POSITION_EXPORT_NO_BOARD));
            return;
        }

        MoveNavigationController nav = boardView.getNavController();
        ParentNode currentNode = nav.getCurrentNode();

        if (currentNode == null || currentNode.isRoot()) {
            showNotification(lang.get(POSITION_EXPORT_NO_POSITION));
            return;
        }

        // ========== 2. ПРОВЕРКА ЛЕГАЛЬНОСТИ ==========
        if (boardView.isPositionIlLegal()) {
            showError(lang.get(POSITION_EXPORT_ERROR_TITLE),
                    lang.get(ENGINE_ILLEGAL_POSITION_CONTENT));
            return;
        }

        // ========== 3. БЕРЁМ FEN ==========
        String fen = currentNode.getSavedFenAfter();
        if (fen == null || fen.isEmpty()) {
            Board currentBoard = boardView.getCurrentBoard();
            if (currentBoard == null) {
                showNotification(lang.get(POSITION_EXPORT_NO_BOARD));
                return;
            }
            fen = currentBoard.getFen();
        }

        // ========== НОРМАЛИЗУЕМ FEN (сброс счётчиков) ==========
        fen = normalizeFenForExport(fen);

        log.debug("Exporting position, FEN: {}", fen);

        // ========== 4. СНАЧАЛА ВЫБОР ФАЙЛА ==========
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle(lang.get(POSITION_EXPORT_FILE_DIALOG_TITLE));
        fileChooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(lang.get(FILE_FILTER_PGN), "*.pgn")
        );

        // Начальная директория для позиции
        File initialDir = getInitialSaveDirectory(true);
        if (initialDir != null) {
            fileChooser.setInitialDirectory(initialDir);
        }

        // Дефолтное имя файла
        fileChooser.setInitialFileName("position.pgn");

        File file = fileChooser.showSaveDialog(primaryStage);
        if (file == null) {
            return;  // пользователь отменил выбор файла — диалог данных даже не показываем
        }

        // ========== 5. ТЕПЕРЬ ДИАЛОГ С ПРЕДЗАПОЛНЕНИЕМ ==========
        SaveGameDialog dialog = new SaveGameDialog(primaryStage, boardView, notationView);
        dialog.prefillAsPosition(fen);

        GameData gameData = dialog.showAndWait();
        if (gameData == null) {
            return;  // пользователь отменил ввод данных — файл не создаём
        }

        // ========== 6. СОБИРАЕМ PGN ДЛЯ ПОЗИЦИИ ==========
        String pgn = buildPgnForPosition(gameData, fen);
        String plainPgn = convertUnicodeToPlain(pgn);

        Path pgnPath = file.toPath();

        // ========== 7. ОБНОВЛЯЕМ ИНДЕКС И ПАПКУ ПОЗИЦИЙ ==========
        updateIndexAfterSave(pgnPath, gameData, plainPgn);
        updateDirectoryAfterSave(pgnPath, true);

        // ========== 8. УВЕДОМЛЕНИЕ ==========
        showNotification(String.format(lang.get(POSITION_EXPORT_SUCCESS), file.getName()));

        log.info("Position exported to: {} (FEN: {})", file.getName(), fen);
    }

    /**
     * Нормализует FEN для экспорта позиции:
     * - halfMoveClock = 0
     * - fullMoveNumber = 1
     * <p>
     * Это гарантирует, что при последующей загрузке PGN
     * нумерация ходов начнётся с 1, а не с номера хода
     * исходной партии.
     * <p>
     * ВАЖНО: право хода (w/b), рокировки и en passant сохраняются.
     */
    private String normalizeFenForExport(String fen) {
        if (fen == null || fen.isEmpty()) return fen;

        String[] parts = fen.trim().split("\\s+");
        if (parts.length < 6) {
            // Некорректный FEN — возвращаем как есть (лучше не ломать)
            log.warn("Cannot normalize malformed FEN: {}", fen);
            return fen;
        }

        // parts[0] = позиция
        // parts[1] = сторона хода (w/b)
        // parts[2] = рокировки
        // parts[3] = en passant
        // parts[4] = halfMoveClock
        // parts[5] = fullMoveNumber
        return parts[0] + " " + parts[1] + " " + parts[2] + " " + parts[3] + " 0 1";
    }

    /**
     * Собирает PGN-текст для позиции (без ходов, только FEN + теги).
     */
    private String buildPgnForPosition(GameData gameData, String fen) {
        StringBuilder sb = new StringBuilder();

        sb.append("[Event \"").append(sanitizeTag(gameData.event())).append("\"]\n");
        sb.append("[Site \"").append(sanitizeTag(gameData.site())).append("\"]\n");
        sb.append("[Date \"").append(gameData.date()).append("\"]\n");
        sb.append("[Round \"").append(sanitizeTag(gameData.round())).append("\"]\n");
        sb.append("[White \"").append(sanitizeTag(gameData.whitePlayer())).append("\"]\n");
        sb.append("[Black \"").append(sanitizeTag(gameData.blackPlayer())).append("\"]\n");
        sb.append("[Result \"").append(gameData.result()).append("\"]\n");

        if (gameData.eco() != null && !"?".equals(gameData.eco()) && !gameData.eco().isEmpty()) {
            sb.append("[ECO \"").append(gameData.eco()).append("\"]\n");
        }
        if (gameData.opening() != null && !"?".equals(gameData.opening()) && !gameData.opening().isEmpty()) {
            sb.append("[Opening \"").append(sanitizeTag(gameData.opening())).append("\"]\n");
        }
        if (gameData.variation() != null && !"?".equals(gameData.variation()) && !gameData.variation().isEmpty()) {
            sb.append("[Variation \"").append(sanitizeTag(gameData.variation())).append("\"]\n");
        }

        // ========== ГЛАВНОЕ: SETUP + FEN ==========
        sb.append("[SetUp \"1\"]\n");
        sb.append("[FEN \"").append(fen).append("\"]\n");

        // ========== ТИП ПОЗИЦИИ ==========
        String positionType = gameData.positionType();
        if (positionType == null || positionType.isEmpty()) {
            positionType = "position";
        }
        sb.append("[PositionType \"").append(positionType).append("\"]\n");

        sb.append("\n");
        sb.append(gameData.result());  // только результат (нет ходов)
        sb.append("\n");

        return sb.toString();
    }

    /**
     * Убирает двойные кавычки из тегов PGN (защита от некорректного ввода).
     */
    private String sanitizeTag(String value) {
        if (value == null) return "?";
        return value.replace("\"", "'");
    }

    /**
     * Устанавливает папку bases как директорию по умолчанию.
     */
    private void setDefaultOpenDirectory(FileChooser fileChooser) {
        try {
            Path basesPath = AppPreferences.getBasesDirectory();
            if (basesPath != null && Files.exists(basesPath)) {
                fileChooser.setInitialDirectory(basesPath.toFile());
            }
        } catch (Exception e) {
            log.debug("Could not set default open directory: {}", e.getMessage());
        }
    }

    private String convertUnicodeToPlain(String pgn) {
        if (pgn == null || pgn.isEmpty()) return pgn;

        Map<String, String> unicodeToLetter = new HashMap<>();
        unicodeToLetter.put("♔", "K");
        unicodeToLetter.put("♕", "Q");
        unicodeToLetter.put("♖", "R");
        unicodeToLetter.put("♗", "B");
        unicodeToLetter.put("♘", "N");
        unicodeToLetter.put("♙", "P");
        unicodeToLetter.put("♚", "K");
        unicodeToLetter.put("♛", "Q");
        unicodeToLetter.put("♜", "R");
        unicodeToLetter.put("♝", "B");
        unicodeToLetter.put("♞", "N");
        unicodeToLetter.put("♟", "P");

        String result = pgn;
        for (Map.Entry<String, String> entry : unicodeToLetter.entrySet()) {
            result = result.replace(entry.getKey(), entry.getValue());
        }
        return result;
    }

    /**
     * Обновляет GameData с конвертированным PGN
     */
    private GameData updateGameDataWithPgn(GameData original, String plainPgn) {
        if (original == null) return null;

        return new GameData(
                original.whitePlayer(),
                original.blackPlayer(),
                original.result(),
                original.whiteElo(),
                original.blackElo(),
                original.event(),
                original.site(),
                original.round(),
                original.subround(),
                original.date(),
                original.eco(),
                original.opening(),
                original.variation(),
                original.annotator(),
                original.whiteTeam(),
                original.blackTeam(),
                original.source(),
                original.whiteFideId(),
                original.blackFideId(),
                original.timeControl(),
                original.plyCount(),
                plainPgn,  // ← обновленный PGN
                original.fen(),
                original.isSetUp(),
                original.positionType(),
                original.deleted()
        );
    }

    /**
     * Обновляет индекс после сохранения партии
     *
     * @param pgnPath  путь к PGN файлу
     * @param gameData данные партии
     * @param plainPgn конвертированный PGN (ASCII)
     */
    private void updateIndexAfterSave(Path pgnPath, GameData gameData, String plainPgn) {
        try {
            PgnIndexManager indexManager = new PgnIndexManager();
            Path indexPath = indexManager.getIndexPath(pgnPath);

            if (!Files.exists(pgnPath)) {
                Files.createFile(pgnPath);
                log.debug("Created new PGN file: {}", pgnPath);
            }

            String year = gameData.date() != null
                    ? String.valueOf(gameData.date().getYear())
                    : "";

            // ========== ПРОВЕРЯЕМ СУЩЕСТВОВАНИЕ ИНДЕКСА ==========
            if (Files.exists(indexPath)) {
                // ========== ИНДЕКС ЕСТЬ — БЫСТРЫЙ ПУТЬ ==========
                updateExistingIndex(indexManager, pgnPath, gameData, plainPgn, year);
                // браузер обновляется инкрементально (onEntryAppended) внутри updateExistingIndex;
                // полная перезагрузка индекса здесь не нужна
            } else {
                // ========== ИНДЕКСА НЕТ — ПОЛНАЯ ИНДЕКСАЦИЯ С ПРОГРЕССОМ ==========
                log.debug("No index found for {}, running FULL indexing with progress", pgnPath);
                fullIndexingWithProgress(pgnPath, plainPgn);
            }

        } catch (Exception e) {
            log.error("Failed to update index after save: {}", pgnPath, e);
        }
    }

    /**
     * Полная индексация с отображением прогресса.
     * Запускается в отдельном потоке, прогресс обновляется через Platform.runLater().
     */
    private void fullIndexingWithProgress(Path pgnPath, String plainPgn) {
        // 1. Пишем партию
        try {
            try (PgnFileEditor editor = new PgnFileEditor(pgnPath, null)) {
                editor.appendGame(plainPgn, 1);
            }
        } catch (IOException e) {
            log.error("Failed to append game before indexing", e);
            showError(lang.get(PGN_SAVE_ERROR), e.getMessage());
            return;
        }

        // 2. Освобождаем mmap, если браузер открыт
        releaseBrowserIndexIfOpen(pgnPath);

        // 3. Прогресс-диалог
        Platform.runLater(() -> {
            progressDialog = new IndexingProgressDialog();
            progressDialog.setTitle(lang.get(LanguageKeys.MAIN_INDEXING_TITLE_MSG));
            progressDialog.show();
        });

        // 4. Поток индексации
        new Thread(() -> {
            try {
                PgnIndexingFacade facade = new PgnIndexingFacade();
                PgnIndex fullIndex = facade.indexFile(pgnPath, progress ->
                        Platform.runLater(() -> {
                            if (progressDialog != null) progressDialog.updateProgress(progress);
                        })
                );

                Platform.runLater(() -> {
                    if (progressDialog != null) {
                        progressDialog.close();
                        progressDialog = null;
                    }
                    showNotification(String.format(
                            lang.get(LanguageKeys.MAIN_INDEXING_COMPLETE),
                            fullIndex.getGameCount(), fullIndex.getActiveCount()
                    ));
                    refreshBrowserForPath(pgnPath);  // уже есть
                });

            } catch (IOException e) {
                log.error("Full indexing failed", e);
                Platform.runLater(() -> {
                    if (progressDialog != null) {
                        progressDialog.close();
                        progressDialog = null;
                    }
                    showError(lang.get(LanguageKeys.MAIN_INDEXING_ERROR_MSG), e.getMessage());
                });
            }
        }).start();
    }

    /**
     * Обновляет браузер для указанного пути.
     */
    private void refreshBrowserForPath(Path pgnPath) {
        PgnBrowserManager browserManager = PgnBrowserManager.getInstance();
        PgnFileBrowser browser = browserManager.getBrowser(pgnPath);
        if (browser != null && browser.isShowing()) {
            browser.refresh(false);
        }
    }

    /**
     * Обновляет существующий индекс (быстрый путь).
     */
    private void updateExistingIndex(PgnIndexManager indexManager, Path pgnPath,
                                     GameData gameData, String plainPgn, String year) throws IOException {

        int newId = indexManager.nextId(pgnPath);

        GameIndexEntry newEntry;
        try (PgnFileEditor editor = new PgnFileEditor(pgnPath, null)) {
            newEntry = editor.appendGame(plainPgn, newId);
        }

        newEntry.setWhite(gameData.whitePlayer());
        newEntry.setBlack(gameData.blackPlayer());
        newEntry.setEco(gameData.eco());
        newEntry.setResult(gameData.result());
        newEntry.setYear(year);
        newEntry.setEvent(gameData.event());
        newEntry.setSite(gameData.site());
        newEntry.setOpening(gameData.opening());
        newEntry.setVariation(gameData.variation());
        newEntry.setPlyCount(parsePlyCount(gameData.plyCount()));
        newEntry.setWhiteElo(LightGameEntry.normalizeElo(gameData.whiteElo()));
        newEntry.setBlackElo(LightGameEntry.normalizeElo(gameData.blackElo()));
        newEntry.setHash(HashUtils.hashString(plainPgn));

        indexManager.appendEntry(pgnPath, newEntry);

        PgnBrowserManager manager = PgnBrowserManager.getInstance();
        if (manager.isFileOpened(pgnPath)) {
            PgnFileBrowser browser = manager.getBrowser(pgnPath);
            if (browser != null && browser.isShowing()) {
                browser.onEntryAppended(newEntry);
            }
        }
        log.debug("Index updated (append): added game ID {}", newId);
    }

    public void loadNextGameFromBrowser() {
        PgnBrowserManager manager = PgnBrowserManager.getInstance();
        PgnFileBrowser active = manager.getActiveBrowser();

        if (active != null && active.hasGames()) {
            log.debug("F11 -> next game from active browser ");
            active.loadNextGame();
        } else {
            log.debug("F11:not active browser or games");
        }
    }

    public void loadPreviousGameFromBrowser() {
        PgnBrowserManager manager = PgnBrowserManager.getInstance();
        PgnFileBrowser active = manager.getActiveBrowser();

        if (active != null && active.hasGames()) {
            log.debug("Ctrl+F11 -> previous game from active browser ");
            active.loadPreviousGame();
        } else {
            log.debug("Ctrl+F11: not active browser or games");
        }
    }

    private void showSaveDialogBeforeNewGameWithCallback(Runnable onComplete) {
        if (!hasAnyUnsavedChanges()) {
            if (onComplete != null) {
                onComplete.run();
            }
            return;
        }

        // ========== ПЕРВЫЙ ДИАЛОГ (Stage) ==========
        Stage dialogStage = new Stage();
        dialogStage.initModality(Modality.WINDOW_MODAL);
        dialogStage.initOwner(primaryStage);
        dialogStage.setTitle(lang.get(SAVE_GAME_TITLE));
        dialogStage.setResizable(false);

        VBox content = new VBox(15);
        content.setPadding(new Insets(20));
        content.setAlignment(Pos.CENTER);

        Label header = new Label(lang.get(SAVE_GAME_HEADER));
        header.setStyle("-fx-font-size: 14px; -fx-font-weight: bold;");

        Label message = new Label(lang.get(SAVE_GAME_CONTENT));
        message.setWrapText(true);

        Button saveButton = new Button(lang.get(SAVE_GAME_SAVE));
        saveButton.setStyle("-fx-background-color: #2e8b57; -fx-text-fill: white;");
        saveButton.setOnAction(e -> {
            dialogStage.close();

            Platform.runLater(() -> {
                boolean saved = saveGameWithChoice();
                if (saved) {
                    if (onComplete != null) onComplete.run();
                }
                // Если отменил сохранение — окно не закрываем, onComplete не вызываем
            });
        });

        Button noSaveButton = new Button(lang.get(SAVE_GAME_DONT_SAVE));
        noSaveButton.setStyle("-fx-background-color: #8b0000; -fx-text-fill: white;");
        noSaveButton.setOnAction(e -> {
            // ========== СИНХРОНИЗИРУЕМ ХЕШИ ==========
            if (notationView != null) {
                GameData currentData = notationView.getCurrentGameData();
                if (currentData != null) {
                    startBodyHash = HashUtils.calculateBodyHash(currentData);
                    loadedFullHash = HashUtils.calculateContentHash(currentData);
                } else {
                    startBodyHash = 0;
                    loadedFullHash = 0;
                }
            } else {
                startBodyHash = 0;
                loadedFullHash = 0;
            }
            isSetupPositionUnsaved = false;
            isCommentsClearedUnsaved = false;
            dialogStage.close();
            if (onComplete != null) onComplete.run();
        });

        Button cancelButton = new Button(lang.get(SAVE_GAME_CANCEL));
        cancelButton.setStyle("-fx-background-color: #666; -fx-text-fill: white;");
        cancelButton.setOnAction(e -> dialogStage.close());

        HBox buttons = new HBox(10);
        buttons.setAlignment(Pos.CENTER);
        buttons.getChildren().addAll(saveButton, noSaveButton, cancelButton);

        content.getChildren().addAll(header, message, buttons);
        Scene scene = new Scene(content);
        dialogStage.setScene(scene);

        // ========== ПРИНУДИТЕЛЬНЫЙ ПОКАЗ ПОВЕРХ ==========
        dialogStage.setOnShown(e -> {
            dialogStage.toFront();
            dialogStage.requestFocus();
        });

        dialogStage.showAndWait();
    }

    private void showSaveDialogBeforeNewGame() {
        if (!hasAnyUnsavedChanges()) {
            boardView.resetGame();
            if (notationView != null) {
                notationView.clearGameData();
            }
            startBodyHash = 0;
            loadedFullHash = 0;
            return;
        }

        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(lang.get(SAVE_GAME_TITLE));
        alert.setHeaderText(lang.get(SAVE_GAME_HEADER));
        alert.setContentText(lang.get(SAVE_GAME_CONTENT));

        ButtonType saveButton = new ButtonType(lang.get(SAVE_GAME_SAVE));
        ButtonType noSaveButton = new ButtonType(lang.get(SAVE_GAME_DONT_SAVE));
        ButtonType cancelButton = new ButtonType(lang.get(SAVE_GAME_CANCEL), ButtonBar.ButtonData.CANCEL_CLOSE);

        alert.getButtonTypes().setAll(saveButton, noSaveButton, cancelButton);

        ButtonType response = alert.showAndWait().orElse(cancelButton);

        if (response == cancelButton) {
            return;  // отмена — ничего не делаем
        }

        if (response == noSaveButton) {
            // Не сохранять — сбрасываем и всё
            boardView.resetGame();
            if (notationView != null) {
                notationView.clearGameData();
            }
            startBodyHash = 0;
            loadedFullHash = 0;
            isSetupPositionUnsaved = false;
            isCommentsClearedUnsaved = false;
            return;
        }

        // ========== SAVE: СНАЧАЛА СПРАШИВАЕМ «КУДА» ==========
        boolean saved = saveGameWithChoice();  // ← новый метод, порядок правильный

        if (!saved) {
            // Пользователь отменил сохранение (на любом этапе) — НЕ сбрасываем игру
            return;
        }

        // Сохранение прошло успешно — сбрасываем игру
        boardView.resetGame();
        if (notationView != null) {
            notationView.clearGameData();
        }
        startBodyHash = 0;
        loadedFullHash = 0;
        isSetupPositionUnsaved = false;
        isCommentsClearedUnsaved = false;
    }

    /**
     * Спрашивает, куда сохранять (PGN-файл или база),
     * и выполняет сохранение с правильным порядком диалогов:
     * PGN: FileChooser → SaveGameDialog → сохранение
     * База: SaveGameDialog → сохранение
     *
     * @return true если сохранение прошло успешно, false если пользователь отменил
     * на любом этапе
     */
    private boolean saveGameWithChoice() {
        Alert choiceDialog = new Alert(Alert.AlertType.CONFIRMATION);
        choiceDialog.setTitle(lang.get(LanguageKeys.MAIN_SAVE_GAME_CHOICE_TITLE));
        choiceDialog.setHeaderText(lang.get(LanguageKeys.MAIN_SAVE_GAME_CHOICE_HEADER));
        choiceDialog.setContentText(lang.get(LanguageKeys.MAIN_SAVE_GAME_CHOICE_CONTENT));

        ButtonType pgnButton = new ButtonType(lang.get(LanguageKeys.MAIN_SAVE_TO_PGN_FILE));
        ButtonType dbButton = new ButtonType(lang.get(LanguageKeys.MAIN_SAVE_TO_DATABASE));
        ButtonType cancelButton = new ButtonType(lang.get(LanguageKeys.MAIN_SAVE_CANCEL),
                ButtonBar.ButtonData.CANCEL_CLOSE);

        choiceDialog.getButtonTypes().setAll(pgnButton, dbButton, cancelButton);

        ButtonType choice = choiceDialog.showAndWait().orElse(cancelButton);

        if (choice == cancelButton) {
            return false;
        }

        if (choice == pgnButton) {
            return saveToPgnFileWithCorrectOrder();
        }

        if (choice == dbButton) {
            return saveToDatabaseWithDialog();
        }

        return false;
    }

    /**
     * Сохраняет партию в PGN-файл с правильным порядком:
     * FileChooser → SaveGameDialog → запись.
     *
     * @return true если сохранено, false если отменено на любом этапе
     */
    private boolean saveToPgnFileWithCorrectOrder() {
        // ========== ПРОВЕРКА РЕЖИМА ==========
        MoveNavigationController navController = boardView.getNavController();
        if (navController != null && navController.getNavigationMode() == NavigationMode.BOOK) {
            showNotification(lang.get(BOOK_MODE_NO_SAVE));
            return false;
        }

        // ========== 1. FILECHOOSER ==========
        boolean preliminaryIsPosition = isCurrentContextPosition();

        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle(lang.get(LanguageKeys.MAIN_SAVE_PGN_FILE_TITLE));
        fileChooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("PGN files", "*.pgn")
        );

        File initialDir = getInitialSaveDirectory(preliminaryIsPosition);
        if (initialDir != null) {
            fileChooser.setInitialDirectory(initialDir);
        }

        if (!preliminaryIsPosition) {
            PgnBrowserManager manager = PgnBrowserManager.getInstance();
            PgnFileBrowser activeBrowser = manager.getActiveBrowser();
            if (activeBrowser != null && activeBrowser.isShowing()) {
                Path currentPath = activeBrowser.getPgnPath();
                if (currentPath != null) {
                    File defaultFile = currentPath.toFile();
                    if (defaultFile.exists()) {
                        if (fileChooser.getInitialDirectory() == null && defaultFile.getParentFile() != null) {
                            fileChooser.setInitialDirectory(defaultFile.getParentFile());
                        }
                        fileChooser.setInitialFileName(defaultFile.getName());
                    }
                }
            }
        }

        File selectedFile = fileChooser.showSaveDialog(primaryStage);
        if (selectedFile == null) {
            return false;  // отмена — данные даже не спрашивали
        }

        // ========== 2. ДИАЛОГ ДАННЫХ ==========
        SaveGameDialog dialog = new SaveGameDialog(primaryStage, boardView, notationView);
        GameData gameData = dialog.showAndWait();
        if (gameData == null) {
            return false;  // отмена — файл не создаём
        }

        boolean finalIsPosition = isPositionGameData(gameData);

        // ========== 3. СОХРАНЕНИЕ ==========
        try {
            Path pgnPath = selectedFile.toPath();

            String pgnContent = gameData.pgn();
            if (pgnContent == null || pgnContent.isEmpty() || containsUnicode(pgnContent)) {
                NotationView nv = getNotationView();
                if (nv != null) {
                    String currentPgn = nv.getCurrentPGN(gameData);
                    if (currentPgn != null && !currentPgn.isEmpty()) {
                        pgnContent = currentPgn;
                    }
                }
            }

            String plainPgn = convertUnicodeToPlain(pgnContent);
            GameData updatedGameData = updateGameDataWithPgn(gameData, plainPgn);

            updateIndexAfterSave(pgnPath, updatedGameData, plainPgn);
            updateStateAfterSave(updatedGameData);
            updateDirectoryAfterSave(pgnPath, finalIsPosition);

            showNotification(String.format(lang.get(LanguageKeys.MAIN_GAME_SAVED_FILE),
                    selectedFile.getName()));
            return true;

        } catch (Exception e) {
            log.error("Failed to save to PGN file", e);
            showError(lang.get(LanguageKeys.PGN_SAVE_ERROR), e.getMessage());
            return false;
        }
    }

    /**
     * Сохраняет партию в базу данных с диалогом данных.
     *
     * @return true если сохранено, false если отменено или ошибка
     */
    private boolean saveToDatabaseWithDialog() {
        if (pgnService == null) {
            showNotification(lang.get(LanguageKeys.MAIN_DB_NOT_INITIALIZED_MSG));
            return false;
        }

        SaveGameDialog dialog = new SaveGameDialog(primaryStage, boardView, notationView);
        GameData gameData = dialog.showAndWait();
        if (gameData == null) {
            return false;
        }

        try {
            pgnService.saveGame(gameData);
            updateStateAfterSave(gameData);
            showNotification(lang.get(LanguageKeys.MAIN_GAME_SAVED_TO_DB));
            return true;
        } catch (PgnException e) {
            log.error("Failed to save to database", e);
            showError(lang.get(LanguageKeys.PGN_SAVE_ERROR), e.getMessage());
            return false;
        }
    }

    /**
     * Обновляет состояние после успешного сохранения партии
     */
    private void updateStateAfterSave(GameData gameData) {
        if (gameData == null) return;

        // Обновляем хеши
        startBodyHash = HashUtils.calculateBodyHash(gameData);
        loadedFullHash = HashUtils.calculateContentHash(gameData);
        loadedGameHash = HashUtils.calculateContentHash(gameData);

        // ========== РАССТАНОВКА СОХРАНЕНА ==========
        isSetupPositionUnsaved = false;
        log.debug("updateStateAfterSave: setup position saved");

        isCommentsClearedUnsaved = false;
        // Обновляем нотацию
        if (notationView != null) {
            notationView.updateGameData(gameData);
        }
    }

    /**
     * Проверяет, содержит ли строка Unicode шахматные символы
     */
    private boolean containsUnicode(String pgn) {
        if (pgn == null || pgn.isEmpty()) return false;
        return pgn.contains("♔") || pgn.contains("♕") || pgn.contains("♖") ||
                pgn.contains("♗") || pgn.contains("♘") || pgn.contains("♙") ||
                pgn.contains("♚") || pgn.contains("♛") || pgn.contains("♜") ||
                pgn.contains("♝") || pgn.contains("♞") || pgn.contains("♟");
    }

    private int parsePlyCount(String plyCount) {
        if (plyCount == null || plyCount.isEmpty()) return 0;
        try {
            return Integer.parseInt(plyCount);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void updateLoadedGameHash(GameData gameData) {
        if (gameData != null) {
            loadedGameHash = HashUtils.calculateContentHash(gameData);
        } else {
            loadedGameHash = 0;
        }
    }

    private void updateGameHashes(GameData gameData) {
        if (gameData == null) {
            startBodyHash = 0;
            loadedFullHash = 0;
            return;
        }

        startBodyHash = HashUtils.calculateBodyHash(gameData);
        loadedFullHash = HashUtils.calculateContentHash(gameData);

        log.trace("updateGameHashes: startBodyHash={}, loadedFullHash={}",
                startBodyHash, loadedFullHash);
    }

    /**
     * Возвращает true, если есть ЛЮБЫЕ несохранённые изменения:
     * - ходы в текущей партии (hasBodyChanges)
     * - расстановка, которую пользователь сделал сам и не сохранял
     */
    private boolean hasAnyUnsavedChanges() {
        if (boardView.getNavController() != null
                && boardView.getNavController().getNavigationMode() == NavigationMode.BOOK) {
            return false;
        }

        boolean body = hasBodyChanges();
        boolean setup = isSetupPositionUnsaved;
        boolean comments = isCommentsClearedUnsaved;   // ← добавить

        log.debug("hasAnyUnsavedChanges: body={}, setupUnsaved={}, commentsCleared={}",
                body, setup, comments);
        return body || setup || comments;
    }

    private boolean hasBodyChanges() {
        if (notationView == null) {
            log.debug("hasBodyChanges: notationView is null");
            return false;
        }

        // ========== В BOOK РЕЖИМЕ НЕ ПРОВЕРЯЕМ PGN ИЗМЕНЕНИЯ ==========
        if (boardView.getNavController() != null && boardView.getNavController().getNavigationMode() == NavigationMode.BOOK) {
            return false;
        }

        GameData currentData = notationView.getCurrentGameData();
        if (currentData == null) {
            log.debug("hasBodyChanges: currentData is null");
            return false;
        }

        int currentBodyHash = HashUtils.calculateBodyHash(currentData);
        boolean hasChanges = currentBodyHash != startBodyHash;

        log.debug("hasBodyChanges: startBodyHash={}, currentBodyHash={}, hasChanges={}",
                startBodyHash, currentBodyHash, hasChanges);

        return hasChanges;
    }

    public void updateCurrentGameData() {
        if (notationView == null) return;
        if (notationView.isLargeTree()) {
            // getCurrentPGN() = traverseForPgn по 220k узлов + 1,5 МБ строки на каждое
            // изменение дерева. Для книги PGN уже есть в currentGameData (из файла).
            log.debug("updateCurrentGameData skipped: large tree ({} nodes)",
                    notationView.getTreeNodeCount());
            return;
        }

        GameData currentData = notationView.getCurrentGameData();
        if (currentData == null) {
            log.debug("updateCurrentGameData: creating new GameData for fresh game");
            currentData = notationView.createDefaultGameData();
        }

        // Актуальный PGN из дерева (с вариантами)
        String freshPgn = notationView.getCurrentPGN();
        if (freshPgn == null || freshPgn.isEmpty()) {
            log.debug("updateCurrentGameData: freshPgn is empty, skipping");
            return;
        }

        // Собираем новый GameData, меняем ТОЛЬКО pgn
        GameData updated = new GameData(
                currentData.whitePlayer(),
                currentData.blackPlayer(),
                currentData.result(),
                currentData.whiteElo(),
                currentData.blackElo(),
                currentData.event(),
                currentData.site(),
                currentData.round(),
                currentData.subround(),
                currentData.date(),
                currentData.eco(),
                currentData.opening(),
                currentData.variation(),
                currentData.annotator(),
                currentData.whiteTeam(),
                currentData.blackTeam(),
                currentData.source(),
                currentData.whiteFideId(),
                currentData.blackFideId(),
                currentData.timeControl(),
                currentData.plyCount(),
                freshPgn,                 // ← обновили только это
                currentData.fen(),
                currentData.isSetUp(),
                currentData.positionType(),
                currentData.deleted()
        );

        notationView.updateGameData(updated);
    }

    public void setupPosition() {

        // ========== ОСТАНАВЛИВАЕМ АНАЛИЗ ПЕРЕД РАССТАНОВКОЙ ==========
        forceStopAndClearEngine();

        if (treeChangeDebounce != null && treeChangeDebounce.getStatus() == Animation.Status.RUNNING) {
            treeChangeDebounce.stop();
            updateCurrentGameData();
        }

        // ========== ПРОВЕРКА НЕСОХРАНЁННЫХ ИЗМЕНЕНИЙ ==========
        if (hasAnyUnsavedChanges()) {
            boolean shouldContinue = showSaveDialogBeforeLoading();
            if (!shouldContinue) {
                log.debug("User cancelled setup position due to unsaved changes");
                return;
            }
        }

        PositionSetupDialog dialog = new PositionSetupDialog(primaryStage, boardView.getCurrentBoard());
        Board newBoard = dialog.showAndWait();

        if (newBoard != null) {
            Side sideToMove = newBoard.getSideToMove();
            boolean startWithBlack = (sideToMove == Side.BLACK);

            boardView.setupNewPosition(newBoard, startWithBlack);

            if (notationView != null) {
                // 1. Очищаем старые данные
                notationView.clearGameData();

                String fen = newBoard.getFen();

                // 2. Создаём новую GameData с правильными именами и номером хода
                GameData newData = new GameData(
                        lang.get(LanguageKeys.DEFAULT_PLAYER_NAME),  // White
                        lang.get(LanguageKeys.DEFAULT_PLAYER_NAME),  // Black
                        "*",  // Result
                        "?", "?",  // Elo
                        "Kletka Game",  // Event
                        "?", "?", "?",  // Site, Round, Subround
                        LocalDate.now(),  // Date
                        "?", "?", "?",  // Eco, Opening, Variation
                        "?", "?", "?",  // Annotator, WhiteTeam, BlackTeam
                        "?", "?", "?",  // Source, WhiteFideId, BlackFideId
                        "?",  // TimeControl
                        "0",  // PlyCount
                        "",   // PGN (пустой)
                        fen,  // FEN
                        true, // IsSetUp
                        "position",  // PositionType
                        false // Deleted
                );

                // 3. Обновляем NotationView
                notationView.updateGameData(newData);
                notationView.refreshDisplay();

                // 4. Сбрасываем хеши
                startBodyHash = 0;
                loadedFullHash = 0;
                loadedGameHash = 0;
                isSetupPositionUnsaved = true;
                isCommentsClearedUnsaved = false;
                log.debug("setupPosition: marked as unsaved");
            }

            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle(lang.get(NOTIFICATION_INFO));
            alert.setHeaderText(null);
            alert.setContentText(lang.get(POSITION_SET_SUCCESS,
                    startWithBlack ? lang.get(GAME_BLACK).toLowerCase() : lang.get(GAME_WHITE).toLowerCase()));
            alert.showAndWait();

            // ========== ОБНОВЛЯЕМ ПОЗИЦИЮ В ПАНЕЛИ АНАЛИЗА ==========
            if (boardView.getAnalysisPanel() != null) {
                boardView.getAnalysisPanel().onPositionChanged();
            }
        }
    }

    private void initEngine() {
        if (engineManager.isEngineRunning()) {
            return;
        }

        String savedPath = AppPreferences.getEnginePath();

        if (savedPath != null && !savedPath.isEmpty()) {
            File engineFile = new File(savedPath);
            if (engineFile.exists()) {
                try {
                    engineManager.startEngine(savedPath);
                    log.debug("Engine started from saved path: {}", savedPath);
                    return;
                } catch (IOException e) {
                    log.error("Failed to start engine from saved path: {}", e.getMessage());
                    // НЕ СБРАСЫВАЕМ НАСТРОЙКИ ПРИ ОДНОЙ ОШИБКЕ!
                    // Просто показываем диалог настройки
                }
            } else {
                log.warn("Engine file not found at: {}, will show setup dialog", savedPath);
                // НЕ СБРАСЫВАЕМ НАСТРОЙКИ СРАЗУ!
                // Даем пользователю шанс указать новый путь
            }
        }

        // Показываем диалог только если движок не запущен
        showEngineSetupDialog();
    }

    private void showEngineSetupDialog() {
        Platform.runLater(() -> {
            Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
            alert.setTitle(lang.get(ENGINE_SETUP_TITLE));
            alert.setHeaderText(lang.get(ENGINE_SETUP_HEADER));
            alert.setContentText(lang.get(ENGINE_SETUP_CONTENT));

            ButtonType setupButton = new ButtonType(lang.get(ENGINE_SETUP_BUTTON), ButtonBar.ButtonData.OK_DONE);
            ButtonType laterButton = new ButtonType(lang.get(ENGINE_SETUP_LATER), ButtonBar.ButtonData.CANCEL_CLOSE);

            alert.getButtonTypes().setAll(setupButton, laterButton);

            alert.showAndWait().ifPresent(response -> {
                if (response == setupButton) {
                    EngineSetupDialog dialog = new EngineSetupDialog(primaryStage);
                    String enginePath = dialog.showAndWait();

                    if (enginePath != null && !enginePath.isEmpty()) {
                        try {
                            engineManager.startEngine(enginePath);
                            AppPreferences.saveEnginePath(enginePath);
                            showNotification(lang.get(ENGINE_SETUP_SUCCESS));
                        } catch (IOException e) {
                            showError(lang.get(ENGINE_SETUP_ERROR_TITLE),
                                    lang.get(ENGINE_SETUP_ERROR_CONTENT) + ": " + e.getMessage());
                        }
                    }
                }
            });
        });
    }

    public void configureEngine() {
        if (engineManager != null && engineManager.isEngineRunning()) {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
            confirm.setTitle(lang.get(ENGINE_SWITCH_TITLE));
            confirm.setHeaderText(lang.get(ENGINE_SWITCH_HEADER));
            confirm.setContentText(lang.get(ENGINE_SWITCH_CONTENT));

            if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
                return;
            }
            engineManager.stopEngine();
        }

        EngineSetupDialog dialog = new EngineSetupDialog(primaryStage);
        String enginePath = dialog.showAndWait();

        if (enginePath != null && !enginePath.isEmpty()) {
            try {
                assert engineManager != null;
                engineManager.startEngine(enginePath);
                AppPreferences.saveEnginePath(enginePath);
                showNotification(lang.get(ENGINE_SWITCH_SUCCESS));
            } catch (IOException e) {
                showError(lang.get(ENGINE_SETUP_ERROR_TITLE),
                        lang.get(ENGINE_SETUP_ERROR_CONTENT) + ": " + e.getMessage());
            }
        }
    }

    public void analyzePosition() {
        if (engineManager == null || !engineManager.isEngineRunning()) {
            showNotification(lang.get(ENGINE_NOT_RUNNING));
            return;
        }

        // ========== ПРОВЕРКА ЛЕГАЛЬНОСТИ ==========
        if (boardView.isPositionIlLegal()) {
            showNotification(lang.get(ENGINE_ILLEGAL_POSITION_CONTENT));
            return;
        }

        Board currentBoard = boardView.getCurrentBoard();
        engineManager.sendPosition(currentBoard);

        engineManager.getBestMoveAsync(3000).thenAccept(bestMoveUci -> Platform.runLater(() -> {
            try {
                Move bestMove = engineManager.convertUciToMove(bestMoveUci);
                String message = String.format(lang.get(ANALYSIS_BEST_MOVE),
                        bestMoveUci,
                        bestMove.getFrom() + "->" + bestMove.getTo());
                showInfo(lang.get(ANALYSIS_TITLE), message);
            } catch (Exception e) {
                showError(lang.get(ANALYSIS_ERROR_TITLE),
                        lang.get(ANALYSIS_ERROR_CONTENT) + ": " + bestMoveUci);
            }
        })).exceptionally(throwable -> {
            Platform.runLater(() -> showError(lang.get(ANALYSIS_ERROR_TITLE), throwable.getMessage()));
            return null;
        });
    }

    public void showShortcuts() {
        // Берем готовую строку из языковых файлов (уже содержит все разделы)
        String shortcuts = lang.get(SHORTCUTS_CONTENT);
        showInfo(lang.get(SHORTCUTS_TITLE), shortcuts);
    }

    public void showAboutDialog() {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle(lang.get(ABOUT_TITLE));

        VBox content = new VBox(15);
        content.setAlignment(Pos.CENTER);
        content.setPadding(new Insets(20));

        // Logo
        Group logo = LogoGenerator.createLogo(300, 225);
        content.getChildren().add(logo);

        // About text
        String version = getVersion();

        // ========== ВЕРСИЯ STOCKFISH ==========
        String engineVersionText = getEngineVersionLabel();

        String aboutText = String.format(lang.get(ABOUT_CONTENT), version, engineVersionText);

        Label infoLabel = new Label(aboutText);
        infoLabel.setWrapText(true);
        infoLabel.setStyle("-fx-font-size: 12px;");
        content.getChildren().add(infoLabel);

        // ========== ССЫЛКИ ==========
        HBox linksBox = new HBox(20);
        linksBox.setAlignment(Pos.CENTER);
        linksBox.setPadding(new Insets(10, 0, 0, 0));

        Hyperlink websiteLink = createAboutLink(
                lang.get(ABOUT_WEBSITE_LINK),
                "https://andreykhrypach.github.io/Kletka/"
        );
        Hyperlink githubLink = createAboutLink(
                lang.get(ABOUT_GITHUB_LINK),
                "https://github.com/AndreyKhrypach/Kletka"
        );
        Hyperlink licenseLink = createAboutLink(
                lang.get(ABOUT_LICENSE_LINK),
                "https://www.gnu.org/licenses/gpl-3.0.html"
        );

        Hyperlink privacyLink = createAboutLink(
                lang.get(ABOUT_PRIVACY_LINK),
                "https://andreykhrypach.github.io/Kletka/privacy.html"
        );

        linksBox.getChildren().addAll(websiteLink, githubLink, licenseLink, privacyLink);
        content.getChildren().add(linksBox);

        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.showAndWait();
    }

    /**
     * Создаёт Hyperlink для диалога About.
     * Открывает URL в системном браузере при клике.
     */
    private Hyperlink createAboutLink(String text, String url) {
        Hyperlink link = new Hyperlink(text);
        link.setStyle("-fx-font-size: 12px;");
        link.setOnAction(e -> {
            try {
                HostServices hs = KletkaGui.hostServices();
                if (hs != null) {
                    hs.showDocument(url);
                } else {
                    // Fallback
                    Desktop.getDesktop().browse(URI.create(url));
                }
            } catch (Exception ex) {
                log.warn("Failed to open link: {}", url, ex);
            }
        });
        return link;
    }

    /**
     * Возвращает строку для отображения версии движка в диалоге "О программе".
     * Если движок запущен — показывает его название (например, "Stockfish 16.1"),
     * иначе — сообщение "Stockfish не установлен".
     */
    private String getEngineVersionLabel() {
        String engineVersion = null;

        if (engineManager != null && engineManager.isEngineRunning()) {
            engineVersion = engineManager.getEngineVersion();
        }

        if (engineVersion == null || engineVersion.isEmpty()) {
            return lang.get(ABOUT_ENGINE_NOT_INSTALLED);
        }

        return String.format(lang.get(ABOUT_ENGINE_VERSION), engineVersion);
    }

    /**
     * Открывает диалог выбора Polyglot книги
     */
    public void openPolyglotBook() {
        if (isBookPgnBusy()) return;

        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle(lang.get(LanguageKeys.MENU_BOOKS_LOAD));
        fileChooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Polyglot Book", "*.bin")
        );

        // Устанавливаем начальную директорию
        String bookDir = AppPreferences.getBookDirectory();
        if (bookDir != null && !bookDir.isEmpty()) {
            File dir = new File(bookDir);
            if (dir.exists() && dir.isDirectory()) {
                fileChooser.setInitialDirectory(dir);
            }
        }

        File file = fileChooser.showOpenDialog(primaryStage);
        if (file != null) {
            // Сохраняем директорию
            AppPreferences.saveBookDirectory(file.getParent());
            loadPolyglotBook(file);
        }
    }

    /**
     * Загружает Polyglot книгу
     */
    public void loadPolyglotBook(File bookFile) {
        if (isBookPgnBusy()) return;

        if (bookFile == null) {
            return;
        }

        forceStopAndClearEngine();

        if (!handleLoadedBookBeforeAction()) return;

        if (treeChangeDebounce != null && treeChangeDebounce.getStatus() == Animation.Status.RUNNING) {
            treeChangeDebounce.stop();
            updateCurrentGameData();
        }

        try {
            // Проверяем изменения в текущей партии
            if (hasAnyUnsavedChanges()) {
                boolean shouldContinue = showSaveDialogBeforeLoading();
                if (!shouldContinue) {
                    return;
                }
            }

            BookManager bookManager = BookManager.getInstance();
            boolean loaded = bookManager.loadBook(bookFile.toPath());

            if (!loaded) {
                showNotification(lang.get(LanguageKeys.BOOK_LOAD_ERROR));
                return;
            }

            GameTree bookTree = bookManager.getCurrentBookTree();
            PolyglotBookParser parser = bookManager.getCurrentParser();

            if (bookTree == null || parser == null) {
                showNotification(lang.get(LanguageKeys.BOOK_LOAD_ERROR));
                return;
            }

            boardView.getNavController().setBookParser(parser);
            bookManager.setCurrentBookPath(bookFile.toPath());
            bookManager.setCurrentBookTree(bookTree);
            bookManager.setBookLoaded(true);
            bookManager.addToRecent(bookFile.getPath());
            AppPreferences.saveRecentBook(bookFile.getPath());

            // Загружаем пустое дерево в навигатор
            boardView.getNavController().loadGameTree(
                    bookTree.getRootNode(),
                    bookTree.getMainLine(),
                    bookTree.getRootVariation(),
                    bookTree.getInitialBoard()
            );

            // Устанавливаем режим книги
            boardView.getNavController().setNavigationMode(NavigationMode.BOOK);

            // Загружаем корневой уровень (первые ходы книги)
            boardView.getNavController().loadRootLevel();

            boardView.requestFocusOnScene();

            // Обновляем отображение
            boardView.refreshBoard();
            notationView.refreshFromMainLine();
            notationView.updateNotationDisplayWithVisitor();

            String bookName = bookFile.getName();
            notationView.getPlayersInfoLabel().setText("📖 " + bookName);

            primaryStage.setTitle(lang.get(APP_TITLE) + " - " + bookName + " " + lang.get(LanguageKeys.BOOK_MODE));

            String message = String.format(
                    lang.get(LanguageKeys.BOOK_LOADED),
                    bookName,
                    parser.getTotalEntries()
            );
            showNotification(message);

            boardView.updateNavigationModeIndicator(NavigationMode.BOOK);
            boardView.updateBookUnsavedIndicator(false);

            if (boardView.getAnalysisPanel() != null &&
                    boardView.getAnalysisPanel().isAnalyzingActive()) {
                boardView.getAnalysisPanel().stopAnalysis();
            }

        } catch (Exception e) {
            log.error("Failed to load Polyglot book", e);
            showError(lang.get(LanguageKeys.BOOK_LOAD_ERROR), e.getMessage());
        }
    }

    /**
     * Очищает загруженную книгу и возвращается в PGN режим
     */
    public void clearBook() {
        log.debug("[MAIN] clearBook called");

        if (isBookPgnBusy()) return;

        if (!handleLoadedBookBeforeAction()) return;

        clearBookInternal();
        startBodyHash = 0;
        loadedFullHash = 0;
        showNotification(lang.get(LanguageKeys.BOOK_CLEARED));
    }

    /**
     * Сохраняет текущую Polyglot книгу
     */
    public void savePolyglotBook() {
        BookManager bookManager = BookManager.getInstance();

        if (!bookManager.isBookLoaded()) {
            showNotification(lang.get(LanguageKeys.BOOK_NOT_LOADED));
            return;
        }

        // ========== ВРЕМЕННАЯ МУЛЬТИКНИГА ==========
        if (bookManager.isTemporaryMultiBook()) {
            // Сначала применяем dirtyEntries к файлу
            try {
                if (bookManager.hasUnsavedChanges()) {
                    boardView.getNavController().setBookParser(null);
                    bookManager.saveBook();
                }
            } catch (IOException e) {
                log.error("Failed to save temp multi-book", e);
                showError(lang.get(LanguageKeys.BOOK_SAVE_ERROR), e.getMessage());
                return;
            }

            // Спрашиваем, куда сохранить
            FileChooser chooser = new FileChooser();
            chooser.setTitle(lang.get(MENU_BOOKS_SAVE));
            chooser.getExtensionFilters().add(
                    new FileChooser.ExtensionFilter("Polyglot Book", "*.bin"));

            Path source = bookManager.getTemporaryMultiBookSourcePgn();
            if (source != null && source.getParent() != null) {
                chooser.setInitialDirectory(source.getParent().toFile());
                String base = source.getFileName().toString();
                int dot = base.lastIndexOf('.');
                if (dot > 0) base = base.substring(0, dot);
                chooser.setInitialFileName(base + "_MultiGames.bin");
            } else {
                String bookDir = AppPreferences.getBookDirectory();
                if (bookDir != null && !bookDir.isEmpty()) {
                    File dir = new File(bookDir);
                    if (dir.exists() && dir.isDirectory()) chooser.setInitialDirectory(dir);
                }
            }

            File target = chooser.showSaveDialog(primaryStage);
            if (target == null) return;  // отмена — временный файл остаётся

            try {
                Path saved = bookManager.promoteTemporaryToPermanent(target.toPath(), true);
                boardView.updateBookUnsavedIndicator(false);
                if (menuFactory != null) menuFactory.updateBooksMenu();
                showNotification(String.format(lang.get(LanguageKeys.BOOK_SAVED),
                        saved.getFileName().toString()));

                // Перезагружаем UI
                PolyglotBookParser freshParser = bookManager.getCurrentParser();
                GameTree freshTree = bookManager.getCurrentBookTree();
                if (freshParser != null && freshTree != null) {
                    boardView.getNavController().setBookParser(freshParser);
                    boardView.getNavController().loadGameTree(
                            freshTree.getRootNode(), freshTree.getMainLine(),
                            freshTree.getRootVariation(), freshTree.getInitialBoard());
                    boardView.getNavController().setNavigationMode(NavigationMode.BOOK);
                    boardView.getNavController().loadRootLevel();
                    boardView.refreshBoard();
                    if (notationView != null) {
                        notationView.refreshFromMainLine();
                        notationView.updateNotationDisplayWithVisitor();
                    }
                }
            } catch (IOException e) {
                log.error("Failed to promote temp book", e);
                showError(lang.get(LanguageKeys.BOOK_SAVE_ERROR), e.getMessage());
            }
            return;
        }

        if (!bookManager.hasUnsavedChanges()) {
            showNotification(lang.get(LanguageKeys.BOOK_NO_CHANGES));
            return;
        }

        Path bookPath = bookManager.getCurrentBookPath();
        if (bookPath == null) {
            showNotification(lang.get(LanguageKeys.BOOK_NO_PATH));
            return;
        }

        try {
            Alert progressAlert = new Alert(Alert.AlertType.INFORMATION);
            progressAlert.setTitle(lang.get(LanguageKeys.BOOK_SAVING));
            progressAlert.setHeaderText(null);
            progressAlert.setContentText(lang.get(LanguageKeys.BOOK_SAVING_MSG));
            progressAlert.show();

            // saveBook внутри закрывает mmap, сохраняет, очищает dirtyEntries, снова открывает книгу
            boardView.getNavController().setBookParser(null);
            bookManager.saveBook();

            progressAlert.close();

            boardView.updateBookUnsavedIndicator(false);

            if (menuFactory != null) {
                menuFactory.updateBooksMenu();
            }

            showNotification(String.format(
                    lang.get(LanguageKeys.BOOK_SAVED),
                    bookPath.getFileName().toString()
            ));

            // После saveBook дерево уже пустое и заново открыто.
            // Передаём свежий парсер и пустое дерево в навигатор.
            if (boardView.getNavController() != null) {
                PolyglotBookParser freshParser = bookManager.getCurrentParser();
                GameTree freshTree = bookManager.getCurrentBookTree();

                boardView.getNavController().setBookParser(freshParser);
                boardView.getNavController().loadGameTree(
                        freshTree.getRootNode(),
                        freshTree.getMainLine(),
                        freshTree.getRootVariation(),
                        freshTree.getInitialBoard()
                );
                boardView.getNavController().setNavigationMode(NavigationMode.BOOK);
                boardView.getNavController().loadRootLevel();

                boardView.refreshBoard();
                if (notationView != null) {
                    notationView.refreshFromMainLine();
                    notationView.updateNotationDisplayWithVisitor();
                }
            }

        } catch (IOException e) {
            log.error("Failed to save book", e);
            showError(lang.get(LanguageKeys.BOOK_SAVE_ERROR), e.getMessage());
        }
    }

    /**
     * Очищает все аннотации, NAG-символы и комментарии из текущей партии.
     * Помечает партию как изменённую, чтобы при сохранении она ушла в конец файла.
     */
    public void clearGameComments() {
        // ========== 1. БЛОКИРУЕМ В РЕЖИМЕ КНИГИ ==========
        MoveNavigationController navController = boardView.getNavController();
        if (navController != null && navController.getNavigationMode() == NavigationMode.BOOK) {
            showNotification(lang.get(BOOK_MODE_NO_COMMENTS));
            return;
        }

        // ========== 2. ПРОВЕРКА: ЕСТЬ ЛИ ЧТО ЧИСТИТЬ ==========
        if (navController == null || navController.getRootNode() == null) {
            showNotification(lang.get(CLEAR_COMMENTS_NOTHING));
            return;
        }

        int totalToRemove = countAllAnnotationsAndComments(navController.getRootNode());
        if (totalToRemove == 0) {
            showNotification(lang.get(CLEAR_COMMENTS_NOTHING));
            return;
        }

        // ========== 3. ПОДТВЕРЖДЕНИЕ ==========
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle(lang.get(CLEAR_COMMENTS_TITLE));
        confirm.setHeaderText(lang.get(CLEAR_COMMENTS_HEADER));
        confirm.setContentText(String.format(lang.get(CLEAR_COMMENTS_CONFIRM), totalToRemove));

        ButtonType yesButton = new ButtonType(lang.get(CONFIRM_YES), ButtonBar.ButtonData.YES);
        ButtonType noButton = new ButtonType(lang.get(CONFIRM_NO), ButtonBar.ButtonData.CANCEL_CLOSE);
        confirm.getButtonTypes().setAll(yesButton, noButton);

        if (confirm.showAndWait().orElse(noButton) != yesButton) {
            return;
        }

        // ========== 4. ОЧИСТКА ==========
        int removed = navController.clearAllAnnotationsAndComments();

        // ========== 5. ОБНОВЛЯЕМ GameData И ФЛАГ ==========
        updateCurrentGameData();
        isCommentsClearedUnsaved = true;

        log.info("Cleared {} annotations/comments from current game", removed);

        // ========== 6. УВЕДОМЛЕНИЕ ==========
        showNotification(String.format(lang.get(CLEAR_COMMENTS_DONE), removed));
    }

    /**
     * Меню → Правка → «Очистить PGN от комментариев…»
     * 1. FileChooser (исходник)
     * 2. Проверка места
     * 3. Автоиндексация (если нужно) — с прогрессом, как при открытии в браузере
     * 4. Очистка в новый файл <base>_NoComments.pgn (+ (n))
     * 5. Уведомление с путём + статистикой
     * 6. Предложить открыть результат в браузере
     */
    public void clearPgnFileComments() {
        // ========== 1. ВЫБОР ФАЙЛА ==========
        FileChooser chooser = new FileChooser();
        chooser.setTitle(lang.get(CLEAN_PGN_DIALOG_TITLE));
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(lang.get(FILE_FILTER_PGN), "*.pgn"));

        String lastDir = AppPreferences.getLastOpenDirectory();
        if (lastDir != null && !lastDir.isEmpty()) {
            File dir = new File(lastDir);
            if (dir.exists() && dir.isDirectory()) {
                chooser.setInitialDirectory(dir);
            }
        } else {
            Path bases = AppPreferences.getBasesDirectory();
            if (bases != null && Files.exists(bases)) {
                chooser.setInitialDirectory(bases.toFile());
            }
        }

        File sourceFile = chooser.showOpenDialog(primaryStage);
        if (sourceFile == null) return;

        AppPreferences.saveLastOpenDirectory(sourceFile.getParent());
        Path sourcePgn = sourceFile.toPath();

        // ========== 2. ПРОВЕРКА МЕСТА ==========
        try {
            long sourceSize = Files.size(sourcePgn);
            long freeSpace = sourcePgn.getParent().toFile().getFreeSpace();
            long requiredSpace = (long) (sourceSize * 1.2); // +20% запас

            if (freeSpace < requiredSpace) {
                showError(lang.get(CLEAN_PGN_NO_SPACE_TITLE),
                        String.format(lang.get(CLEAN_PGN_NO_SPACE_MSG),
                                formatFileSize(requiredSpace),
                                formatFileSize(freeSpace)));
                return;
            }
        } catch (IOException e) {
            showError(lang.get(CLEAN_PGN_ERROR_TITLE), e.getMessage());
            return;
        }

        // ========== 3. АВТОИНДЕКСАЦИЯ (если нужно) ==========
        PgnIndexingFacade facade = new PgnIndexingFacade();
        IndexStatus status = facade.checkIndex(sourcePgn);

        if (status == IndexStatus.FILE_MISSING) {
            showError(lang.get(CLEAN_PGN_ERROR_TITLE), lang.get(DB_LOAD_PGN_FIRST));
            return;
        }

        if (status == IndexStatus.NO_INDEX
                || status == IndexStatus.FILE_CHANGED
                || status == IndexStatus.INDEX_CORRUPTED
                || status == IndexStatus.UNSUPPORTED_VERSION) {

            // Индексируем как при открытии в браузере — с прогрессом, без вопросов
            indexPgnFileWithProgress(sourcePgn, () -> startCleanOperation(sourcePgn));
            return;
        }

        // OK — сразу чистим
        startCleanOperation(sourcePgn);
    }

    /**
     * Запускает очистку в отдельном потоке с прогресс-диалогом.
     */
    private void startCleanOperation(Path sourcePgn) {
        Path targetPgn = buildCleanTargetPath(sourcePgn);

        // ========== 1. СОЗДАЁМ ДИАЛОГ В UI-ПОТОКЕ ==========
        ProgressDialog progressDialog = new ProgressDialog(
                lang.get(CLEAN_PGN_PROGRESS_TITLE),
                lang.get(CLEAN_PGN_STATUS_STARTING));
        progressDialog.show();

        AtomicBoolean cancelled = new AtomicBoolean(false);
        progressDialog.setOnCancel(() -> cancelled.set(true));

        // ========== 2. ЧЕРЕЗ 800 МС (UI-ПОТОК) — МЕНЯЕМ СТАТУС И СТАРТУЕМ ФОН ==========
        javafx.animation.PauseTransition pause = new javafx.animation.PauseTransition(
                javafx.util.Duration.millis(800));
        pause.setOnFinished(e -> {
            // Этот код выполняется В UI-ПОТОКЕ — окно уже отрисовано
            progressDialog.updateProgress(-1, lang.get(CLEAN_PGN_STATUS_CHECKING_SPACE), "");

            // Второй PauseTransition — чтобы «Проверка места» тоже успела отрисоваться
            javafx.animation.PauseTransition pause2 = new javafx.animation.PauseTransition(
                    javafx.util.Duration.millis(500));
            pause2.setOnFinished(e2 -> {
                // Теперь стартуем фон
                startCleanWorker(sourcePgn, targetPgn, progressDialog, cancelled);
            });
            pause2.play();
        });
        pause.play();
    }

    private void startCleanWorker(Path sourcePgn, Path targetPgn,
                                  ProgressDialog progressDialog, AtomicBoolean cancelled) {
        new Thread(() -> {
            try {
                // Проверка места
                long sourceSize = Files.size(sourcePgn);
                long freeSpace = sourcePgn.getParent().toFile().getFreeSpace();
                long requiredSpace = (long) (sourceSize * 1.2);

                if (freeSpace < requiredSpace) {
                    throw new IOException(String.format(
                            lang.get(CLEAN_PGN_NO_SPACE_MSG),
                            formatFileSize(requiredSpace),
                            formatFileSize(freeSpace)));
                }

                if (cancelled.get()) throw new IOException(lang.get(CLEAN_PGN_STATUS_CANCELLED));

                // Статус «Запуск»
                Platform.runLater(() -> progressDialog.updateProgress(
                        -1, lang.get(CLEAN_PGN_STATUS_LAUNCHING), ""));

                // Небольшая пауза, чтобы «Запуск» отрисовался
                Thread.sleep(300);

                // ========== ОЧИСТКА ==========
                PgnCleanOperation op = new PgnCleanOperation();
                PgnCleanOperation.CleanStats stats = op.execute(
                        sourcePgn,
                        targetPgn,
                        progress -> Platform.runLater(() -> {
                            double pct = progress.getTotalGames() > 0
                                    ? (double) progress.getProcessedGames() / progress.getTotalGames()
                                    : -1;
                            progressDialog.updateProgress(
                                    pct,
                                    progress.getStatus(),
                                    progress.getTotalGames() > 0
                                            ? String.format(lang.get(CLEAN_PGN_STATUS_COUNT),
                                            progress.getProcessedGames(),
                                            progress.getTotalGames())
                                            : "");
                        }),
                        cancelled
                );

                progressDialog.close();

                Platform.runLater(() -> {
                    // ========== УВЕДОМЛЕНИЕ ==========
                    String msg = String.format(
                            lang.get(CLEAN_PGN_SUCCESS_MSG),
                            targetPgn.toAbsolutePath(),
                            stats.processedGames(),
                            stats.removedComments(),
                            stats.removedNags(),
                            stats.removedSuffixes(),
                            stats.elapsedMs() / 1000.0
                    );
                    showInfo(lang.get(CLEAN_PGN_SUCCESS_TITLE), msg);

                    // ========== ПРЕДЛОЖЕНИЕ ОТКРЫТЬ ==========
                    Alert ask = new Alert(Alert.AlertType.CONFIRMATION);
                    ask.setTitle(lang.get(CLEAN_PGN_OPEN_TITLE));
                    ask.setHeaderText(null);
                    ask.setContentText(String.format(lang.get(CLEAN_PGN_OPEN_MSG),
                            targetPgn.getFileName().toString()));

                    ButtonType yes = new ButtonType(lang.get(CONFIRM_YES), ButtonBar.ButtonData.YES);
                    ButtonType no = new ButtonType(lang.get(CONFIRM_NO), ButtonBar.ButtonData.NO);
                    ask.getButtonTypes().setAll(yes, no);

                    ask.showAndWait().ifPresent(r -> {
                        if (r == yes) {
                            loadPgnFile(targetPgn.toFile());
                        }
                    });
                });

            } catch (Exception e) {
                log.error("Failed to clean PGN comments", e);
                progressDialog.close();
                Platform.runLater(() -> showError(lang.get(CLEAN_PGN_ERROR_TITLE), e.getMessage()));
            }
        }).start();
    }

    /**
     * Строит целевой путь: <base>_NoComments.pgn, с суффиксом (n) при конфликте.
     */
    private Path buildCleanTargetPath(Path sourcePgn) {
        String fileName = sourcePgn.getFileName().toString();
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;

        Path dir = sourcePgn.getParent();
        Path candidate = dir.resolve(base + "_NoComments.pgn");

        int n = 1;
        while (Files.exists(candidate) && n < 10000) {
            candidate = dir.resolve(base + "_NoComments(" + n + ").pgn");
            n++;
        }
        return candidate;
    }

    /**
     * Считает общее количество аннотаций/комментариев в дереве (для превью в диалоге).
     */
    private int countAllAnnotationsAndComments(ParentNode root) {
        if (root == null) return 0;
        Set<ParentNode> visited = new HashSet<>();
        return countRecursive(root, visited);
    }

    private int countRecursive(ParentNode node, Set<ParentNode> visited) {
        if (node == null || !visited.add(node)) return 0;
        int count = node.countAnnotationsAndComments();
        count += countRecursive(node.getNext(), visited);
        if (node.getSubVariations() != null) {
            for (Variation var : node.getSubVariations()) {
                if (var == null) continue;
                for (ParentNode moveNode : var.getMoves()) {
                    count += countRecursive(moveNode, visited);
                }
            }
        }
        return count;
    }

    /**
     * Получает версию программы из version.properties
     */
    private String getVersion() {
        try {
            java.util.Properties props = new java.util.Properties();
            java.io.InputStream is = getClass().getResourceAsStream("/version.properties");
            if (is != null) {
                props.load(is);
                String version = props.getProperty("version", "1.1.0");
                log.debug("Version loaded: {}", version);
                return version;
            }
        } catch (Exception e) {
            log.warn("Failed to load version.properties: {}", e.getMessage());
        }
        return "1.1.0";
    }

    private void showInfo(String title, String content) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);

        TextArea textArea = new TextArea(content);
        textArea.setEditable(false);
        textArea.setWrapText(true);
        textArea.setPrefWidth(600);
        textArea.setPrefHeight(500);

        alert.getDialogPane().setContent(textArea);
        alert.getDialogPane().setPrefWidth(650);
        alert.getDialogPane().setPrefHeight(600);

        alert.showAndWait();
    }

    private void showNotification(String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(lang.get(NOTIFICATION_INFO));
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private void showError(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    /**
     * Освобождает mmap на .klt, если для этого файла открыт браузер.
     * Нужно перед saveIndex на Windows — иначе move(.tmp → .klt) упадёт
     * с AccessDeniedException (файл замаплен в LazyPgnIndex).
     */
    private void releaseBrowserIndexIfOpen(Path pgnPath) {
        PgnBrowserManager manager = PgnBrowserManager.getInstance();
        if (manager.isFileOpened(pgnPath)) {
            PgnFileBrowser browser = manager.getBrowser(pgnPath);
            if (browser != null) {
                browser.releaseIndexChannel();
                log.debug("Released index channel for open browser: {}", pgnPath.getFileName());
            }
        }
    }

    /**
     * Мягко останавливает анализ и очищает панель, НО НЕ УБИВАЕТ сам процесс движка.
     * Вызывается перед загрузкой новой позиции, чтобы не висели старые оценки.
     */
    private void forceStopAndClearEngine() {
        // 1. Останавливаем именно АНАЛИЗ (посылаем stop), а не убиваем движок (quit)
        if (engineManager != null) {
            if (engineManager.isEngineRunning()) {
                engineManager.stopAnalysis(); // <--- ВОТ КЛЮЧЕВОЕ ИЗМЕНЕНИЕ
            }

            // 2. Очищаем накопленные данные (чтобы старые линии не приклеились к новой позиции)
            engineManager.clearAnalysisInfo();
        }

        // 3. Очищаем UI панели анализа
        if (boardView != null && boardView.getAnalysisPanel() != null) {
            boardView.getAnalysisPanel().clearAnalysis();
        }
    }

    /**
     * Спрашивает, что делать с загруженной книгой (temporary или обычной).
     * - Temporary: всегда спрашивает (save → promote, discard → delete)
     * - Обычная: спрашивает только если есть изменения (save, discard)
     *
     * @return true если можно продолжать (сохранено / не сохранять / книги нет),
     *         false если пользователь нажал «Отмена»
     */
    private boolean handleLoadedBookBeforeAction() {
        BookManager bookManager = BookManager.getInstance();

        // ========== TEMPORARY ==========
        if (bookManager.isTemporaryMultiBook()) {
            Alert alert = createBookSaveAlert();
            ButtonType result = alert.showAndWait().orElse(ButtonType.CANCEL);

            if (result.getButtonData() == ButtonBar.ButtonData.CANCEL_CLOSE) {
                return false;
            }

            if (result.getButtonData() == ButtonBar.ButtonData.YES) {
                // Сохранить
                try {
                    if (bookManager.hasUnsavedChanges()) {
                        boardView.getNavController().setBookParser(null);
                        bookManager.saveBook();
                    }
                    Path saved = bookManager.promoteTemporaryToPermanent(null);
                    boardView.updateBookUnsavedIndicator(false);
                    if (menuFactory != null) menuFactory.updateBooksMenu();
                    showNotification(String.format(lang.get(LanguageKeys.BOOK_SAVED),
                            saved != null ? saved.toAbsolutePath().toString() : "?"));
                } catch (IOException e) {
                    log.error("Failed to save temp book", e);
                    showError(lang.get(LanguageKeys.BOOK_SAVE_ERROR), e.getMessage());
                    return false;
                }
            } else {
                // Не сохранять
                bookManager.discardTemporaryMultiBook();
            }
            return true;
        }

        // ========== ОБЫЧНАЯ ==========
        if (bookManager.isBookLoaded() && bookManager.hasUnsavedChanges()) {
            Alert alert = createBookSaveAlert();
            ButtonType result = alert.showAndWait().orElse(ButtonType.CANCEL);

            if (result.getButtonData() == ButtonBar.ButtonData.CANCEL_CLOSE) {
                return false;
            }

            if (result.getButtonData() == ButtonBar.ButtonData.YES) {
                try {
                    bookManager.saveBook();
                    boardView.updateBookUnsavedIndicator(false);
                    if (menuFactory != null) menuFactory.updateBooksMenu();
                    showNotification(String.format(lang.get(LanguageKeys.BOOK_SAVED),
                            bookManager.getCurrentBookPath().toAbsolutePath()));
                } catch (IOException e) {
                    log.error("Failed to save book", e);
                    showError(lang.get(LanguageKeys.BOOK_SAVE_ERROR), e.getMessage());
                    return false;
                }
            } else {
                bookManager.clearUnsavedChanges();
            }
        }

        return true;   // книги нет или изменений нет — можно продолжать
    }

    private Alert createBookSaveAlert() {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(lang.get(LanguageKeys.BOOK_SAVE_TITLE));
        alert.setHeaderText(lang.get(LanguageKeys.BOOK_SAVE_HEADER));
        alert.setContentText(lang.get(LanguageKeys.BOOK_SAVE_CONTENT));

        ButtonType saveButton = new ButtonType(lang.get(SAVE_GAME_SAVE), ButtonBar.ButtonData.YES);
        ButtonType noSaveButton = new ButtonType(lang.get(SAVE_GAME_DONT_SAVE), ButtonBar.ButtonData.NO);
        ButtonType cancelButton = new ButtonType(lang.get(SAVE_GAME_CANCEL), ButtonBar.ButtonData.CANCEL_CLOSE);

        alert.getButtonTypes().setAll(saveButton, noSaveButton, cancelButton);
        return alert;
    }

    /**
     * Проверяет, хватает ли памяти для построения книги из указанного количества партий.
     * Показывает предупреждение, если памяти мало.
     *
     * @param totalGames количество партий
     * @return true — можно продолжать, false — пользователь отменил
     */
    private boolean checkMemoryForBookBuild(int totalGames) {
        if (totalGames <= 0) return true;

        // Оценка: ~80 полуходов × ~100 байт на запись × ~70% уникальных
        long estimatedHeapBytes = (long) totalGames * 80L * 100L;
        long maxHeapBytes = Runtime.getRuntime().maxMemory();

        // 20% запас на buildEntries, GC, фрагментацию
        long requiredHeapBytes = (long) (estimatedHeapBytes * 1.2);

        if (maxHeapBytes >= requiredHeapBytes) {
            return true;
        }

        long estimatedMb = estimatedHeapBytes / (1024 * 1024);
        long maxMb = maxHeapBytes / (1024 * 1024);

        Alert warn = new Alert(Alert.AlertType.WARNING);
        warn.setTitle(lang.get(MEMORY_WARNING_TITLE));
        warn.setHeaderText(null);
        warn.setContentText(String.format(
                lang.get(MEMORY_WARNING_CONTENT),
                totalGames,
                estimatedMb,
                maxMb
        ));

        ButtonType proceedButton = new ButtonType(
                lang.get(MEMORY_WARNING_PROCEED), ButtonBar.ButtonData.YES);
        ButtonType cancelButton = new ButtonType(
                lang.get(MEMORY_WARNING_CANCEL), ButtonBar.ButtonData.CANCEL_CLOSE);
        warn.getButtonTypes().setAll(proceedButton, cancelButton);

        return warn.showAndWait().orElse(cancelButton) == proceedButton;
    }

    /**
     * Определяет, относится ли GameData к позиции (а не к обычной партии):
     * - установлен SetUp или задан FEN
     * - либо positionType отличается от "game"
     * - либо в PGN-строке присутствуют теги [FEN ...] или [SetUp "1"]
     */
    public static boolean isPositionGameData(GameData gameData) {
        if (gameData == null) {
            return false;
        }
        if (gameData.isSetUp()) {
            return true;
        }
        String fen = gameData.fen();
        if (fen != null && !fen.trim().isEmpty() && !"?".equals(fen.trim())) {
            return true;
        }
        String positionType = gameData.positionType();
        if (positionType != null && !positionType.trim().isEmpty()
                && !"game".equalsIgnoreCase(positionType.trim())) {
            return true;
        }
        String pgn = gameData.pgn();
        if (pgn != null && !pgn.isEmpty()) {
            return pgn.contains("[FEN ") || pgn.contains("[SetUp \"1\"]");
        }
        return false;
    }

    /**
     * Предварительно определяет, сохраняется ли сейчас позиция (до открытия SaveGameDialog).
     */
    public boolean isCurrentContextPosition() {
        NotationView nv = getNotationView();
        if (nv != null && isPositionGameData(nv.getCurrentGameData())) {
            return true;
        }
        if (boardView != null && boardView.getNavController() != null) {
            MoveNavigationController nav = boardView.getNavController();
            return nav.getInitialPosition() != null || !nav.isStandardStartingPosition();
        }
        return false;
    }

    /**
     * Возвращает стартовую директорию для сохранения в зависимости от типа (позиция / партия).
     */
    public File getInitialSaveDirectory(boolean isPosition) {
        String dirPath = isPosition
                ? AppPreferences.getPositionsDirectory()
                : AppPreferences.getGamesDirectory();

        if (dirPath != null && !dirPath.isEmpty()) {
            File dir = new File(dirPath);
            if (dir.exists() && dir.isDirectory()) {
                return dir;
            }
        }
        return null;
    }

    /**
     * Обновляет директорию позиций или партий после успешного сохранения файла.
     */
    private void updateDirectoryAfterSave(Path savedFile, boolean isPosition) {
        if (savedFile == null || savedFile.getParent() == null) {
            return;
        }
        String parentDir = savedFile.getParent().toString();
        if (isPosition) {
            AppPreferences.savePositionsDirectory(parentDir);
        } else {
            AppPreferences.saveGamesDirectory(parentDir);
        }
    }
}