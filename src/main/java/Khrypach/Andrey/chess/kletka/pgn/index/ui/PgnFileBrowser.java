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

package Khrypach.Andrey.chess.kletka.pgn.index.ui;

import Khrypach.Andrey.chess.kletka.browser.GameDataSource;
import Khrypach.Andrey.chess.kletka.database.model.GameData;
import Khrypach.Andrey.chess.kletka.database.parser.HeaderParser;
import Khrypach.Andrey.chess.kletka.database.parser.PgnParser;
import Khrypach.Andrey.chess.kletka.gui.board.ChessBoardView;
import Khrypach.Andrey.chess.kletka.gui.board.ChessSymbols;
import Khrypach.Andrey.chess.kletka.gui.book.MultiGameBookBuilder;
import Khrypach.Andrey.chess.kletka.gui.book.PgnToBookConverter;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageManager;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnRepacker;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.LightGameEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.manager.PgnBrowserManager;
import Khrypach.Andrey.chess.kletka.pgn.index.model.GameIndexEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.search.SearchCriteria;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.*;
import javafx.stage.*;
import lombok.Getter;
import lombok.Setter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys.*;

/**
 * PGN Браузер - независимый экземпляр для работы с одним PGN файлом
 */
public class PgnFileBrowser {

    private static final Logger log = LoggerFactory.getLogger(PgnFileBrowser.class);
    private final LanguageManager lang = LanguageManager.getInstance();

    private static final double WINDOW_WIDTH_RATIO = 0.95;
    private static final double WINDOW_HEIGHT_RATIO = 0.90;
    static final double MIN_WINDOW_WIDTH = 800;
    static final double MIN_WINDOW_HEIGHT = 600;
    static final double ABSOLUTE_MAX_WIDTH = 30000;
    static final double ABSOLUTE_MAX_HEIGHT = 30000;

    // ========== УНИКАЛЬНЫЙ ИДЕНТИФИКАТОР БРАУЗЕРА ==========
    @Getter
    private final String browserId;
    @Getter
    private final Path pgnPath;
    @Getter
    private final GameDataSource dataSource;

    // ========== СОСТОЯНИЕ БРАУЗЕРА ==========
    @Getter
    @Setter
    private boolean active = false;

    private int currentGameIndex = -1;

    // ========== КОМПОНЕНТЫ UI ==========
    @Getter
    private Stage stage;
    private final Stage ownerStage;
    private TableView<GameTableRow> tableView;
    private TableColumn<GameTableRow, Integer> idColumn;
    private TableColumn<GameTableRow, String> whiteColumn;
    private TableColumn<GameTableRow, String> blackColumn;
    private TableColumn<GameTableRow, String> resultColumn;
    private TableColumn<GameTableRow, String> yearColumn;
    private TableColumn<GameTableRow, String> eventColumn;
    private TableColumn<GameTableRow, String> ecoColumn;
    private TableColumn<GameTableRow, Integer> movesColumn;
    private TableColumn<GameTableRow, String> bodyColumn;
    private TableColumn<GameTableRow, String> whiteEloColumn;
    private TableColumn<GameTableRow, String> blackEloColumn;

    private Label statusLabel;
    private Label totalLabel;
    private Label selectedLabel;
    private ProgressIndicator progressIndicator;
    private Button searchButton;
    private Button resetFilterButton;
    private Label activeFilterLabel;

    // ========== КНОПКИ ==========
    private Button editButton;
    private Button deleteButton;
    private Button duplicateButton;
    private Button copyButton;
    private Button pasteButton;
    private Button repackButton;
    private HBox buttonPanel;
    private boolean menuCreated = false;
    private final Object menuLock = new Object();

    // ========== ДАННЫЕ ==========
    /** Текущая выборка (после поиска/сортировки) живёт в GameDataSource. */
    private SearchCriteria criteria = SearchCriteria.empty();
    private int visibleTotal = 0;
    private long searchGeneration = 0;

    // ========== ПАГИНАЦИЯ ==========
    private static final int PAGE_SIZE = 50;
    private int currentPage = 0;
    private boolean isLoadingMore = false;
    private boolean allLoaded = false;

    // ========== КОЛБЭКИ ==========
    private Consumer<GameData> onGameSelected;
    @Getter
    @Setter
    private Runnable onDataLoaded;
    @Getter
    @Setter
    private Runnable onRefreshComplete;

    // ========== DEPENDENCIES ==========
    @Getter
    @Setter
    private ChessBoardView boardView;
    private RepackProgressDialog repackDialog;
    private boolean isRepacking = false;
    private RepackStatusWidget repackStatusWidget;
    @Getter
    @Setter
    private boolean shouldLoadGameAfterRefresh = true;
    @Getter
    @Setter
    private int restoreSelectionId = -1;

    private final AtomicBoolean isLoading = new AtomicBoolean(false);

    // ========== КОНСТРУКТОР ==========
    public PgnFileBrowser(GameDataSource dataSource, Stage ownerStage) {
        this.dataSource = dataSource;
        this.pgnPath = dataSource.getSourcePath();
        this.browserId = pgnPath.toAbsolutePath().toString();
        this.ownerStage = ownerStage;
        log.info("Created browser for: {} ({})", pgnPath, dataSource.getTitleTag());
    }

    /** Количество активных партий источника (для меню «Окна»). */
    public int getActiveCount() {
        return dataSource.getActiveCount();
    }

    // ========== ПОКАЗ БРАУЗЕРА ==========
    public void show(Consumer<GameData> onGameSelected) {
        this.onGameSelected = onGameSelected;
        createStage();
        loadGames();
        stage.show();
        stage.toFront();
        updateTitle();
    }

    /**
     * Освобождает mmap на .klt (закрывает FileChannel у LazyPgnIndex).
     * Вызывать перед любой записью .klt и при закрытии браузера.
     */
    public void releaseIndexChannel() {
        dataSource.close();
        log.debug("Released index channel for: {}", pgnPath.getFileName());
    }

