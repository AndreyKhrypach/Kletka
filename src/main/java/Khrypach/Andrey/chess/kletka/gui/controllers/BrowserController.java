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

import Khrypach.Andrey.chess.kletka.browser.GameDataSource;
import Khrypach.Andrey.chess.kletka.database.model.GameData;
import Khrypach.Andrey.chess.kletka.gui.board.ChessBoardView;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageManager;
import Khrypach.Andrey.chess.kletka.kbf.KbfFormat;
import Khrypach.Andrey.chess.kletka.kbf.PgnImportPlanner;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnFileEditor;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnIndexManager;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnIndexingFacade;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.LightGameEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.manager.PgnBrowserManager;
import Khrypach.Andrey.chess.kletka.pgn.index.model.GameIndexEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.model.IndexStatus;
import Khrypach.Andrey.chess.kletka.pgn.index.model.PgnIndex;
import Khrypach.Andrey.chess.kletka.pgn.index.ui.IndexingProgressDialog;
import Khrypach.Andrey.chess.kletka.pgn.index.ui.PgnFileBrowser;
import Khrypach.Andrey.chess.kletka.pgn.index.util.HashUtils;
import javafx.application.Platform;
import javafx.stage.Stage;
import lombok.Setter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Map;
import java.util.function.Consumer;

/** Всё, что касается PGN-браузера, индекса .klt и обслуживающих его диалогов. */
public class BrowserController {

    private static final Logger log = LoggerFactory.getLogger(BrowserController.class);
    private final LanguageManager lang = LanguageManager.getInstance();

    private final Stage ownerStage;
    private final ChessBoardView boardView;
    private final Consumer<GameData> onGameSelected;

    private IndexingProgressDialog progressDialog;

    /**
     * -- SETTER --
     * Назначается из MainController: обработчик импорта слишком большого .pgn.
     */
    @Setter
    private Consumer<Path> bigPgnImportHandler;

    public BrowserController(Stage ownerStage, ChessBoardView boardView, Consumer<GameData> onGameSelected) {
        this.ownerStage = ownerStage;
        this.boardView = boardView;
        this.onGameSelected = onGameSelected;
        PgnBrowserManager.getInstance().setOwnerStage(ownerStage);
    }

    // ========== ОТКРЫТИЕ ИСТОЧНИКА ==========

    /** Проверяет индекс, при необходимости индексирует (с прогрессом) и открывает браузер. */
    public void openSource(Path pgnPath) {
        try {
            if (KbfFormat.isKbfPath(pgnPath)) {
                openPgnWithBrowser(pgnPath);       // .kbf: индексация .klt не нужна
                return;
            }

            if (bigPgnImportHandler != null) {
                PgnImportPlanner.Decision decision = PgnImportPlanner.decide(pgnPath);
                if (decision.convert()) {
                    String detail = decision.estimatedGames() > 0
                            ? String.valueOf(decision.estimatedGames())
                            : formatFileSize(decision.sizeBytes());
                    UiFeedback.notification(String.format(
                            lang.get(LanguageKeys.IMPORT_AUTO_THRESHOLD),
                            pgnPath.getFileName().toString(), detail));
                    bigPgnImportHandler.accept(pgnPath);
                    return;
                }
            }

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
            UiFeedback.error(lang.get(LanguageKeys.MAIN_OPEN_PGN_ERROR_MSG), e.getMessage());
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

            PgnFileBrowser browser = manager.openBrowser(pgnPath, onGameSelected);
            if (browser != null) {
                browser.setBoardView(boardView);
            }

        } catch (IllegalStateException e) {
            UiFeedback.error(lang.get(LanguageKeys.MAIN_BROWSER_LIMIT_MSG), e.getMessage());
        } catch (Exception e) {
            log.error("Failed to open with browser", e);
            UiFeedback.error(lang.get(LanguageKeys.MAIN_OPEN_ERROR_MSG), e.getMessage());
        }
    }