    // ========== СОЗДАНИЕ ОКНА ==========
    private void createStage() {
        stage = new Stage();
        stage.initModality(Modality.NONE);
        stage.initStyle(StageStyle.DECORATED);

        double windowWidth = getOptimalWindowWidth();
        double windowHeight = getOptimalWindowHeight();

        stage.setMinWidth(MIN_WINDOW_WIDTH);
        stage.setMinHeight(MIN_WINDOW_HEIGHT);

        stage.setWidth(windowWidth);
        stage.setHeight(windowHeight);

        // ========== ОБРАБОТЧИК ИЗМЕНЕНИЯ РАЗМЕРА ОКНА==========
        stage.widthProperty().addListener((obs, oldVal, newVal) -> {
            double newWidth = newVal.doubleValue();
            // Проверяем только на абсолютный максимум (безопасность Gdk)
            if (newWidth > ABSOLUTE_MAX_WIDTH) {
                stage.setWidth(ABSOLUTE_MAX_WIDTH);
            } else {
                updateTableSizes();
            }
        });

        stage.heightProperty().addListener((obs, oldVal, newVal) -> {
            double newHeight = newVal.doubleValue();
            if (newHeight > ABSOLUTE_MAX_HEIGHT) {
                stage.setHeight(ABSOLUTE_MAX_HEIGHT);
            } else {
                updateTableSizes();
            }
        });


        if (ownerStage != null) {
            ownerStage.addEventFilter(WindowEvent.WINDOW_CLOSE_REQUEST, (WindowEvent event) -> {
                log.info("Owner stage closing (filter), closing browser: {}", pgnPath.getFileName());
                if (stage != null && stage.isShowing()) {
                    stage.close();
                    stage = null;
                }
            });
        }

        stage.setTitle(dataSource.getWindowTitle());

        stage.setOnCloseRequest((WindowEvent event) -> {
            releaseIndexChannel();
            PgnBrowserManager.getInstance().onBrowserClosed(this);
            stage.close();
            stage = null;
            log.info("Window closed for: {}", pgnPath);
        });

        BorderPane root = new BorderPane();
        root.setPadding(new Insets(10, 25, 10, 25));

        HBox topPanel = createTopPanel();
        root.setTop(topPanel);

        tableView = createTableView();

        double tableWidth = windowWidth - 50;
        double tableHeight = windowHeight - 180;

        tableView.setPrefWidth(tableWidth);
        tableView.setPrefHeight(tableHeight);

        ScrollPane scrollPane = new ScrollPane(tableView);
        scrollPane.setFitToWidth(true);
        scrollPane.setFitToHeight(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setPrefWidth(tableWidth);
        scrollPane.setPrefHeight(tableHeight);

        root.setCenter(scrollPane);

        VBox bottomContainer = createBottomPanel();
        root.setBottom(bottomContainer);

        initContextMenu();
        setupEventHandlers();

        Scene scene = new Scene(root);
        setupBrowserHotkeys(scene);

        stage.setScene(scene);
    }

    // ========== СОЗДАНИЕ ТАБЛИЦЫ ==========
    @SuppressWarnings("unchecked")
    private TableView<GameTableRow> createTableView() {
        TableView<GameTableRow> table = new TableView<>();
        table.setStyle("-fx-font-size: 13px;");

        double rowHeight = 30;
        table.setRowFactory(tv -> {
            TableRow<GameTableRow> row = new TableRow<>();
            row.setPrefHeight(rowHeight);
            row.setMaxHeight(rowHeight);
            row.setMinHeight(rowHeight);
            return row;
        });

        table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);

        // ========== ШИРИНА КОЛОНОК ==========
        // Используем Math.min(ширина_экрана * 0.88, 30000) — абсолютный максимум
        double totalWidth = getOptimalWindowWidth() - 60;

        idColumn = new TableColumn<>(lang.get(PGN_BROWSER_COLUMN_ID));
        idColumn.setPrefWidth(Math.min(totalWidth * 0.04, 80));
        idColumn.setMinWidth(40);
        idColumn.setMaxWidth(80);
        idColumn.setResizable(false);
        idColumn.setCellValueFactory(new PropertyValueFactory<>("id"));

        whiteEloColumn = new TableColumn<>(lang.get(PGN_BROWSER_COLUMN_WHITE_ELO));
        whiteEloColumn.setPrefWidth(Math.min(totalWidth * 0.04, 70));
        whiteEloColumn.setMinWidth(40);
        whiteEloColumn.setMaxWidth(80);
        whiteEloColumn.setResizable(false);
        whiteEloColumn.setCellValueFactory(new PropertyValueFactory<>("whiteElo"));
        whiteEloColumn.setStyle("-fx-alignment: CENTER;");

        whiteColumn = new TableColumn<>(lang.get(PGN_BROWSER_COLUMN_WHITE));
        whiteColumn.setPrefWidth(Math.min(totalWidth * 0.13, 350));
        whiteColumn.setMinWidth(80);
        whiteColumn.setMaxWidth(400);
        whiteColumn.setCellValueFactory(new PropertyValueFactory<>("white"));

        blackColumn = new TableColumn<>(lang.get(PGN_BROWSER_COLUMN_BLACK));
        blackColumn.setPrefWidth(Math.min(totalWidth * 0.13, 350));
        blackColumn.setMinWidth(80);
        blackColumn.setMaxWidth(400);
        blackColumn.setCellValueFactory(new PropertyValueFactory<>("black"));

        blackEloColumn = new TableColumn<>(lang.get(PGN_BROWSER_COLUMN_BLACK_ELO));
        blackEloColumn.setPrefWidth(Math.min(totalWidth * 0.04, 70));
        blackEloColumn.setMinWidth(40);
        blackEloColumn.setMaxWidth(80);
        blackEloColumn.setResizable(false);
        blackEloColumn.setCellValueFactory(new PropertyValueFactory<>("blackElo"));
        blackEloColumn.setStyle("-fx-alignment: CENTER;");

        resultColumn = new TableColumn<>(lang.get(PGN_BROWSER_COLUMN_RESULT));
        resultColumn.setPrefWidth(Math.min(totalWidth * 0.06, 100));
        resultColumn.setMinWidth(60);
        resultColumn.setMaxWidth(100);
        resultColumn.setResizable(false);
        resultColumn.setCellValueFactory(new PropertyValueFactory<>("result"));
        resultColumn.setStyle("-fx-alignment: CENTER;");

        yearColumn = new TableColumn<>(lang.get(PGN_BROWSER_COLUMN_YEAR));
        yearColumn.setPrefWidth(Math.min(totalWidth * 0.05, 80));
        yearColumn.setMinWidth(50);
        yearColumn.setMaxWidth(80);
        yearColumn.setResizable(false);
        yearColumn.setCellValueFactory(new PropertyValueFactory<>("year"));
        yearColumn.setStyle("-fx-alignment: CENTER;");

        eventColumn = new TableColumn<>(lang.get(PGN_BROWSER_COLUMN_EVENT));
        eventColumn.setPrefWidth(Math.min(totalWidth * 0.10, 250));
        eventColumn.setMinWidth(80);
        eventColumn.setMaxWidth(300);
        eventColumn.setCellValueFactory(new PropertyValueFactory<>("event"));

        ecoColumn = new TableColumn<>(lang.get(PGN_BROWSER_COLUMN_ECO));
        ecoColumn.setPrefWidth(Math.min(totalWidth * 0.05, 80));
        ecoColumn.setMinWidth(45);
        ecoColumn.setMaxWidth(80);
        ecoColumn.setResizable(false);
        ecoColumn.setCellValueFactory(new PropertyValueFactory<>("eco"));
        ecoColumn.setStyle("-fx-alignment: CENTER;");

        movesColumn = new TableColumn<>(lang.get(PGN_BROWSER_COLUMN_MOVES));
        movesColumn.setPrefWidth(60);
        movesColumn.setMinWidth(45);
        movesColumn.setMaxWidth(70);
        movesColumn.setResizable(false);
        movesColumn.setCellValueFactory(new PropertyValueFactory<>("moves"));
        movesColumn.setStyle("-fx-alignment: CENTER;");
        movesColumn.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Integer item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null || item <= 0) {
                    setText("");
                } else {
                    setText(String.valueOf(item));
                }
            }
        });

        bodyColumn = new TableColumn<>(lang.get(PGN_BROWSER_COLUMN_BODY));
        bodyColumn.setPrefWidth(Math.min(totalWidth * 0.25, 600));
        bodyColumn.setMinWidth(80);
        bodyColumn.setMaxWidth(800);

        bodyColumn.setCellFactory(col -> new TableCell<>() {
            private final TextField textField = new TextField();
            private final Tooltip tooltip = new Tooltip();

            {
                textField.setStyle(
                        "-fx-font-family: 'Consolas', monospace; " +
                                "-fx-font-size: 12px; " +
                                "-fx-text-fill: black; " +
                                "-fx-background-color: transparent; " +
                                "-fx-border-color: transparent; " +
                                "-fx-padding: 0 5 0 5;"
                );
                textField.setEditable(false);
                textField.setFocusTraversable(false);
                textField.setMaxHeight(30);
                textField.setMinHeight(30);
                textField.setPrefHeight(30);
                textField.setMaxWidth(Double.MAX_VALUE);

                tooltip.setShowDelay(javafx.util.Duration.millis(500));
                tooltip.setHideDelay(javafx.util.Duration.millis(5000));

                textField.setOnMouseEntered(event -> {
                    String text = textField.getText();
                    if (text != null && !text.isEmpty()) {
                        tooltip.setText(text);
                        tooltip.show(textField, event.getScreenX(), event.getScreenY() + 20);
                    }
                });

                textField.setOnMouseExited(event -> tooltip.hide());

                setGraphic(textField);
                setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
                setPadding(new Insets(0, 0, 0, 0));
                setPrefHeight(30);
                setMinHeight(30);
                setMaxHeight(30);
                setMaxWidth(Double.MAX_VALUE);
            }

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);

                if (empty || item == null) {
                    textField.setText("");
                    tooltip.setText("");
                    setTooltip(null);
                    return;
                }

                textField.setText(item);
                tooltip.setText(item);
            }
        });

        bodyColumn.widthProperty().addListener((obs, oldVal, newVal) -> tableView.refresh());

        bodyColumn.setCellValueFactory(new PropertyValueFactory<>("body"));

        table.getColumns().addAll(
                idColumn,
                whiteEloColumn, whiteColumn,
                blackColumn, blackEloColumn,
                resultColumn, yearColumn, eventColumn, ecoColumn, movesColumn, bodyColumn
        );

        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        table.getSelectionModel().getSelectedItems().addListener(
                (ListChangeListener<GameTableRow>) change -> updateButtonsState()
        );


        // сортировка задаётся только в окне поиска — клики по заголовкам ничего не делают
        table.setSortPolicy(tv -> true);
        idColumn.setSortable(false);
        whiteColumn.setSortable(false);
        blackColumn.setSortable(false);
        resultColumn.setSortable(false);
        yearColumn.setSortable(false);
        eventColumn.setSortable(false);
        ecoColumn.setSortable(false);
        movesColumn.setSortable(false);
        whiteEloColumn.setSortable(false);
        blackEloColumn.setSortable(false);
        bodyColumn.setSortable(false);

        table.getSelectionModel().getSelectedItems().addListener(
                (ListChangeListener<GameTableRow>) change -> {
                    updateButtonsState();
                    // ========== ОБНОВЛЯЕМ СЧЁТЧИК ВЫБРАННЫХ ==========
                    int selectedCount = table.getSelectionModel().getSelectedItems().size();
                    if (selectedLabel != null) {
                        selectedLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_SELECTED), selectedCount));
                    }
                }
        );

        return table;
    }

    private void updateTableSizes() {
        if (stage == null || tableView == null) return;

        double windowWidth = stage.getWidth();
        double windowHeight = stage.getHeight();

        // Ограничиваем только абсолютным максимумом (безопасность Gdk)
        double tableWidth = Math.max(MIN_WINDOW_WIDTH - 50,
                Math.min(windowWidth - 50, ABSOLUTE_MAX_WIDTH - 50));
        double tableHeight = Math.max(200,
                Math.min(windowHeight - 180, ABSOLUTE_MAX_HEIGHT - 180));

        tableView.setPrefWidth(tableWidth);
        tableView.setPrefHeight(tableHeight);

        // Обновляем ширину колонок на основе текущей ширины таблицы
        updateColumnWidths(tableWidth);
    }

    private void updateColumnWidths(double tableWidth) {
        if (tableWidth <= 0 || tableView == null) return;

        double adjustedWidth = tableWidth - 10;

        idColumn.setPrefWidth(Math.min(adjustedWidth * 0.04, 80));
        whiteColumn.setPrefWidth(Math.min(adjustedWidth * 0.13, 350));
        blackColumn.setPrefWidth(Math.min(adjustedWidth * 0.13, 350));
        resultColumn.setPrefWidth(Math.min(adjustedWidth * 0.06, 100));
        yearColumn.setPrefWidth(Math.min(adjustedWidth * 0.05, 80));
        eventColumn.setPrefWidth(Math.min(adjustedWidth * 0.10, 250));
        ecoColumn.setPrefWidth(Math.min(adjustedWidth * 0.05, 80));
        movesColumn.setPrefWidth(60);
        bodyColumn.setPrefWidth(Math.min(adjustedWidth * 0.35, 600));
        whiteEloColumn.setPrefWidth(Math.min(adjustedWidth * 0.04, 80));
        blackEloColumn.setPrefWidth(Math.min(adjustedWidth * 0.04, 80));
    }

    // ========== ИНИЦИАЛИЗАЦИЯ КОНТЕКСТНОГО МЕНЮ ==========
    private void initContextMenu() {
        synchronized (menuLock) {
            if (menuCreated) {
                return;
            }

            log.debug("Creating context menu BEFORE data load");

            ContextMenu tableViewContextMenu = new ContextMenu();

            MenuItem loadItem = new MenuItem(lang.get(PGN_BROWSER_CONTEXT_LOAD));
            loadItem.setOnAction(e -> {
                GameTableRow selected = tableView.getSelectionModel().getSelectedItem();
                if (selected != null) {
                    loadGame(selected);
                }
            });

            MenuItem copyItem = new MenuItem(lang.get(PGN_BROWSER_CONTEXT_COPY));
            copyItem.setOnAction(e -> copySelectedGames());

            MenuItem deleteItem = new MenuItem(lang.get(PGN_BROWSER_CONTEXT_DELETE));
            deleteItem.setStyle("-fx-text-fill: #cc0000;");
            deleteItem.setOnAction(e -> deleteSelectedGames());

            SeparatorMenuItem sep1 = new SeparatorMenuItem();
            SeparatorMenuItem sep2 = new SeparatorMenuItem();

            MenuItem selectAllItem = new MenuItem(lang.get(PGN_BROWSER_CONTEXT_SELECT_ALL));
            selectAllItem.setOnAction(e -> tableView.getSelectionModel().selectAll());

            tableViewContextMenu.getItems().addAll(
                    loadItem,
                    copyItem,
                    sep1,
                    deleteItem,
                    sep2,
                    selectAllItem
            );

            tableView.setContextMenu(tableViewContextMenu);
            menuCreated = true;

            log.debug("Context menu created successfully");
        }
    }

    /**
     * Добавляет горячие клавиши для браузера
     */
    private void setupBrowserHotkeys(Scene scene) {
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            // Игнорируем, если это поле ввода
            if (event.getTarget() instanceof TextInputControl) return;

            // Ctrl+Tab — следующий браузер
            if (event.isControlDown() && !event.isShiftDown() && event.getCode() == KeyCode.TAB) {
                event.consume();
                switchToNextBrowser();
                return;
            }

            // Ctrl+Shift+Tab — предыдущий браузер
            if (event.isControlDown() && event.isShiftDown() && event.getCode() == KeyCode.TAB) {
                event.consume();
                switchToPreviousBrowser();
                return;
            }

            // Ctrl+W — закрыть браузер
            if (event.isControlDown() && event.getCode() == KeyCode.W) {
                event.consume();
                PgnBrowserManager.getInstance().closeBrowser(this);
                return;
            }

            // Ctrl+R — обновить браузер
            if (event.isControlDown() && event.getCode() == KeyCode.R) {
                event.consume();
                if (isShowing()) {
                    setOnRefreshComplete(() -> Platform.runLater(() -> showNotification(lang.get(PGN_BROWSER_REFRESH_COMPLETE))));
                    refresh();
                }
            }
        });
    }

    /**
     * Переключает на следующий браузер
     */
    private void switchToNextBrowser() {
        PgnBrowserManager manager = PgnBrowserManager.getInstance();
        Collection<PgnFileBrowser> browsers = manager.getAllBrowsers();
        if (browsers.isEmpty()) return;

        // Получаем текущий активный браузер
        PgnFileBrowser active = manager.getActiveBrowser();

        // Если активного нет - берём первый
        if (active == null) {
            PgnFileBrowser first = browsers.iterator().next();
            first.showWindow();
            manager.setActiveBrowser(first);
            return;
        }

        // Находим следующий браузер
        boolean found = false;
        PgnFileBrowser next = null;
        for (PgnFileBrowser b : browsers) {
            if (found) {
                next = b;
                break;
            }
            if (b == active) {
                found = true;
            }
        }
        if (next == null) {
            next = browsers.iterator().next();
        }

        // Активируем следующий браузер
        next.showWindow();
        manager.setActiveBrowser(next);  // <-- Та же логика, что в меню
    }

    /**
     * Переключает на предыдущий браузер
     */
    private void switchToPreviousBrowser() {
        PgnBrowserManager manager = PgnBrowserManager.getInstance();
        Collection<PgnFileBrowser> browsers = manager.getAllBrowsers();
        if (browsers.isEmpty()) return;

        PgnFileBrowser active = manager.getActiveBrowser();

        if (active == null) {
            PgnFileBrowser last = null;
            for (PgnFileBrowser b : browsers) {
                last = b;
            }
            if (last != null) {
                last.showWindow();
                manager.setActiveBrowser(last);
            }
            return;
        }

        // Находим предыдущий браузер
        PgnFileBrowser prev = null;
        PgnFileBrowser lastSeen = null;
        for (PgnFileBrowser b : browsers) {
            if (b == active) {
                prev = lastSeen;
                break;
            }
            lastSeen = b;
        }

        if (prev == null) {
            // Если не нашли предыдущий - берём последний
            for (PgnFileBrowser b : browsers) {
                prev = b;
            }
        }

        if (prev != null) {
            prev.showWindow();
            manager.setActiveBrowser(prev);
        }
    }

    // ========== ОБНОВЛЕНИЕ СОСТОЯНИЯ КНОПОК ==========
    public void updateButtonsState() {
        int selectedCount = tableView.getSelectionModel().getSelectedItems().size();
        boolean singleSelected = selectedCount == 1;
        boolean hasSelected = selectedCount > 0;

        if (editButton != null) editButton.setDisable(!singleSelected || !dataSource.supportsHeaderEdit());
        if (duplicateButton != null) duplicateButton.setDisable(!singleSelected);
        if (deleteButton != null) {
            deleteButton.setDisable(!hasSelected);
            if (hasSelected) {
                deleteButton.setText(String.format(lang.get(PGN_BROWSER_BUTTON_DELETE_COUNT), selectedCount));
            } else {
                deleteButton.setText(lang.get(PGN_BROWSER_BUTTON_DELETE));
            }
        }
        if (copyButton != null) copyButton.setDisable(!hasSelected);

        if (pasteButton != null) {
            pasteButton.setDisable(!PgnBrowserManager.getInstance().canPaste(this));
        }
    }

    // ========== ВЕРХНЯЯ ПАНЕЛЬ ==========
    private HBox createTopPanel() {
        HBox topPanel = new HBox(10);
        topPanel.setPadding(new Insets(0, 0, 10, 0));
        topPanel.setAlignment(Pos.CENTER_LEFT);

        searchButton = new Button(lang.get(PGN_SEARCH_BUTTON));
        searchButton.setStyle("-fx-font-weight: bold;");
        searchButton.setOnAction(e -> openSearchDialog());

        resetFilterButton = new Button(lang.get(PGN_SEARCH_RESET));
        resetFilterButton.setDisable(true);
        resetFilterButton.setOnAction(e -> resetCriteria());

        activeFilterLabel = new Label("");
        activeFilterLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #5a3e1b;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        statusLabel = new Label(lang.get(PGN_BROWSER_STATUS_LOADING));
        progressIndicator = new ProgressIndicator();
        progressIndicator.setPrefSize(20, 20);
        progressIndicator.setVisible(false);

        topPanel.getChildren().addAll(
                searchButton, resetFilterButton, activeFilterLabel,
                spacer, statusLabel, progressIndicator
        );

        return topPanel;
    }

    // ========== НИЖНЯЯ ПАНЕЛЬ ==========
    private VBox createBottomPanel() {
        VBox bottomContainer = new VBox(5);
        bottomContainer.setPadding(new Insets(10, 0, 0, 0));

        // ========== ПАНЕЛЬ УПРАВЛЕНИЯ ОКНОМ ==========
        HBox windowControlPanel = new HBox(8);
        windowControlPanel.setPadding(new Insets(5, 10, 5, 10));
        windowControlPanel.setAlignment(Pos.CENTER_RIGHT);
        windowControlPanel.setStyle("-fx-background-color: #e8e0d8; -fx-background-radius: 4;");

        // Кнопка Свернуть
        Button minimizeButton = new Button("—");
        minimizeButton.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-background-color: transparent; -fx-cursor: hand; -fx-padding: 2 10 2 10;");
        minimizeButton.setTooltip(new Tooltip(lang.get(SHORTCUT_MINIMIZE_BROWSER)));
        minimizeButton.setOnAction(e -> {
            if (stage != null) stage.setIconified(true);
        });

        // Кнопка Развернуть
        Button maximizeButton = new Button("⛶");
        maximizeButton.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-background-color: transparent; -fx-cursor: hand; -fx-padding: 2 10 2 10;");
        maximizeButton.setTooltip(new Tooltip(lang.get(SHORTCUT_MAXIMIZE_BROWSER)));
        maximizeButton.setOnAction(e -> {
            if (stage != null) {
                stage.setMaximized(!stage.isMaximized());
                // текст кнопки меняется автоматически через listener
            }
        });

        // Обновление состояния кнопки
        if (stage != null) {
            stage.maximizedProperty().addListener((obs, oldVal, newVal) ->
                    maximizeButton.setTooltip(new Tooltip(lang.get(SHORTCUT_MAXIMIZE_BROWSER))));
        }

        // Кнопка Закрыть (красная)
        Button closeWindowButton = new Button("✕");
        closeWindowButton.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-background-color: transparent; -fx-cursor: hand; -fx-padding: 2 10 2 10; -fx-text-fill: #cc0000;");
        closeWindowButton.setTooltip(new Tooltip(lang.get(SHORTCUT_CLOSE_BROWSER)));
        closeWindowButton.setOnAction(e -> PgnBrowserManager.getInstance().closeBrowser(this));

        windowControlPanel.getChildren().addAll(minimizeButton, maximizeButton, closeWindowButton);

        // ========== ПАНЕЛЬ КНОПОК ДЕЙСТВИЙ ==========
        buttonPanel = createButtonPanel();
        buttonPanel.setPadding(new Insets(0, 0, 5, 0));

        // ========== СТАТУС-ПАНЕЛЬ ==========
        HBox statusPanel = new HBox(15);
        statusPanel.setPadding(new Insets(10, 0, 0, 0));

        totalLabel = new Label(String.format(lang.get(PGN_BROWSER_STATUS_TOTAL), 0));
        selectedLabel = new Label(String.format(lang.get(PGN_BROWSER_STATUS_SELECTED), 0));

        Label pageInfo = new Label(String.format(lang.get(PGN_BROWSER_STATUS_SHOWN), 0, 0));
        pageInfo.setId("pageInfo");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        // Кнопка закрытия (старая, можно оставить или убрать)
        Button closeButton = new Button(lang.get(PGN_BROWSER_STATUS_CLOSE));
        closeButton.setOnAction(e -> PgnBrowserManager.getInstance().closeBrowser(this));

        statusPanel.getChildren().addAll(
                totalLabel,
                selectedLabel,
                spacer,
                pageInfo,
                closeButton
        );

        bottomContainer.getChildren().addAll(windowControlPanel, buttonPanel, statusPanel);
        return bottomContainer;
    }

    // ========== ПАНЕЛЬ КНОПОК ==========
    private HBox createButtonPanel() {
        HBox box = new HBox(10);
        box.setPadding(new Insets(5, 0, 5, 0));
        box.setAlignment(Pos.CENTER_LEFT);

        editButton = new Button(lang.get(PGN_BROWSER_BUTTON_EDIT));
        editButton.setStyle("-fx-background-color: #4CAF50; -fx-text-fill: white;");
        editButton.setOnAction(e -> editSelectedGame());
        editButton.setDisable(true);

        deleteButton = new Button(lang.get(PGN_BROWSER_BUTTON_DELETE));
        deleteButton.setStyle("-fx-background-color: #f44336; -fx-text-fill: white;");
        deleteButton.setOnAction(e -> deleteSelectedGames());
        deleteButton.setDisable(true);

        duplicateButton = new Button(lang.get(PGN_BROWSER_BUTTON_DUPLICATE));
        duplicateButton.setStyle("-fx-background-color: #2196F3; -fx-text-fill: white;");
        duplicateButton.setOnAction(e -> duplicateSelectedGame());
        duplicateButton.setDisable(true);

        copyButton = new Button(lang.get(PGN_BROWSER_BUTTON_COPY));
        copyButton.setStyle("-fx-background-color: #FF9800; -fx-text-fill: white; -fx-font-weight: bold;");
        copyButton.setOnAction(e -> copySelectedGames());
        copyButton.setDisable(true);

        pasteButton = new Button(lang.get(PGN_BROWSER_BUTTON_PASTE));
        pasteButton.setStyle("-fx-background-color: #9C27B0; -fx-text-fill: white; -fx-font-weight: bold;");
        pasteButton.setOnAction(e -> pasteGames());
        pasteButton.setDisable(true);

        repackButton = new Button(lang.get(PGN_BROWSER_BUTTON_REPACK));
        repackButton.setStyle("-fx-background-color: #FF9800; -fx-text-fill: white; -fx-font-weight: bold;");
        repackButton.setOnAction(e -> manualRepack());
        repackButton.setDisable(true);

        repackStatusWidget = new RepackStatusWidget();

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        box.getChildren().addAll(
                editButton,
                deleteButton,
                duplicateButton,
                copyButton,
                pasteButton,
                repackButton,
                spacer,
                repackStatusWidget
        );

        return box;
    }

    public void updateStatus() {
        updateTitle();
        PgnBrowserManager.getInstance().notifyBrowserListChanged();
    }

    // ========== ОБРАБОТЧИКИ СОБЫТИЙ ==========
    private void setupEventHandlers() {
        tableView.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                int selectedCount = tableView.getSelectionModel().getSelectedItems().size();
                if (selectedCount == 1) {
                    GameTableRow selected = tableView.getSelectionModel().getSelectedItem();
                    if (selected != null) {
                        loadGame(selected);
                    }
                }
            }
        });

        tableView.setOnKeyPressed(event -> {
            if (isRepacking) {
                event.consume();
                return;
            }

            if (event.isControlDown() && event.getCode() == KeyCode.A) {
                tableView.getSelectionModel().selectAll();
                event.consume();
                return;
            }

            switch (event.getCode()) {
                case DELETE -> {
                    deleteSelectedGames();
                    event.consume();
                }
                case ENTER -> {
                    if (event.isControlDown()) {
                        editSelectedGame();
                        event.consume();
                    } else {
                        int selectedCount = tableView.getSelectionModel().getSelectedItems().size();
                        if (selectedCount == 1) {
                            GameTableRow selected = tableView.getSelectionModel().getSelectedItem();
                            if (selected != null) {
                                loadGame(selected);
                                event.consume();
                            }
                        } else if (selectedCount >= 2) {
                            startMultiGameLoad();
                            event.consume();
                        }
                    }
                }
                case D -> {
                    if (event.isControlDown()) {
                        duplicateSelectedGame();
                        event.consume();
                    }
                }
                default -> {
                }
            }
        });
    }

    // ========== ЗАГРУЗКА ДАННЫХ ==========
    private void loadGames() {
        log.debug("loadGames() started: {}", pgnPath.getFileName());

        if (!isLoading.compareAndSet(false, true)) {
            log.debug("loadGames already in progress, skipping");
            return;
        }

        progressIndicator.setVisible(true);
        statusLabel.setText(lang.get(PGN_BROWSER_STATUS_LOADING_INDEX));
        currentPage = 0;
        allLoaded = false;
        searchGeneration++;

        Platform.runLater(tableView.getItems()::clear);

        new Thread(() -> {
            try {
                long startTime = System.currentTimeMillis();

                dataSource.reload();

                final int active = dataSource.getActiveCount();
                final SearchCriteria c = (criteria == null) ? SearchCriteria.empty() : criteria;
                final long gen = ++searchGeneration;
                final int total = dataSource.count(c);

                Platform.runLater(() -> {
                    if (gen == searchGeneration) {
                        visibleTotal = total;
                    }
                    progressIndicator.setVisible(false);
                    showFirstPage();
                    updateFilterUi();
                    selectedLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_SELECTED), 0));
                    setupPagination();
                    updateRepackStatus();
                    checkAutoRepack();
                    updateTitle();
                    updateButtonsState();
                    updateStatus();

                    log.debug("Source loaded in {} ms ({} active, {} visible)",
                            System.currentTimeMillis() - startTime, active, visibleTotal);

                    if (onDataLoaded != null) onDataLoaded.run();
                    if (onRefreshComplete != null) Platform.runLater(onRefreshComplete);
                });

            } catch (Exception e) {
                log.error("Failed to load source: {}", pgnPath.getFileName(), e);
                Platform.runLater(() -> {
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ERROR), e.getMessage()));
                    progressIndicator.setVisible(false);
                });
            } finally {
                isLoading.set(false);
            }
        }, "browser-load").start();
    }

    /**
     * Мультизагрузка выбранных партий: собирает временную Polyglot-книгу
     * и загружает её через MainController.loadMultiGameBook().
     */
    private void startMultiGameLoad() {

        if (dataSource == null || !dataSource.supportsBookBuild()) {
            showNotification(lang.get(LanguageKeys.FEATURE_NOT_IMPLEMENTED));
            return;
        }

        List<GameTableRow> selected = new ArrayList<>(tableView.getSelectionModel().getSelectedItems());

        if (selected.size() < 2) return;
        if (selected.size() > PgnBrowserManager.MAX_MULTI_GAME_LOAD) {
            showNotification(String.format(lang.get(PGN_BROWSER_MSG_MULTI_LIMIT),
                    selected.size(), PgnBrowserManager.MAX_MULTI_GAME_LOAD));
            return;
        }

        // Активные партии выбранных строк (одинаково для .pgn и .kbf)
        List<GameIndexEntry> entries = new ArrayList<>();
        for (GameTableRow row : selected) {
            GameIndexEntry entry = row.getIndexEntry();
            if (entry == null || entry.isDeleted()) continue;
            entries.add(entry);
        }

        if (entries.isEmpty()) {
            showNotification(lang.get(PGN_BROWSER_MSG_COPY_SKIPPED_DELETED));
            return;
        }

        final GameDataSource source = dataSource;
        final Path sourcePath = source.getSourcePath();

        // Проверка места во временной папке
        Path tempBook = MultiGameBookBuilder.buildTempPath(sourcePath);
        Path tempDir = tempBook.getParent();
        if (tempDir != null) {
            long estimated = (long) entries.size() * 300;
            long required = estimated * 3;
            long free = tempDir.toFile().getFreeSpace();
            if (free > 0 && free < required) {
                showError(lang.get(PGN_BROWSER_DISK_SPACE_ERROR),
                        String.format("Нужно ~%d MB, доступно %d MB",
                                required / (1024 * 1024), free / (1024 * 1024)));
                return;
            }
        }

        // Удаляем старый временный файл
        try { Files.deleteIfExists(tempBook); }
        catch (IOException e) { log.warn("Failed to delete old temp book: {}", e.getMessage()); }

        // Прогресс-диалог
        ProgressDialog progressDialog = new ProgressDialog(
                lang.get(LanguageKeys.MULTI_GAME_LOAD_TITLE),
                String.format(lang.get(LanguageKeys.MULTI_GAME_PREPARING), entries.size()));
        progressDialog.show();
        progressDialog.setOnCancel(() -> {});

        setOperationsEnabled(false);
        progressIndicator.setVisible(true);
        statusLabel.setText(String.format(lang.get(LanguageKeys.MULTI_GAME_IN_PROGRESS), entries.size()));

        int gameCount = entries.size();

        new Thread(() -> {
            try {
                MultiGameBookBuilder.BuildResult result = MultiGameBookBuilder.buildForSource(
                        source,
                        entries,
                        tempBook,
                        PgnToBookConverter.BuildOptions.forMultiGame(),
                        (progress, status) -> Platform.runLater(() ->
                                progressDialog.updateProgress(progress, status,
                                        String.format(lang.get(LanguageKeys.MULTI_GAME_PROGRESS),
                                                (int) (progress * gameCount), gameCount)))
                );

                progressDialog.close();

                if (result.isEmpty()) {
                    Platform.runLater(() -> {
                        setOperationsEnabled(true);
                        progressIndicator.setVisible(false);
                        statusLabel.setText(lang.get(PGN_BROWSER_STATUS_READY));
                        showNotification(lang.get(LanguageKeys.BOOK_EXPORT_EMPTY_RESULT));
                        try { Files.deleteIfExists(tempBook); } catch (IOException ignored) {}
                    });
                    return;
                }

                Platform.runLater(() -> {
                    setOperationsEnabled(true);
                    progressIndicator.setVisible(false);
                    statusLabel.setText(lang.get(PGN_BROWSER_STATUS_READY));

                    // ========== СВОРАЧИВАЕМ БРАУЗЕР ==========
                    if (stage != null) {
                        stage.setIconified(true);
                    }

                    if (boardView != null && boardView.getMainController() != null) {
                        boardView.getMainController().loadMultiGameBook(
                                tempBook.toFile(), sourcePath, result.gamesProcessed());
                    } else {
                        log.error("boardView or mainController is null");
                        showError(lang.get(LanguageKeys.MULTI_GAME_ERROR_GENERIC), lang.get(LanguageKeys.MULTI_GAME_ERROR_LOAD));
                        try { Files.deleteIfExists(tempBook); } catch (IOException ignored) {}
                    }
                });

            } catch (Exception e) {
                log.error("Multi-game load failed", e);
                Platform.runLater(() -> {
                    progressDialog.close();
                    setOperationsEnabled(true);
                    progressIndicator.setVisible(false);
                    statusLabel.setText(lang.get(PGN_BROWSER_STATUS_READY));
                    showError(lang.get(LanguageKeys.MULTI_GAME_ERROR_TITLE), e.getMessage());
                    try { Files.deleteIfExists(tempBook); } catch (IOException ignored) {}
                });
            }
        }).start();
    }

    /**
     * Добавляет только что сохранённую (append) партию в таблицу и в in-memory индекс,
     * без перезагрузки всего .klt.
     */
    public void onEntryAppended(GameIndexEntry entry) {
        if (entry == null) return;

        dataSource.notifyAppended(entry);

        Platform.runLater(() -> {
            applyCriteria();
            updateFilterUi();
            updateTitle();
        });
    }

    public void loadFirstGame() {
        new Thread(() -> {
            final List<GameIndexEntry> first = dataSource.query(criteria, 0, 1);
            if (first.isEmpty()) {
                log.warn("No games to load (query returned 0)");
                return;
            }

            final GameIndexEntry entry = first.get(0);
            final LightGameEntry light = LightGameEntry.fromFull(entry);

            Platform.runLater(() -> {
                int index = -1;
                for (int i = 0; i < tableView.getItems().size(); i++) {
                    LightGameEntry le = tableView.getItems().get(i).getLightEntry();
                    if (le != null && le.id() == light.id()) {
                        index = i;
                        break;
                    }
                }

                if (index >= 0) {
                    currentGameIndex = index;
                    tableView.getSelectionModel().clearSelection();
                    tableView.getSelectionModel().select(index);
                    tableView.scrollTo(index);
                    loadGame(index);
                } else {
                    GameTableRow row = new GameTableRow(1, light, "", this);
                    row.setIndexEntry(entry);
                    loadGame(row);
                }
            });
        }, "browser-first-game").start();
    }

    // ========== ПАГИНАЦИЯ ==========
    private void setupPagination() {
        ScrollBar verticalScrollBar = findVerticalScrollBar(tableView);
        if (verticalScrollBar != null) {
            verticalScrollBar.valueProperty().addListener((obs, oldVal, newVal) -> {
                if (isLoadingMore || allLoaded) return;
                if (newVal.doubleValue() > 0.95) {
                    loadMoreRows();
                }
            });
        }
    }

    private ScrollBar findVerticalScrollBar(TableView<?> tableView) {
        for (Node node : tableView.lookupAll(".scroll-bar")) {
            if (node instanceof ScrollBar bar) {
                if (bar.getOrientation() == Orientation.VERTICAL) {
                    return bar;
                }
            }
        }
        return null;
    }

    private void loadMoreRows() {
        if (isLoadingMore || allLoaded) return;
        statusLabel.setText(lang.get(PGN_BROWSER_STATUS_LOADING_MORE));
        loadMoreRowsInternal();
    }

    private void loadMoreRowsInternal() {
        if (!Platform.isFxApplicationThread()) {
            Platform.runLater(this::loadMoreRowsInternal);
            return;
        }

        final int totalSize = visibleTotal;
        final int startIndex = currentPage * PAGE_SIZE;

        if (startIndex >= totalSize) {
            allLoaded = true;
            isLoadingMore = false;
            if (totalSize == 0) {
                statusLabel.setText(lang.get(PGN_SEARCH_STATUS_NONE));
            } else {
                statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ALL_LOADED_WITH_COUNT), totalSize));
            }
            return;
        }

        isLoadingMore = true;
        final SearchCriteria c = (criteria == null) ? SearchCriteria.empty() : criteria;
        final long gen = searchGeneration;

        new Thread(() -> {
            long tp = System.currentTimeMillis();
            List<GameIndexEntry> entries = dataSource.query(c, startIndex, PAGE_SIZE);

            long tpage = System.currentTimeMillis();

            log.info("Page query: {} rows in {} ms", entries.size(), System.currentTimeMillis() - tp);

            final List<GameTableRow> page = new ArrayList<>(entries.size());
            int seq = startIndex;
            for (GameIndexEntry e : entries) {
                GameTableRow row = new GameTableRow(++seq, LightGameEntry.fromFull(e), "", this);
                row.setIndexEntry(e);
                long tr = System.currentTimeMillis();
                try {
                    String body = ChessSymbols.convertToChessSymbols(extractBody(dataSource.readGame(e)));
                    if (body.length() > 150) body = body.substring(0, 150) + "...";
                    row.setBody(body);
                } catch (Exception ex) {
                    log.trace("Failed to load body for game {}", e.getId());
                }

                long took = System.currentTimeMillis() - tr;
                if (took > 300) {
                    log.info("readGame id={} took {} ms", e.getId(), took);
                }
                page.add(row);
            }
            log.info("Page built: {} rows in {} ms", page.size(), System.currentTimeMillis() - tpage);

            Platform.runLater(() -> {
                if (gen != searchGeneration) return;
                tableView.getItems().addAll(page);
                currentPage++;
                isLoadingMore = false;
                updatePaginationStatus(totalSize);
            });
        }, "browser-page").start();
    }

    /** GameData по заголовкам файла: строится без parse(), дерево не нужно. */
    private GameData buildGameData(Map<String, String> h, String rawBody, LightGameEntry light) {
        String fen = h.getOrDefault("FEN", "");
        boolean isSetUp = "1".equals(h.getOrDefault("SetUp", "0"));

        String pt = h.getOrDefault("PositionType", "");
        String positionType = pt.isEmpty()
                ? (isSetUp && !fen.isEmpty() ? "position" : "game")
                : pt;

        return new GameData(
                h.getOrDefault("White", "?"),
                h.getOrDefault("Black", "?"),
                h.getOrDefault("Result", "*"),
                h.getOrDefault("WhiteElo", "?"),
                h.getOrDefault("BlackElo", "?"),
                h.getOrDefault("Event", "?"),
                h.getOrDefault("Site", "?"),
                h.getOrDefault("Round", "?"),
                h.getOrDefault("Subround", "?"),
                PgnParser.parseDate(h.getOrDefault("Date", "")),
                h.getOrDefault("ECO", "?"),
                h.getOrDefault("Opening", "?"),
                h.getOrDefault("Variation", "?"),
                h.getOrDefault("Annotator", "?"),
                h.getOrDefault("WhiteTeam", "?"),
                h.getOrDefault("BlackTeam", "?"),
                h.getOrDefault("Source", "?"),
                h.getOrDefault("WhiteFideId", "?"),
                h.getOrDefault("BlackFideId", "?"),
                h.getOrDefault("TimeControl", "?"),
                resolvePlyCountFromHeaders(h, light),
                rawBody,
                fen,
                isSetUp,
                positionType,
                "true".equalsIgnoreCase(h.getOrDefault("Deleted", "false"))
        );
    }

    private String resolvePlyCountFromHeaders(Map<String, String> h, LightGameEntry light) {
        String header = h.get("PlyCount");
        if (header != null) {
            String t = header.trim();
            if (!t.isEmpty() && !"?".equals(t)) {
                try {
                    int v = Integer.parseInt(t);
                    if (v > 0) return String.valueOf(v);
                } catch (NumberFormatException ignored) { }
            }
        }
        if (light != null && light.plyCount() > 0) return String.valueOf(light.plyCount());
        return "?";
    }

    // ========== ФИЛЬТРАЦИЯ ==========

    private void updatePaginationStatus(int totalSize) {
        int shown = tableView.getItems().size();
        statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_LOADED), shown, totalSize));
        if (currentPage * PAGE_SIZE >= totalSize) {
            allLoaded = true;
            statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ALL_LOADED_WITH_COUNT), totalSize));
        }
    }

    // ========== ПОИСК / СОРТИРОВКА (критерии) ==========

    private void openSearchDialog() {
        PgnSearchDialog dlg = new PgnSearchDialog(stage, criteria);
        SearchCriteria result = dlg.showAndWait();
        if (result == null) return;
        this.criteria = result;
        applyCriteria();
    }

    private void resetCriteria() {
        this.criteria = SearchCriteria.empty();
        applyCriteria();
    }

    /** Пересчитать выборку по текущим критериям (быстро — если фильтра нет; иначе фон-скан). */
    private void applyCriteria() {
        if (!Platform.isFxApplicationThread()) {
            Platform.runLater(this::applyCriteria);
            return;
        }

        final SearchCriteria c = (criteria == null) ? SearchCriteria.empty() : criteria;
        final long gen = ++searchGeneration;

        progressIndicator.setVisible(true);
        statusLabel.setText(lang.get(PGN_SEARCH_STATUS_SEARCHING));

        new Thread(() -> {
            try {
                final int total = dataSource.count(c);
                Platform.runLater(() -> {
                    if (gen != searchGeneration) return;
                    visibleTotal = total;
                    progressIndicator.setVisible(false);
                    showFirstPage();
                    updateFilterUi();
                });
            } catch (Exception e) {
                log.error("Search failed", e);
                Platform.runLater(() -> {
                    if (gen != searchGeneration) return;
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ERROR), e.getMessage()));
                });
            }
        }, "pgn-search").start();
    }

    private void showFirstPage() {
        currentPage = 0;
        allLoaded = false;
        isLoadingMore = false;
        tableView.getItems().clear();
        updateCounters();
        loadMoreRowsInternal();
    }

    private void updateCounters() {
        int total = visibleTotal;
        totalLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_TOTAL), total));

        SearchCriteria c = (criteria == null) ? SearchCriteria.empty() : criteria;
        if (c.hasFilter() || c.hasSort()) {
            statusLabel.setText(String.format(lang.get(PGN_SEARCH_STATUS_FOUND), total, dataSource.getActiveCount()));
        } else if (total > 0) {
            statusLabel.setText(lang.get(PGN_BROWSER_STATUS_READY));
        }
    }

    private void updateFilterUi() {
        SearchCriteria c = (criteria == null) ? SearchCriteria.empty() : criteria;
        boolean active = c.hasFilter() || c.hasSort();
        resetFilterButton.setDisable(!active);
        activeFilterLabel.setText(active ? formatCriteria(c) : "");
    }

    private String formatCriteria(SearchCriteria c) {
        StringBuilder sb = new StringBuilder();
        if (c.white() != null) sb.append(lang.get(SAVE_LABEL_WHITE)).append(" ~ ").append(c.white()).append("; ");
        if (c.black() != null) sb.append(lang.get(SAVE_LABEL_BLACK)).append(" ~ ").append(c.black()).append("; ");
        if (c.ignoreColours()) sb.append(lang.get(PGN_BROWSER_SEARCH_ELO_BOTH)).append("; ");
        if (c.event() != null) sb.append(lang.get(SAVE_LABEL_EVENT)).append(" ~ ").append(c.event()).append("; ");
        if (c.opening() != null) sb.append(lang.get(SAVE_LABEL_OPENING)).append(" ~ ").append(c.opening()).append("; ");
        if (c.ecoFrom() != null || c.ecoTo() != null) sb.append("ECO ").append(c.ecoFrom()).append("–").append(c.ecoTo()).append("; ");
        if (c.yearFrom() != null || c.yearTo() != null) sb.append(lang.get(SAVE_LABEL_YEAR)).append(" ").append(c.yearFrom()).append("–").append(c.yearTo()).append("; ");
        if (c.movesFrom() != null || c.movesTo() != null) sb.append(lang.get(PGN_BROWSER_COLUMN_MOVES)).append(" ").append(c.movesFrom()).append("–").append(c.movesTo()).append("; ");
        if (c.whiteEloFrom() != null || c.whiteEloTo() != null) sb.append(lang.get(SAVE_LABEL_ELO_WHITE)).append(" ").append(c.whiteEloFrom()).append("–").append(c.whiteEloTo()).append("; ");
        if (c.blackEloFrom() != null || c.blackEloTo() != null) sb.append(lang.get(SAVE_LABEL_ELO_BLACK)).append(" ").append(c.blackEloFrom()).append("–").append(c.blackEloTo()).append("; ");
        if (c.result1() != null) sb.append(lang.get(SAVE_LABEL_RESULT)).append(" ").append(c.result1()).append("; ");
        if (c.result2() != null) sb.append(lang.get(SAVE_LABEL_RESULT)).append(" ").append(c.result2()).append("; ");
        if (c.hasSort()) sb.append(lang.get(PGN_SEARCH_SORT_LABEL)).append(" ").append(c.sortGroup());

        return String.format(lang.get(PGN_SEARCH_ACTIVE_FILTER), sb.toString().trim());
    }

    // ========== ЗАГРУЗКА ПАРТИИ ПО ИНДЕКСУ ==========
    private void loadGame(int index) {
        if (index < 0 || index >= tableView.getItems().size()) {
            log.warn("Invalid game index: {}", index);
            return;
        }

        GameTableRow row = tableView.getItems().get(index);
        if (row != null) {
            currentGameIndex = index;
            loadGame(row);
        }
    }

    // ========== ЗАГРУЗКА ПАРТИИ ПО СТРОКЕ ==========
    private void loadGame(GameTableRow row) {
        if (row == null) {
            log.warn("loadGame: row is null");
            return;
        }

        int index = tableView.getItems().indexOf(row);
        if (index >= 0) {
            currentGameIndex = index;
            tableView.getSelectionModel().clearSelection();
            tableView.getSelectionModel().select(index);
            tableView.scrollTo(index);
        }

        final GameIndexEntry entry = row.getIndexEntry();
        if (entry == null) {
            showNotification(String.format(lang.get(PGN_BROWSER_MSG_LOAD_ERROR), row.getId()));
            return;
        }

        progressIndicator.setVisible(true);
        statusLabel.setText(lang.get(PGN_BROWSER_STATUS_LOADING_GAME));

        new Thread(() -> {
            long tl = System.currentTimeMillis();
            try {
                String pgnContent = dataSource.readGame(entry);

                log.info("loadGame id={} readGame {} ms ({} chars)", entry.getId(),
                        System.currentTimeMillis() - tl, pgnContent.length());

                Map<String, String> headers = HeaderParser.scanHeaders(pgnContent);
                final GameData gameData = buildGameData(headers, extractBody(pgnContent), row.getLightEntry());

                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(lang.get(PGN_BROWSER_STATUS_READY));

                    PgnBrowserManager.getInstance().setActiveBrowser(this);
                    updateStatus();

                    if (onGameSelected != null) {
                        onGameSelected.accept(gameData);
                    } else {
                        log.warn("[LOAD-GAME] onGameSelected is NULL");
                    }
                });

            } catch (Exception e) {
                log.error("Failed to load game", e);
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ERROR), e.getMessage()));
                    showNotification(String.format(lang.get(PGN_BROWSER_MSG_LOAD_ERROR), e.getMessage()));
                });
            }
        }, "browser-load-game").start();
    }

    // ========== НАВИГАЦИЯ ==========
    public void loadNextGame() {
        int total = tableView.getItems().size();
        if (total == 0) {
            log.debug("No next game to load");
            return;
        }

        if (currentGameIndex < 0 || currentGameIndex >= total) {
            currentGameIndex = 0;
        } else {
            currentGameIndex = (currentGameIndex + 1) % total;
        }

        // ========== ПРОВЕРЯЕМ, ЧТО ПАРТИЯ НЕ УДАЛЕНА ==========
        GameTableRow row = tableView.getItems().get(currentGameIndex);
        if (row != null && row.getIndexEntry() != null && row.getIndexEntry().isDeleted()) {
            // Пропускаем удалённую партию
            loadNextGame();
            return;
        }

        log.debug("Loading next game: index={}, total={}", currentGameIndex, total);

        tableView.getSelectionModel().clearSelection();
        tableView.getSelectionModel().select(currentGameIndex);
        tableView.scrollTo(currentGameIndex);

        loadGame(currentGameIndex);
    }

    public void loadPreviousGame() {
        int total = tableView.getItems().size();
        if (total == 0) {
            log.debug("No previous game to load");
            return;
        }

        if (currentGameIndex < 0 || currentGameIndex >= total) {
            currentGameIndex = 0;
        } else {
            currentGameIndex = (currentGameIndex - 1 + total) % total;
        }

        // ========== ПРОВЕРЯЕМ, ЧТО ПАРТИЯ НЕ УДАЛЕНА ==========
        GameTableRow row = tableView.getItems().get(currentGameIndex);
        if (row != null && row.getIndexEntry() != null && row.getIndexEntry().isDeleted()) {
            // Пропускаем удалённую партию
            loadPreviousGame();
            return;
        }

        log.debug("Loading previous game: index={}, total={}", currentGameIndex, total);

        tableView.getSelectionModel().clearSelection();
        tableView.getSelectionModel().select(currentGameIndex);
        tableView.scrollTo(currentGameIndex);

        loadGame(currentGameIndex);
    }

    public boolean hasGames() {
        return tableView != null && !tableView.getItems().isEmpty();
    }

    // ========== РЕДАКТИРОВАНИЕ ==========
    private void editSelectedGame() {
        if (isRepacking) {
            showNotification(lang.get(PGN_BROWSER_MSG_REPACK_IN_PROGRESS));
            return;
        }

        int selectedCount = tableView.getSelectionModel().getSelectedItems().size();
        if (selectedCount != 1) {
            showNotification(lang.get(PGN_BROWSER_MSG_SELECT_ONE));
            return;
        }

        GameTableRow selected = tableView.getSelectionModel().getSelectedItem();
        if (selected == null || selected.getIndexEntry() == null) {
            showNotification(lang.get(PGN_BROWSER_MSG_EDIT_UNAVAILABLE));
            return;
        }

        // ========== ОТКРЫВАЕМ ДИАЛОГ РЕДАКТИРОВАНИЯ ЗАГОЛОВКОВ ==========
        progressIndicator.setVisible(true);
        statusLabel.setText(lang.get(PGN_BROWSER_EDIT_LOADING));

        new Thread(() -> {
            try {
                // 1. Загружаем полное содержимое партии
                String fullPgn = dataSource.readGame(selected.getIndexEntry());

                // 2. Парсим в GameData
                Map<String, String> headers = HeaderParser.scanHeaders(fullPgn);
                String body = extractBody(fullPgn);
                GameData gameData = buildGameData(headers, body, selected.getLightEntry());

                // 3. Получаем ID из записи индекса
                int gameId = selected.getIndexEntry().getId();

                // 4. Показываем диалог редактирования в UI потоке
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);

                    EditGameHeadersDialog dialog = new EditGameHeadersDialog(
                            stage,
                            gameData,
                            body,
                            gameId
                    );

                    GameData updatedGameData = dialog.showAndWait();

                    if (updatedGameData != null) {
                        // Сохраняем изменения
                        saveEditedGame(updatedGameData, selected);
                    } else {
                        statusLabel.setText(lang.get(PGN_BROWSER_STATUS_READY));
                    }
                });

            } catch (Exception e) {
                log.error("Failed to load game for editing", e);
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ERROR), e.getMessage()));
                    showNotification(String.format(lang.get(PGN_BROWSER_MSG_EDIT_ERROR), e.getMessage()));
                });
            }
        }).start();
    }

    /**
     * Сохраняет отредактированную партию
     */
    private void saveEditedGame(GameData updatedGameData, GameTableRow row) {
        progressIndicator.setVisible(true);
        statusLabel.setText(lang.get(PGN_BROWSER_EDIT_SAVING));

        new Thread(() -> {
            try {
                GameIndexEntry sourceEntry = row.getIndexEntry();
                if (sourceEntry == null) {
                    throw new IllegalArgumentException("Cannot determine game entry for row: " + row.getId());
                }

                dataSource.updateGameHeaders(sourceEntry, updatedGameData);
                refreshAfterOperation();

                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(lang.get(PGN_BROWSER_EDIT_SAVED));
                    showNotification(lang.get(PGN_BROWSER_MSG_EDIT_SUCCESS));
                });

            } catch (Exception e) {
                log.error("Failed to save edited game", e);
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ERROR), e.getMessage()));
                    showNotification(String.format(lang.get(PGN_BROWSER_MSG_EDIT_ERROR), e.getMessage()));
                });
            }
        }, "browser-edit-save").start();
    }

    // ========== УДАЛЕНИЕ ==========
    private void deleteSelectedGames() {
        if (isRepacking) {
            showNotification(lang.get(PGN_BROWSER_MSG_REPACK_IN_PROGRESS));
            return;
        }

        List<GameTableRow> selected = new ArrayList<>(tableView.getSelectionModel().getSelectedItems());
        if (selected.isEmpty()) {
            showNotification(lang.get(PGN_BROWSER_MSG_SELECT_GAMES));
            return;
        }

        List<GameIndexEntry> entriesToDelete = new ArrayList<>();
        for (GameTableRow row : selected) {
            GameIndexEntry entry = row.getIndexEntry();
            if (entry == null) {
                showNotification(String.format(lang.get(PGN_BROWSER_MSG_DELETE_UNAVAILABLE), row.getId()));
                return;
            }
            entriesToDelete.add(entry);
        }

        final int total = entriesToDelete.size();

        if (!new DeleteConfirmDialog(entriesToDelete).showAndWait()) {
            return;
        }

        setOperationsEnabled(false);
        progressIndicator.setVisible(true);
        statusLabel.setText(String.format(lang.get(PGN_BROWSER_DELETING), total));

        ProgressDialog dialog = new ProgressDialog(
                String.format(lang.get(PGN_BROWSER_DELETING), total),
                lang.get(PGN_BROWSER_START_DELETING));
        dialog.show();

        new Thread(() -> {
            try {
                int[] lastPercent = {0};
                int deleted = dataSource.deleteGames(entriesToDelete, percent -> {
                    lastPercent[0] = percent;
                    int done = (int) Math.round(total * percent / 100.0);
                    Platform.runLater(() -> dialog.updateProgress(percent / 100.0,
                            String.format(lang.get(PGN_BROWSER_DELETING_PROCEED), total, done),
                            String.format(lang.get(PGN_BROWSER_DELETED), done)));
                });

                dialog.updateProgress(1.0, String.format(lang.get(PGN_BROWSER_DELETED), deleted),
                        lang.get(PGN_BROWSER_STATUS_OPERATION_FINISHED));
                Thread.sleep(500);
                dialog.close();

                refreshAfterOperation();
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_DELETED), deleted));
                    showNotification(String.format(lang.get(PGN_BROWSER_MSG_DELETE_SUCCESS), deleted));
                    setOperationsEnabled(true);
                });
            } catch (Exception e) {
                log.error("Failed to delete games", e);
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ERROR), e.getMessage()));
                    dialog.close();
                    showNotification(String.format(lang.get(PGN_BROWSER_MSG_DELETE_ERROR), e.getMessage()));
                    setOperationsEnabled(true);
                });
            }
        }, "browser-delete").start();
    }

    // ========== ДУБЛИРОВАНИЕ ==========
    // ========== ДУБЛИРОВАНИЕ ==========
    private void duplicateSelectedGame() {
        if (isRepacking) {
            showNotification(lang.get(PGN_BROWSER_MSG_REPACK_IN_PROGRESS));
            return;
        }

        int selectedCount = tableView.getSelectionModel().getSelectedItems().size();
        if (selectedCount != 1) {
            showNotification(lang.get(PGN_BROWSER_MSG_SELECT_ONE_DUPLICATE));
            return;
        }

        GameTableRow selected = tableView.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showNotification(lang.get(PGN_BROWSER_MSG_DUPLICATE_UNAVAILABLE));
            return;
        }

        final GameIndexEntry sourceEntry = selected.getIndexEntry();
        if (sourceEntry == null) {
            showNotification(lang.get(PGN_BROWSER_MSG_DUPLICATE_UNAVAILABLE));
            return;
        }

        final int sourceId = sourceEntry.getId();

        progressIndicator.setVisible(true);
        statusLabel.setText(lang.get(PGN_BROWSER_DUPLICATING));

        new Thread(() -> {
            try {
                GameIndexEntry created = dataSource.duplicateGame(sourceEntry);
                final int newId = created != null ? created.getId() : -1;

                refreshAfterOperation();

                final String message = String.format(
                        lang.get(PGN_OP_DUPLICATE_SUCCESS), sourceId, newId);

                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(message);
                    showNotification(message);
                });

            } catch (Exception e) {
                log.error("Failed to duplicate game", e);
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ERROR), e.getMessage()));
                    showNotification(String.format(lang.get(PGN_BROWSER_MSG_DUPLICATE_ERROR), e.getMessage()));
                });
            }
        }, "browser-duplicate").start();
    }

    // ========== КОПИРОВАНИЕ ==========
    private void copySelectedGames() {
        if (isRepacking) {
            showNotification(lang.get(PGN_BROWSER_MSG_REPACK_IN_PROGRESS));
            return;
        }

        List<GameTableRow> selected = new ArrayList<>(tableView.getSelectionModel().getSelectedItems());
        if (selected.isEmpty()) {
            showNotification(lang.get(PGN_BROWSER_MSG_SELECT_GAMES_COPY));
            return;
        }

        if (selected.size() > 100000) {
            showNotification(String.format(lang.get(PGN_BROWSER_MSG_COPY_LIMIT), selected.size()));
            return;
        }

        // ========== ПОЛУЧАЕМ ЗАПИСИ ИЗ ИНДЕКСА ==========
        List<GameIndexEntry> entries = new ArrayList<>();
        for (GameTableRow row : selected) {
            GameIndexEntry entry = row.getIndexEntry();
            if (entry == null) {
                showNotification(String.format(lang.get(PGN_BROWSER_MSG_COPY_UNAVAILABLE), row.getId()));
                return;
            }
            if (entry.isDeleted()) continue;
            entries.add(entry);
        }
        if (entries.isEmpty()) {
            showNotification(String.format(lang.get(PGN_BROWSER_MSG_COPY_SKIPPED_DELETED), selected.size()));
            return;
        }

        setOperationsEnabled(false);

        if (entries.size() > 100) {
            ProgressDialog progressDialog = new ProgressDialog(
                    lang.get(PGN_BROWSER_MSG_COPY),
                    lang.get(PGN_BROWSER_MSG_COPY_START)
            );
            progressDialog.show();
            progressDialog.setOnCancel(() -> {
            });

            new Thread(() -> {
                try {
                    PgnBrowserManager.getInstance().copyGamesWithProgress(this, entries, progressDialog);

                    Platform.runLater(() -> {
                        showNotification(String.format(lang.get(PGN_BROWSER_MSG_COPY_SUCCESS), entries.size(), pgnPath.getFileName()));
                        updateButtonsState();
                        setOperationsEnabled(true);
                    });
                } catch (Exception e) {
                    log.error("Failed to copy games", e);
                    Platform.runLater(() -> {
                        progressDialog.close();
                        showNotification(String.format(lang.get(PGN_BROWSER_MSG_COPY_ERROR), e.getMessage()));
                        setOperationsEnabled(true);
                    });
                }
            }).start();

            return;
        }

        PgnBrowserManager.getInstance().copyGames(this, entries);
        showNotification(String.format(lang.get(PGN_BROWSER_MSG_COPY_SUCCESS), entries.size(), pgnPath.getFileName()));

        setOperationsEnabled(true);
        updateButtonsState();
    }

    // ========== ВСТАВКА ==========
    private void pasteGames() {
        if (isRepacking) {
            showNotification(lang.get(PGN_BROWSER_MSG_REPACK_IN_PROGRESS));
            return;
        }

        PgnBrowserManager manager = PgnBrowserManager.getInstance();

        if (!manager.canPaste(this)) {
            showNotification(lang.get(PGN_BROWSER_MSG_PASTE_UNAVAILABLE));
            return;
        }

        PgnBrowserManager.ClipboardContent content = manager.getClipboardContent();
        if (content == null || content.entries().isEmpty()) {
            showNotification(lang.get(PGN_BROWSER_MSG_CLIPBOARD_EMPTY));
            return;
        }

        int total = content.entries().size();

        try {
            manager.checkDiskSpace(pgnPath, total);
        } catch (IOException e) {
            showError(lang.get(PGN_BROWSER_DISK_SPACE_ERROR), e.getMessage());
            return;
        }

        Alert confirm = createConfirm(total, content);

        ButtonType yesButton = new ButtonType(lang.get(PGN_BROWSER_BUTTON_PASTE), ButtonBar.ButtonData.YES);
        ButtonType noButton = new ButtonType(lang.get(PGN_BROWSER_CONFIRM_PASTE_NO), ButtonBar.ButtonData.CANCEL_CLOSE);
        confirm.getButtonTypes().setAll(yesButton, noButton);

        if (confirm.showAndWait().orElse(noButton) != yesButton) {
            return;
        }

        setOperationsEnabled(false);
        progressIndicator.setVisible(true);
        statusLabel.setText(String.format(lang.get(PGN_BROWSER_PASTING), total));

        if (total > 100) {
            ProgressDialog progressDialog = new ProgressDialog(
                    lang.get(PGN_BROWSER_MSG_PASTE_GAMES),
                    lang.get(PGN_BROWSER_MSG_PASTE_START)
            );
            progressDialog.show();
            progressDialog.setOnCancel(() -> {
            });

            new Thread(() -> {
                try {
                    int inserted = manager.pasteGamesWithProgress(this, content, progressDialog);

                    Platform.runLater(() -> {
                        progressIndicator.setVisible(false);
                        statusLabel.setText(String.format(lang.get(PGN_BROWSER_PASTED), inserted));
                        refreshAfterOperation();
                        showNotification(String.format(lang.get(PGN_BROWSER_MSG_PASTE_SUCCESS), inserted, pgnPath.getFileName()));
                        setOperationsEnabled(true);
                        updateButtonsState();
                    });
                } catch (Exception e) {
                    log.error("Failed to paste games", e);
                    Platform.runLater(() -> {
                        progressIndicator.setVisible(false);
                        statusLabel.setText(String.format(lang.get(PGN_BROWSER_MSG_PASTE_ERROR), e.getMessage()));
                        progressDialog.close();
                        showNotification(String.format(lang.get(PGN_BROWSER_MSG_PASTE_ERROR), e.getMessage()));
                        setOperationsEnabled(true);
                    });
                }
            }).start();

            return;
        }

        new Thread(() -> {
            try {
                int inserted = manager.pasteGames(this, content);

                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_PASTED), inserted));
                    refreshAfterOperation();
                    showNotification(String.format(lang.get(PGN_BROWSER_MSG_PASTE_SUCCESS), inserted, pgnPath.getFileName()));
                    setOperationsEnabled(true);
                    updateButtonsState();
                });
            } catch (Exception e) {
                log.error("Failed to paste games", e);
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_MSG_PASTE_ERROR), e.getMessage()));
                    showNotification(String.format(lang.get(PGN_BROWSER_MSG_PASTE_ERROR), e.getMessage()));
                    setOperationsEnabled(true);
                });
            }
        }).start();
    }

    private Alert createConfirm(int total, PgnBrowserManager.ClipboardContent content) {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle(lang.get(PGN_BROWSER_CONFIRM_PASTE_TITLE));
        confirm.setHeaderText(String.format(lang.get(PGN_BROWSER_CONFIRM_PASTE_HEADER), total));

        File targetFile = pgnPath.toFile();
        long freeSpace = targetFile.getFreeSpace();
        String freeSpaceMB = String.format("%.1f", freeSpace / (1024.0 * 1024.0));
        confirm.setContentText(
                String.format(lang.get(PGN_BROWSER_CONFIRM_PASTE_SOURCE), content.sourceFile().getFileName()) + "\n" +
                        String.format(lang.get(PGN_BROWSER_CONFIRM_PASTE_TARGET), pgnPath.getFileName()) + "\n\n" +
                        String.format(lang.get(PGN_BROWSER_CONFIRM_PASTE_COUNT), total) + "\n" +
                        String.format(lang.get(PGN_BROWSER_CONFIRM_PASTE_FREE_SPACE), freeSpaceMB) + "\n\n" +
                        lang.get(PGN_BROWSER_CONFIRM_PASTE_INFO)
        );
        return confirm;
    }

    // ========== ПЕРЕПАКОВКА ==========
    private void updateRepackStatus() {
        if (repackStatusWidget == null) return;

        boolean supported = dataSource.supportsRepack();
        int activeCount = dataSource.getActiveCount();
        int deletedCount = Math.max(0, dataSource.getGameCount() - activeCount);
        double ratio = dataSource.getGrowthRatio();
        boolean hasDeleted = supported && deletedCount > 0;

        PgnRepacker.RepackLevel level;
        String description;

        if (!supported || activeCount == 0) {
            level = PgnRepacker.RepackLevel.OK;
            description = lang.get(REPACK_DESC_NO_GAMES);
        } else if (!hasDeleted) {
            level = PgnRepacker.RepackLevel.OK;
            description = lang.get(REPACK_DESC_NO_DELETED);
        } else if (ratio < 1.2) {
            level = PgnRepacker.RepackLevel.OK;
            description = String.format(lang.get(REPACK_DESC_HAS_DELETED), ratio);
        } else if (ratio < 1.5) {
            level = PgnRepacker.RepackLevel.WARNING;
            description = String.format(lang.get(REPACK_DESC_WARNING), ratio);
        } else {
            level = PgnRepacker.RepackLevel.CRITICAL;
            description = String.format(lang.get(REPACK_DESC_CRITICAL), ratio);
        }
        if (deletedCount > 0) {
            description += String.format(lang.get(REPACK_DESC_DELETED_COUNT), deletedCount);
        }

        repackStatusWidget.updateStatus(new PgnRepacker.RepackStatus(level, ratio, description, hasDeleted, deletedCount));

        if (repackButton != null) {
            repackButton.setDisable(!supported || isRepacking || !hasDeleted);
            if (hasDeleted || isRepacking) {
                repackButton.setText(String.format(lang.get(PGN_BROWSER_BUTTON_REPACK_COUNT), deletedCount));
            } else {
                repackButton.setText(lang.get(PGN_BROWSER_BUTTON_REPACK));
            }
        }
    }

    private void checkAutoRepack() {
        if (isRepacking || !dataSource.supportsRepack()) return;

        if (dataSource.needsRepack()) {
            double ratio = dataSource.getGrowthRatio();
            int activeCount = dataSource.getActiveCount();
            int deletedCount = Math.max(0, dataSource.getGameCount() - activeCount);

            Alert alert = new Alert(Alert.AlertType.WARNING);
            alert.setTitle(lang.get(PGN_BROWSER_AUTO_REPACK_TITLE));
            alert.setHeaderText(String.format(lang.get(PGN_BROWSER_AUTO_REPACK_HEADER), ratio));
            alert.setContentText(String.format(
                    lang.get(PGN_BROWSER_AUTO_REPACK_CONTENT),
                    activeCount, deletedCount
            ));

            ButtonType yesButton = new ButtonType(lang.get(PGN_BROWSER_AUTO_REPACK_YES), ButtonBar.ButtonData.YES);
            ButtonType noButton = new ButtonType(lang.get(PGN_BROWSER_AUTO_REPACK_NO), ButtonBar.ButtonData.NO);
            alert.getButtonTypes().setAll(yesButton, noButton);

            alert.showAndWait().ifPresent(response -> {
                if (response == yesButton) {
                    startRepack();
                } else {
                    updateRepackStatus();
                }
            });
        } else {
            updateRepackStatus();
        }
    }

    private void manualRepack() {
        if (isRepacking || !dataSource.supportsRepack()) return;

        int activeCount = dataSource.getActiveCount();
        int deletedCount = Math.max(0, dataSource.getGameCount() - activeCount);

        if (deletedCount <= 0) {
            showNotification(lang.get(PGN_BROWSER_MSG_NO_DELETED_GAMES));
            return;
        }
        double ratio = dataSource.getGrowthRatio();

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle(lang.get(PGN_BROWSER_CONFIRM_REPACK_TITLE));
        confirm.setHeaderText(lang.get(PGN_BROWSER_CONFIRM_REPACK_HEADER));
        confirm.setContentText(String.format(
                lang.get(PGN_BROWSER_CONFIRM_REPACK_CONTENT),
                deletedCount, activeCount, ratio
        ));

        ButtonType yesButton = new ButtonType(lang.get(PGN_BROWSER_CONFIRM_REPACK_YES), ButtonBar.ButtonData.YES);
        ButtonType noButton = new ButtonType(lang.get(PGN_BROWSER_CONFIRM_REPACK_NO), ButtonBar.ButtonData.CANCEL_CLOSE);
        confirm.getButtonTypes().setAll(yesButton, noButton);

        if (confirm.showAndWait().orElse(noButton) != yesButton) {
            return;
        }

        startRepack();
    }

    private void startRepack() {
        if (isRepacking || !dataSource.supportsRepack()) return;

        isRepacking = true;
        setOperationsEnabled(false);
        repackStatusWidget.showRepacking();

        repackDialog = new RepackProgressDialog();
        repackDialog.setTitle(lang.get(PGN_BROWSER_REPACK_TITLE));
        repackDialog.setAutoClose(true);
        repackDialog.setOnCancel(() -> Platform.runLater(() -> {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle(lang.get(PGN_BROWSER_REPACK_TITLE));
            alert.setHeaderText(null);
            alert.setContentText(lang.get(PGN_BROWSER_REPACK_IN_PROGRESS));
            alert.showAndWait();
        }));
        repackDialog.show();

        new Thread(() -> {
            try {
                dataSource.repack(progress -> Platform.runLater(() -> {
                    if (repackDialog != null) {
                        repackDialog.updateProgress(progress);
                    }
                }));

                Platform.runLater(() -> {
                    isRepacking = false;
                    setOperationsEnabled(true);
                    refresh(true);
                    updateRepackStatus();
                    updateTitle();
                    showNotification(String.format(lang.get(PGN_BROWSER_REPACK_SUCCESS),
                            dataSource.getActiveCount()));
                });

            } catch (Exception e) {
                log.error("Repack failed", e);
                Platform.runLater(() -> {
                    if (repackDialog != null) {
                        repackDialog.showError(
                                String.format(lang.get(PGN_BROWSER_REPACK_ERROR), e.getMessage()), e.getMessage()
                        );
                    }
                    isRepacking = false;
                    setOperationsEnabled(true);
                    updateRepackStatus();
                    showNotification(String.format(lang.get(PGN_BROWSER_REPACK_ERROR), e.getMessage()));
                });
            }
        }, "browser-repack").start();
    }

    private void refreshAfterOperation() {
        try {
            long startTime = System.currentTimeMillis();

            if (Platform.isFxApplicationThread()) {
                statusLabel.setText(lang.get(PGN_BROWSER_STATUS_LOADING_INDEX));
            }

            dataSource.reload();

            Platform.runLater(() -> {
                applyCriteria();
                updateRepackStatus();
                checkAutoRepack();
                updateTitle();
                updateButtonsState();

                log.debug("Refreshed after operation ({} ms)", System.currentTimeMillis() - startTime);
            });

        } catch (Exception e) {
            log.error("Failed to refresh after operation", e);
            Platform.runLater(() -> statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ERROR), e.getMessage())));
        }
    }

    private void setOperationsEnabled(boolean enabled) {
        if (buttonPanel != null) {
            for (Node node : buttonPanel.getChildren()) {
                if (node instanceof Button btn) {
                    if (btn == repackButton) {
                        btn.setDisable(!dataSource.supportsRepack() || isRepacking);
                        btn.setText(isRepacking
                                ? lang.get(PGN_BROWSER_BUTTON_REPACK_IN_PROGRESS)
                                : lang.get(PGN_BROWSER_BUTTON_REPACK));
                    } else {
                        btn.setDisable(!enabled);
                    }
                }
            }
        }
        tableView.setDisable(!enabled);
    }

    // ========== ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ ==========
    static String extractBody(String fullPgn) {
        if (fullPgn == null || fullPgn.isEmpty()) return "";
        int lastBracket = fullPgn.lastIndexOf(']');
        if (lastBracket < 0) return fullPgn;

        int bodyStart = -1;
        for (int i = lastBracket + 1; i < fullPgn.length() - 1; i++) {
            if (fullPgn.charAt(i) == '\n' && fullPgn.charAt(i + 1) == '\n') {
                bodyStart = i + 2;
                break;
            }
        }
        if (bodyStart < 0) {
            String after = fullPgn.substring(lastBracket + 1);
            if (!after.isEmpty() && !after.startsWith("[")) return after;
            return "";
        }
        return fullPgn.substring(bodyStart);
    }

    public void updateTitle() {
        if (stage == null) return;

        String title = dataSource.getWindowTitle();
        if (active) {
            title += lang.get(PGN_BROWSER_TITLE_ACTIVE);
        }
        title += String.format(lang.get(PGN_BROWSER_TITLE_GAMES), dataSource.getActiveCount());
        stage.setTitle(title);
    }

    private void showNotification(String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(lang.get(NOTIFICATION_INFO));
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    public void showWindow() {
        if (stage != null) {
            if (stage.isIconified()) stage.setIconified(false);
            stage.show();
            stage.toFront();

            // ========== ПРИНУДИТЕЛЬНЫЙ ЗАХВАТ ФОКУСА ==========
            Platform.runLater(() -> {
                Scene scene = stage.getScene();
                if (scene != null) {
                    // Захватываем фокус на корневом узле
                    scene.getRoot().requestFocus();
                    scene.getRoot().setFocusTraversable(true);
                    log.debug("🔧 [{}] Focus forced to browser window", pgnPath.getFileName());
                }
            });
        }
    }

    private void showError(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    public void closeWindow() {
        // Освобождаем mmap на .klt, иначе Windows блокирует move/delete индекса
        releaseIndexChannel();

        if (stage != null) {
            stage.close();
            stage = null;
        }
    }

    public boolean isShowing() {
        return stage != null && stage.isShowing();
    }

    /**
     * Обновляет браузер
     *
     * @param loadGame если true — загружает первую партию (или сохраняет текущую)
     *                 если false — только обновляет таблицу, не трогает доску
     */
    public void refresh(boolean loadGame) {
        log.debug("🔧 [{}] refresh(loadGame={}) called", pgnPath.getFileName(), loadGame);

        // Сохраняем текущее выделение
        GameTableRow selectedRow = tableView.getSelectionModel().getSelectedItem();
        int selectedId = selectedRow != null ? selectedRow.getId() : -1;

        // ========== ЗАПОМИНАЕМ, НУЖНО ЛИ ЗАГРУЖАТЬ ==========
        this.shouldLoadGameAfterRefresh = loadGame;
        this.restoreSelectionId = selectedId;

        if (Platform.isFxApplicationThread()) {
            loadGames();
        } else {
            Platform.runLater(this::loadGames);
        }
    }

    /**
     * Обновляет браузер с загрузкой первой партии (старое поведение)
     */
    public void refresh() {
        refresh(true);
    }

    // ========== ПОЛУЧЕНИЕ РАЗМЕРОВ ЭКРАНА ==========
    private Rectangle2D getScreenBounds() {
        Screen screen = Screen.getPrimary();
        if (screen == null) {
            return new Rectangle2D(0, 0, 1920, 1080);
        }
        return screen.getVisualBounds();
    }

    private double getOptimalWindowWidth() {
        double screenWidth = getScreenBounds().getWidth();
        double calculated = screenWidth * WINDOW_WIDTH_RATIO;
        // Ограничиваем только абсолютным максимумом (безопасность Gdk)
        return Math.max(MIN_WINDOW_WIDTH, Math.min(calculated, ABSOLUTE_MAX_WIDTH));
    }

    private double getOptimalWindowHeight() {
        double screenHeight = getScreenBounds().getHeight();
        double calculated = screenHeight * WINDOW_HEIGHT_RATIO;
        return Math.max(MIN_WINDOW_HEIGHT, Math.min(calculated, ABSOLUTE_MAX_HEIGHT));
    }

    // ========== ВНУТРЕННИЙ КЛАСС ==========
    @Getter
    @Setter
    public static class GameTableRow {
        private final int id;
        private final String white;
        private final String black;
        private final String result;
        private final String year;
        private final String event;
        private final String eco;
        private final String opening;
        private final int plyCount;
        private String body;
        /**
         * -- GETTER --
         *  Лениво загружает полную запись, если она ещё не загружена
         */
        private GameIndexEntry indexEntry;
        private final LightGameEntry lightEntry;
        private final PgnFileBrowser browser;
        private String whiteElo = "?";
        private String blackElo = "?";

        public GameTableRow(int id, LightGameEntry light, String body, PgnFileBrowser browser) {
            this.id = id;
            this.white = light.white().isEmpty() ? "?" : light.white();
            this.black = light.black().isEmpty() ? "?" : light.black();
            this.result = light.result();
            this.year = light.year().isEmpty() ? "????" : light.year();
            this.event = light.event().isEmpty() ? "?" : light.event();
            this.eco = light.eco().isEmpty() ? "" : light.eco();
            this.opening = light.opening().isEmpty() ? "" : light.opening();
            this.plyCount = light.plyCount();
            this.body = body;
            this.lightEntry = light;
            this.indexEntry = null;
            this.browser = browser;
            this.whiteElo = light.whiteElo();
            this.blackElo = light.blackElo();
        }

        public GameTableRow(int id, String white, String black, String result,
                            String year, String event, String eco, String opening, int plyCount,
                            String body, GameIndexEntry indexEntry) {
            this.id = id;
            this.white = white;
            this.black = black;
            this.result = result;
            this.year = year;
            this.event = event;
            this.eco = eco;
            this.opening = opening;
            this.plyCount = plyCount;
            this.body = body;
            this.indexEntry = indexEntry;
            this.lightEntry = null;
            this.browser = null;
        }

        /** Количество полных ходов — производное от plyCount (для колонки "Ходы"). */
        public int getMoves() {
            return (plyCount + 1) / 2;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            GameTableRow that = (GameTableRow) o;
            return id == that.id;
        }

        @Override
        public int hashCode() {
            return Objects.hash(id);
        }
    }
}