    public void indexPgnFileWithProgress(Path pgnPath, Runnable onComplete) {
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
                    UiFeedback.notification(String.format(lang.get(LanguageKeys.MAIN_INDEXING_COMPLETE),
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
                    UiFeedback.error(lang.get(LanguageKeys.MAIN_INDEXING_ERROR_MSG), e.getMessage());
                });
            }
        }, "pgn-indexing").start();
    }

    /** Освобождает mmap на .klt, если для этого файла открыт браузер. */
    public void releaseBrowserIndexIfOpen(Path pgnPath) {
        PgnBrowserManager manager = PgnBrowserManager.getInstance();
        if (manager.isFileOpened(pgnPath)) {
            PgnFileBrowser browser = manager.getBrowser(pgnPath);
            if (browser != null) {
                browser.releaseIndexChannel();
                log.debug("Released index channel for open browser: {}", pgnPath.getFileName());
            }
        }
    }

    public void refreshBrowserForPath(Path pgnPath) {
        PgnBrowserManager browserManager = PgnBrowserManager.getInstance();
        PgnFileBrowser browser = browserManager.getBrowser(pgnPath);
        if (browser != null && browser.isShowing()) {
            browser.refresh(false);
        }
    }

    // ========== ОПЕРАЦИИ ИЗ МЕНЮ «ОКНА» ==========

    public void refreshPgnBrowser() {
        PgnBrowserManager manager = PgnBrowserManager.getInstance();
        PgnFileBrowser activeBrowser = manager.getActiveBrowser();

        if (activeBrowser != null && activeBrowser.isShowing()) {
            activeBrowser.setOnRefreshComplete(() -> UiFeedback.notification(
                    lang.get(LanguageKeys.MAIN_REFRESHED_MSG)));
            activeBrowser.refresh();
        } else {
            UiFeedback.notification(lang.get(LanguageKeys.MAIN_NO_ACTIVE_BROWSER_MSG));
        }
    }

    public void closePgnBrowser() {
        log.info("Closing all PGN browsers");
        PgnBrowserManager.getInstance().closeAllBrowsers();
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

    // ========== СТАТИСТИКА / ИНФОРМАЦИЯ О БАЗЕ ==========

    public void showOpeningStatistics() {
        PgnFileBrowser browser = activeBrowserOrNull();
        if (browser == null) return;

        GameDataSource source = browser.getDataSource();
        GameDataSource.SourceStats st = source.stats(10);

        if (st.total() == 0) {
            UiFeedback.notification(lang.get(LanguageKeys.DB_NO_GAMES));
            return;
        }

        StringBuilder stats = new StringBuilder();
        stats.append("=== ").append(lang.get(LanguageKeys.DB_STATS_ECO)).append(" ===\n");
        for (Map.Entry<String, Integer> e : st.topEco()) {
            stats.append(e.getKey()).append(": ").append(e.getValue()).append("\n");
        }

        stats.append("\n=== ").append(lang.get(LanguageKeys.DB_STATS_OPENING)).append(" ===\n");
        for (Map.Entry<String, Integer> e : st.topOpenings()) {
            stats.append(e.getKey()).append(": ").append(e.getValue()).append("\n");
        }

        stats.append("\n").append(lang.get(LanguageKeys.DB_STATS_TOTAL)).append(": ").append(st.total());

        UiFeedback.info(lang.get(LanguageKeys.DB_STATS_TITLE), stats.toString());
    }

    public void showDatabaseInfo() {
        PgnFileBrowser browser = activeBrowserOrNull();
        if (browser == null) return;

        GameDataSource source = browser.getDataSource();
        Path path = source.getSourcePath();

        String fileName = source.getDisplayName();
        String filePath = path.getParent() != null ? path.getParent().toString() : "";

        int totalGames = source.getGameCount();
        int activeGames = source.getActiveCount();
        int deletedGames = Math.max(0, totalGames - activeGames);

        String fileSize = "?";
        try {
            fileSize = formatFileSize(Files.size(path));
        } catch (IOException e) {
            log.warn("Failed to get file size", e);
        }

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

                lang.get(LanguageKeys.DB_INFO_TITLE),

                lang.get(LanguageKeys.DB_INFO_FILENAME), fileName,
                lang.get(LanguageKeys.DB_INFO_PATH), filePath,
                lang.get(LanguageKeys.DB_STATS_TOTAL), totalGames,
                lang.get(LanguageKeys.DB_INFO_ACTIVE_GAMES), activeGames,
                lang.get(LanguageKeys.DB_INFO_DELETED_GAMES), deletedGames,
                lang.get(LanguageKeys.DB_INFO_FILE_SIZE), fileSize,
                lang.get(LanguageKeys.DB_INFO_INDEX_VERSION), source.getFormatVersion(),
                lang.get(LanguageKeys.DB_INFO_GROWTH_RATIO), (source.getGrowthRatio() - 1) * 100,
                lang.get(LanguageKeys.PGN_BROWSER_AUTO_REPACK_TITLE),
                source.needsRepack() ? lang.get(LanguageKeys.CONFIRM_YES) : lang.get(LanguageKeys.CONFIRM_NO)
        );

        UiFeedback.info(lang.get(LanguageKeys.DB_INFO_TITLE), info);
    }

    private PgnFileBrowser activeBrowserOrNull() {
        PgnBrowserManager manager = PgnBrowserManager.getInstance();
        Collection<PgnFileBrowser> browsers = manager.getAllBrowsers();

        if (browsers.isEmpty()) {
            UiFeedback.notification(lang.get(LanguageKeys.DB_LOAD_PGN_FIRST));
            return null;
        }

        PgnFileBrowser active = manager.getActiveBrowser();
        if (active == null) {
            active = browsers.iterator().next();
        }
        if (active.getDataSource() == null) {
            UiFeedback.notification(lang.get(LanguageKeys.DB_INDEX_NOT_LOADED));
            return null;
        }
        return active;
    }

    public static String formatFileSize(long size) {
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) return String.format("%.1f KB", size / 1024.0);
        if (size < 1024L * 1024 * 1024) return String.format("%.1f MB", size / (1024.0 * 1024.0));
        return String.format("%.2f GB", size / (1024.0 * 1024.0 * 1024.0));
    }

    // ========== ИНДЕКС ПОСЛЕ СОХРАНЕНИЯ ПАРТИИ ==========

    /** Обновляет индекс после сохранения партии. */
    public void updateIndexAfterSave(Path pgnPath, GameData gameData, String plainPgn) {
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

            if (Files.exists(indexPath)) {
                updateExistingIndex(indexManager, pgnPath, gameData, plainPgn, year);
            } else {
                log.debug("No index found for {}, running FULL indexing with progress", pgnPath);
                fullIndexingWithProgress(pgnPath, plainPgn);
            }

        } catch (Exception e) {
            log.error("Failed to update index after save: {}", pgnPath, e);
        }
    }

    private void fullIndexingWithProgress(Path pgnPath, String plainPgn) {
        try {
            try (PgnFileEditor editor = new PgnFileEditor(pgnPath, null)) {
                editor.appendGame(plainPgn, 1);
            }
        } catch (IOException e) {
            log.error("Failed to append game before indexing", e);
            UiFeedback.error(lang.get(LanguageKeys.PGN_SAVE_ERROR), e.getMessage());
            return;
        }

        releaseBrowserIndexIfOpen(pgnPath);

        Platform.runLater(() -> {
            progressDialog = new IndexingProgressDialog();
            progressDialog.setTitle(lang.get(LanguageKeys.MAIN_INDEXING_TITLE_MSG));
            progressDialog.show();
        });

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
                    UiFeedback.notification(String.format(
                            lang.get(LanguageKeys.MAIN_INDEXING_COMPLETE),
                            fullIndex.getGameCount(), fullIndex.getActiveCount()
                    ));
                    refreshBrowserForPath(pgnPath);
                });

            } catch (IOException e) {
                log.error("Full indexing failed", e);
                Platform.runLater(() -> {
                    if (progressDialog != null) {
                        progressDialog.close();
                        progressDialog = null;
                    }
                    UiFeedback.error(lang.get(LanguageKeys.MAIN_INDEXING_ERROR_MSG), e.getMessage());
                });
            }
        }, "pgn-full-indexing").start();
    }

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

    private static int parsePlyCount(String plyCount) {
        if (plyCount == null || plyCount.isEmpty()) return 0;
        try {
            return Integer.parseInt(plyCount);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
