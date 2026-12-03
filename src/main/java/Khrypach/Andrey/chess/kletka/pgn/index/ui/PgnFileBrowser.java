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

import Khrypach.Andrey.chess.kletka.database.model.GameData;
import Khrypach.Andrey.chess.kletka.database.parser.HeaderParser;
import Khrypach.Andrey.chess.kletka.database.parser.PgnParser;
import Khrypach.Andrey.chess.kletka.gui.board.ChessBoardView;
import Khrypach.Andrey.chess.kletka.gui.board.ChessSymbols;
import Khrypach.Andrey.chess.kletka.gui.book.MultiGameBookBuilder;
import Khrypach.Andrey.chess.kletka.gui.book.PgnToBookConverter;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageManager;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnFileEditor;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnIndexManager;
import Khrypach.Andrey.chess.kletka.pgn.index.PgnRepacker;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.LazyPgnIndex;
import Khrypach.Andrey.chess.kletka.pgn.index.binary.LightGameEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.manager.PgnBrowserManager;
import Khrypach.Andrey.chess.kletka.pgn.index.model.GameIndexEntry;
import Khrypach.Andrey.chess.kletka.pgn.index.model.PgnIndex;
import Khrypach.Andrey.chess.kletka.pgn.index.operation.BatchOperationResult;
import Khrypach.Andrey.chess.kletka.pgn.index.operation.PgnBatchOperation;
import Khrypach.Andrey.chess.kletka.pgn.index.operation.PgnGameOperation;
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

    // ========== СОСТОЯНИЕ БРАУЗЕРА ==========
    @Getter
    @Setter
    private boolean active = false;

    @Getter
    @Setter
    private PgnIndex currentIndex;
    @Getter
    @Setter
    private boolean useIndexMode = false;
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

    private Label statusLabel;
    private Label totalLabel;
    private Label selectedLabel;
    private ProgressIndicator progressIndicator;
    private TextField searchField;
    private TextField movesField;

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

    // ========== ДАННЫЕ (синхронизированные списки) ==========
    private final List<GameTableRow> allRows = Collections.synchronizedList(new ArrayList<>());
    private final List<GameData> cachedGames = Collections.synchronizedList(new ArrayList<>());

    // ========== ПАГИНАЦИЯ ==========
    private static final int PAGE_SIZE = 50;
    private int currentPage = 0;
    private boolean isLoadingMore = false;
    private boolean allLoaded = false;
    /** Текущая последовательность строк (с учётом фильтра/сортировки) — источник страниц. */
    private final List<GameTableRow> visibleRows = new ArrayList<>();

    // ========== ДЛЯ СОРТИРОВКИ ==========
    private List<GameTableRow> sortedRows = null;    // Отсортированный список лёгких записей
    private boolean isSorted = false;                         // Флаг, что мы в режиме сортировки
    private String currentSortColumn = null;                 // Текущая колонка сортировки
    private boolean sortAscending = true;                    // Направление сортировки
    private int totalEntriesCount = 0;                       // Общее количество записей (для статуса)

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
    private final PgnRepacker repacker;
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
    public PgnFileBrowser(Path pgnPath, Stage ownerStage) {
        this.pgnPath = pgnPath;
        this.browserId = pgnPath.toAbsolutePath().toString();
        this.ownerStage = ownerStage;
        this.repacker = new PgnRepacker();
        log.info("Created browser for: {}", pgnPath);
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
        if (currentIndex instanceof LazyPgnIndex lazy) {
            try {
                lazy.close();
                log.debug("Released LazyPgnIndex channel for: {}", pgnPath.getFileName());
            } catch (Exception e) {
                log.warn("Failed to close LazyPgnIndex: {}", e.getMessage());
            }
        }
        currentIndex = null;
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

        stage.setTitle("PGN Browser - " + pgnPath.getFileName());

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
                idColumn, whiteColumn, blackColumn, resultColumn,
                yearColumn, eventColumn, ecoColumn, movesColumn, bodyColumn
        );

        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);

        table.getSelectionModel().getSelectedItems().addListener(
                (ListChangeListener<GameTableRow>) change -> updateButtonsState()
        );


        // ========== ПЕРЕОПРЕДЕЛЯЕМ ПОЛИТИКУ СОРТИРОВКИ ==========
        table.setSortPolicy(tv -> {
            List<TableColumn<GameTableRow, ?>> sortOrder = tv.getSortOrder();

            log.debug("setSortPolicy triggered, sortOrder size: {}", sortOrder.size());

            if (sortOrder.isEmpty()) {
                return true;
            }

            TableColumn<GameTableRow, ?> column = sortOrder.get(0);
            log.debug("Sort column: {}", column.getText());

            if (column == idColumn) {
                sortGamesByColumn("id");
            } else if (column == whiteColumn) {
                sortGamesByColumn("white");
            } else if (column == blackColumn) {
                sortGamesByColumn("black");
            } else if (column == resultColumn) {
                sortGamesByColumn("result");
            } else if (column == yearColumn) {
                sortGamesByColumn("year");
            } else if (column == eventColumn) {
                sortGamesByColumn("event");
            } else if (column == ecoColumn) {
                sortGamesByColumn("eco");
            } else if (column == movesColumn) {
                sortGamesByColumn("moves");
            }

            return true;
        });

        // Убираем автоматическую сортировку (чтобы не конфликтовала)
        idColumn.setSortable(true);
        whiteColumn.setSortable(true);
        blackColumn.setSortable(true);
        resultColumn.setSortable(true);
        yearColumn.setSortable(true);
        eventColumn.setSortable(true);
        ecoColumn.setSortable(true);
        movesColumn.setSortable(true);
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

        if (editButton != null) editButton.setDisable(!singleSelected);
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

        Label searchLabel = new Label(lang.get(PGN_BROWSER_SEARCH_LABEL));
        searchField = new TextField();
        searchField.setPromptText(lang.get(PGN_BROWSER_SEARCH_PROMPT));
        searchField.setPrefWidth(350);
        searchField.textProperty().addListener((obs, oldVal, newVal) -> filterGames(newVal));

        Label movesLabel = new Label(lang.get(PGN_BROWSER_SEARCH_MOVES_LABEL));
        movesField = new TextField();
        movesField.setPromptText(lang.get(PGN_BROWSER_SEARCH_MOVES_PROMPT));
        movesField.setPrefWidth(90);
        // только цифры, максимум 3 знака
        movesField.setTextFormatter(new TextFormatter<>(change ->
                change.getControlNewText().matches("\\d{0,3}") ? change : null));
        movesField.textProperty().addListener((obs, oldVal, newVal) ->
                filterGames(searchField.getText()));

        Button clearButton = new Button(lang.get(PGN_BROWSER_SEARCH_CLEAR));
        clearButton.setOnAction(e -> {
            searchField.clear();
            movesField.clear();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        statusLabel = new Label(lang.get(PGN_BROWSER_STATUS_LOADING));
        progressIndicator = new ProgressIndicator();
        progressIndicator.setPrefSize(20, 20);
        progressIndicator.setVisible(false);

        topPanel.getChildren().addAll(
                searchLabel, searchField,
                movesLabel, movesField,
                clearButton,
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
        log.debug("🔧 [{}] loadGames() started", pgnPath.getFileName());

        if (!isLoading.compareAndSet(false, true)) {
            log.debug("loadGames already in progress, skipping");
            return;
        }

        progressIndicator.setVisible(true);
        statusLabel.setText(lang.get(PGN_BROWSER_STATUS_CHECKING_INDEX));
        currentPage = 0;
        allLoaded = false;

        Platform.runLater(() -> {
            tableView.getItems().clear();
            allRows.clear();
            log.debug("🔧 [{}] Table cleared", pgnPath.getFileName());
        });

        new Thread(() -> {
            try {
                PgnIndexManager indexManager = new PgnIndexManager();
                Path indexPath = indexManager.getIndexPath(pgnPath);
                log.debug("🔧 [{}] Index path: {}", pgnPath.getFileName(), indexPath);

                if (Files.exists(indexPath)) {
                    log.debug("🔧 [{}] Index found, using index mode", pgnPath.getFileName());
                    useIndexMode = true;
                    loadFromIndex(indexManager);
                } else {
                    log.debug("🔧 [{}] No index found, using direct parse mode", pgnPath.getFileName());
                    useIndexMode = false;
                    loadByParsing();
                }
            } catch (Exception e) {
                log.error("🔧 [{}] Failed to load games: {}", pgnPath.getFileName(), e.getMessage());
                Platform.runLater(() -> {
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ERROR), e.getMessage()));
                    progressIndicator.setVisible(false);
                });
            } finally {
                isLoading.set(false);
            }
        }).start();
    }

    /**
     * Мультизагрузка выбранных партий: собирает временную Polyglot-книгу
     * и загружает её через MainController.loadMultiGameBook().
     */
    private void startMultiGameLoad() {
        List<GameTableRow> selected = new ArrayList<>(tableView.getSelectionModel().getSelectedItems());

        if (selected.size() < 2) return;
        if (selected.size() > PgnBrowserManager.MAX_MULTI_GAME_LOAD) {
            showNotification(String.format(lang.get(PGN_BROWSER_MSG_MULTI_LIMIT),
                    selected.size(), PgnBrowserManager.MAX_MULTI_GAME_LOAD));
            return;
        }

        // Собираем id активных партий
        List<Integer> ids = new ArrayList<>();
        for (GameTableRow row : selected) {
            LightGameEntry light = row.getLightEntry();
            if (light == null || light.deleted()) continue;
            ids.add(light.id());
        }

        if (ids.isEmpty()) {
            showNotification(lang.get(PGN_BROWSER_MSG_COPY_SKIPPED_DELETED));
            return;
        }

        // Проверка места во временной папке
        Path tempBook = MultiGameBookBuilder.buildTempPath(pgnPath);
        Path tempDir = tempBook.getParent();
        if (tempDir != null) {
            long estimated = (long) ids.size() * 300;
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
                String.format(lang.get(LanguageKeys.MULTI_GAME_PREPARING), ids.size()));
        progressDialog.show();
        progressDialog.setOnCancel(() -> {});

        setOperationsEnabled(false);
        progressIndicator.setVisible(true);
        statusLabel.setText(String.format(lang.get(LanguageKeys.MULTI_GAME_IN_PROGRESS), ids.size()));

        Path pgnPathFinal = pgnPath;
        int gameCount = ids.size();

        new Thread(() -> {
            try {
                MultiGameBookBuilder.BuildResult result = MultiGameBookBuilder.build(
                        pgnPathFinal,
                        ids,
                        tempBook,
                        PgnToBookConverter.BuildOptions.forMultiGame(),
                        (progress, status) -> Platform.runLater(() ->
                                progressDialog.updateProgress(progress, status,
                                        String.format(lang.get(LanguageKeys.MULTI_GAME_PROGRESS ),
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
                                tempBook.toFile(), pgnPathFinal, result.gamesProcessed());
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

    private void loadFromIndex(PgnIndexManager indexManager) throws IOException {
        // Закрываем старый канал, если был
        if (currentIndex instanceof LazyPgnIndex old) {
            old.close();
        }

        long startTime = System.currentTimeMillis();

        Platform.runLater(() -> {
            statusLabel.setText(lang.get(PGN_BROWSER_STATUS_LOADING_INDEX));
            progressIndicator.setVisible(true);
        });

        LazyPgnIndex lazyIndex = indexManager.loadLazyIndex(pgnPath);
        currentIndex = lazyIndex;

        // ========== ИСПРАВЛЕНО: ИСПОЛЬЗУЕМ НОВЫЙ МЕТОД ==========
        List<LightGameEntry> allLight = lazyIndex.getActiveLightEntries(); // <-- ТОЛЬКО АКТИВНЫЕ
        List<GameIndexEntry> initialFullEntries = lazyIndex.loadInitialFullEntries(1000);

        // Создаём карту для быстрого доступа к полным записям по ID
        Map<Integer, GameIndexEntry> fullEntryMap = new HashMap<>();
        for (GameIndexEntry entry : initialFullEntries) {
            fullEntryMap.put(entry.getId(), entry);
        }

        Platform.runLater(() -> {
            allRows.clear();
            tableView.getItems().clear();

            int id = 0;
            for (LightGameEntry light : allLight) {
                // ========== ДОПОЛНИТЕЛЬНАЯ ПРОВЕРКА ==========
                if (light.deleted()) {
                    continue;
                }

                String body = "";
                GameIndexEntry fullEntry = fullEntryMap.get(light.id());

                if (fullEntry != null) {
                    body = extractBodyForDisplay(fullEntry);
                }

                GameTableRow row = new GameTableRow(
                        ++id,
                        light,
                        body,
                        this
                );
                if (fullEntry != null) {
                    row.setIndexEntry(fullEntry);
                }
                allRows.add(row);
            }

            // Загружаем первую страницу
            isSorted = false;
            sortedRows = null;
            currentPage = 0;
            allLoaded = false;
            isLoadingMore = false;

            applyFilter();

            totalLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_TOTAL), allRows.size()));
            selectedLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_SELECTED), 0));
            progressIndicator.setVisible(false);
            statusLabel.setText(lang.get(PGN_BROWSER_STATUS_READY));
            setupPagination();
            updateRepackStatus();
            checkAutoRepack();
            updateTitle();
            updateButtonsState();
            updateStatus();

            log.debug("Lazy index load completed in {} ms with {} active entries (total {})",
                    System.currentTimeMillis() - startTime, allRows.size(), lazyIndex.getLightEntries().size());

            if (onDataLoaded != null) {
                onDataLoaded.run();
            }
            if (onRefreshComplete != null) {
                Platform.runLater(onRefreshComplete);
            }
        });
    }

    private void loadByParsing() throws Exception {
        long startTime = System.currentTimeMillis();

        Platform.runLater(() -> statusLabel.setText(lang.get(PGN_BROWSER_STATUS_PARSING)));

        String pgnContent = Files.readString(pgnPath);
        PgnParser parser = new PgnParser();

        List<GameData> parsedGames = parser.parseMultiple(pgnContent);

        cachedGames.clear();
        cachedGames.addAll(parsedGames);

        Platform.runLater(() -> {
            allRows.clear();
            int id = 0;
            for (GameData game : cachedGames) {
                String bodyPgn = extractBody(game.pgn());
                String unicodeBody = ChessSymbols.convertToChessSymbols(bodyPgn);
                if (unicodeBody.length() > 150) {
                    unicodeBody = unicodeBody.substring(0, 150) + "...";
                }

                int ply = 0;
                if (game.plyCount() != null && !game.plyCount().isEmpty() && !"?".equals(game.plyCount())) {
                    try {
                        ply = Integer.parseInt(game.plyCount().trim());
                    } catch (NumberFormatException ignored) {
                    }
                }

                allRows.add(new GameTableRow(
                        ++id,
                        game.whitePlayer(),
                        game.blackPlayer(),
                        game.result(),
                        game.date() != null ? String.valueOf(game.date().getYear()) : "????",
                        game.event(),
                        game.eco(),
                        game.opening(),
                        ply,
                        unicodeBody,
                        null
                ));
            }

            isSorted = false;
            sortedRows = null;
            totalEntriesCount = allRows.size();
            currentPage = 0;
            allLoaded = false;
            isLoadingMore = false;

            applyFilter();   // в parse-режиме покажет все строки, с фильтром — все совпадения

            totalLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_TOTAL), allRows.size()));
            selectedLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_SELECTED), 0));
            progressIndicator.setVisible(false);
            statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_READY_WITH_COUNT), allRows.size()));
            updateTitle();
            updateButtonsState();

            log.debug("Parsing completed in {} ms",
                    System.currentTimeMillis() - startTime);

            if (onDataLoaded != null) {
                onDataLoaded.run();
            }

            if (onRefreshComplete != null) {
                Platform.runLater(onRefreshComplete);
            }
        });
    }

    public void loadFirstGame() {
        if (!allRows.isEmpty()) {
            GameTableRow firstRow = allRows.get(0);
            if (firstRow != null) {
                log.debug("Loading first game: {} vs {}",
                        firstRow.getWhite(), firstRow.getBlack());

                int index = tableView.getItems().indexOf(firstRow);
                if (index >= 0) {
                    currentGameIndex = index;
                    tableView.getSelectionModel().clearSelection();
                    tableView.getSelectionModel().select(index);
                    tableView.scrollTo(index);
                    loadGame(index);
                } else {
                    currentGameIndex = 0;
                    loadGame(firstRow);
                }
            }
        } else {
            log.warn("No games to load (allRows is empty)");
        }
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

        final int totalSize = visibleRows.size();
        final int startIndex = currentPage * PAGE_SIZE;

        if (startIndex >= totalSize) {
            allLoaded = true;
            isLoadingMore = false;
            statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ALL_LOADED_WITH_COUNT), totalSize));
            return;
        }

        final int endIndex = Math.min(startIndex + PAGE_SIZE, totalSize);
        // ВАЖНО: это те же объекты, что лежат в allRows — тела пишем прямо в них
        final List<GameTableRow> page = new ArrayList<>(visibleRows.subList(startIndex, endIndex));
        final List<GameTableRow> needBody = page.stream()
                .filter(r -> r.getBody() == null || r.getBody().isEmpty())
                .toList();

        isLoadingMore = true;

        if (needBody.isEmpty() || !(currentIndex instanceof LazyPgnIndex)) {
            tableView.getItems().addAll(page);
            currentPage++;
            isLoadingMore = false;
            updatePaginationStatus(totalSize);
            return;
        }

        final LazyPgnIndex lazyIndex = (LazyPgnIndex) currentIndex;

        new Thread(() -> {
            PgnFileEditor editor = new PgnFileEditor(pgnPath, currentIndex);
            for (GameTableRow row : needBody) {
                LightGameEntry light = row.getLightEntry();
                if (light == null) continue;
                try {
                    GameIndexEntry fullEntry = lazyIndex.getFullEntry(light.id());
                    if (fullEntry == null || fullEntry.isDeleted()) continue;

                    String body = ChessSymbols.convertToChessSymbols(editor.readBody(fullEntry));
                    if (body.length() > 150) body = body.substring(0, 150) + "...";

                    row.setBody(body);              // тот же объект, что в allRows/visibleRows
                    row.setIndexEntry(fullEntry);
                } catch (Exception e) {
                    log.trace("Failed to load body for game {}", light.id());
                }
            }

            Platform.runLater(() -> {
                tableView.getItems().addAll(page);
                currentPage++;
                isLoadingMore = false;
                updatePaginationStatus(totalSize);
            });
        }).start();
    }

    private String extractBodyForDisplay(GameIndexEntry fullEntry) {
        try {
            if (fullEntry == null) return "";
            PgnFileEditor editor = new PgnFileEditor(pgnPath, currentIndex);
            String bodyPgn = editor.readBody(fullEntry);
            String unicode = ChessSymbols.convertToChessSymbols(bodyPgn);
            if (unicode.length() > 150) {
                return unicode.substring(0, 150) + "...";
            }
            return unicode;
        } catch (Exception e) {
            log.warn("Failed to extract body: {}", e.getMessage());
            return "";
        }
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
    private void filterGames(String searchText) {
        applyFilter();
    }

    /** Пересобирает visibleRows по текущим фильтрам и показывает первую страницу. */
    private void applyFilter() {
        if (!Platform.isFxApplicationThread()) {
            Platform.runLater(this::applyFilter);
            return;
        }

        List<GameTableRow> source = (isSorted && sortedRows != null) ? sortedRows : allRows;

        visibleRows.clear();
        for (GameTableRow row : source) {
            if (matchesCurrentFilter(row)) visibleRows.add(row);
        }

        currentPage = 0;
        allLoaded = false;
        isLoadingMore = false;

        tableView.getItems().clear();
        loadMoreRowsInternal();
        updateFilterStatus();
    }

    private boolean isFilterActive() {
        String text = searchField == null || searchField.getText() == null ? "" : searchField.getText().trim();
        return !text.isEmpty() || parseMaxMoves() >= 0;
    }

    private void updateFilterStatus() {
        totalLabel.setText(isFilterActive()
                ? String.format(lang.get(PGN_BROWSER_FILTER_FOUND), visibleRows.size(), allRows.size())
                : String.format(lang.get(PGN_BROWSER_FILTER_TOTAL), allRows.size()));
    }

    private void updatePaginationStatus(int totalSize) {
        int shown = tableView.getItems().size();
        statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_LOADED), shown, totalSize));
        if (currentPage * PAGE_SIZE >= totalSize) {
            allLoaded = true;
            statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ALL_LOADED_WITH_COUNT), totalSize));
        }
    }

    private int parseMaxMoves() {
        if (movesField == null) return -1;
        String text = movesField.getText();
        if (text == null || text.isBlank()) return -1;
        try {
            int value = Integer.parseInt(text.trim());
            return value > 0 ? value : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private boolean matchesText(GameTableRow row, String lowerSearch) {
        return row.getWhite().toLowerCase().contains(lowerSearch)
                || row.getBlack().toLowerCase().contains(lowerSearch)
                || row.getOpening().toLowerCase().contains(lowerSearch)
                || row.getEco().toLowerCase().contains(lowerSearch)
                || row.getEvent().toLowerCase().contains(lowerSearch)
                || row.getResult().toLowerCase().contains(lowerSearch)
                || row.getBody().toLowerCase().contains(lowerSearch);
    }

    /**
     * Единый предикат для текущего состояния фильтров (текст + лимит ходов).
     * Используется и в filterGames(), и при догрузке страниц в loadMoreRowsInternal().
     */
    private boolean matchesCurrentFilter(GameTableRow row) {
        int maxMoves = parseMaxMoves();
        if (maxMoves >= 0) {
            int moves = row.getMoves();
            if (moves <= 0 || moves > maxMoves) return false;
        }

        String text = searchField == null || searchField.getText() == null
                ? "" : searchField.getText().toLowerCase().trim();
        return text.isEmpty() || matchesText(row, text);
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

        log.debug("loadGame: row.id={}, row.lightEntry={}", row.getId(), row.getLightEntry());

        int index = tableView.getItems().indexOf(row);
        if (index >= 0) {
            currentGameIndex = index;
            tableView.getSelectionModel().clearSelection();
            tableView.getSelectionModel().select(index);
            tableView.scrollTo(index);
        }

        progressIndicator.setVisible(true);
        statusLabel.setText(lang.get(PGN_BROWSER_STATUS_LOADING_GAME));

        new Thread(() -> {
            try {
                GameData gameData = null;

                if (currentIndex instanceof LazyPgnIndex lazyIndex) {
                    // ========== ИСПОЛЬЗУЕМ LIGHT ENTRY ИЗ СТРОКИ ==========
                    LightGameEntry light = row.getLightEntry();
                    log.debug("loadGame: light={}", light);

                    if (light == null) {
                        log.error("Light entry is null for row: {}", row.getId());
                        throw new IOException("Light entry not found for row: " + row.getId());
                    }

                    log.debug("loadGame: light.id={}, light.deleted={}", light.id(), light.deleted());

                    if (light.deleted()) {
                        throw new IllegalArgumentException("Game is deleted: " + light.id());
                    }

                    // Загружаем полную запись
                    GameIndexEntry fullEntry = lazyIndex.getFullEntry(light.id());
                    log.debug("loadGame: fullEntry={}", fullEntry);

                    if (fullEntry == null) {
                        throw new IOException("Failed to load full entry for game: " + light.id());
                    }

                    if (fullEntry.isDeleted()) {
                        throw new IllegalArgumentException("Game is deleted: " + light.id());
                    }

                    // Читаем PGN
                    PgnFileEditor editor = new PgnFileEditor(pgnPath, currentIndex);
                    String pgnContent = editor.readGame(fullEntry);
                    log.debug("loadGame: pgnContent length={}", pgnContent != null ? pgnContent.length() : 0);

                    Map<String, String> headers = HeaderParser.scanHeaders(pgnContent);
                    gameData = buildGameData(headers, extractBody(pgnContent), light);
                    log.debug("loadGame: headers={}", headers.size());

                } else {
                    log.warn("loadGame: currentIndex is not LazyPgnIndex, type={}",
                            currentIndex != null ? currentIndex.getClass().getSimpleName() : "null");
                }

                if (gameData == null) {
                    log.error("loadGame: gameData is null for row {}", row.getId());
                    throw new IOException("Failed to parse game data");
                }

                final GameData finalGameData = gameData;

                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(lang.get(PGN_BROWSER_STATUS_READY));

                    PgnBrowserManager.getInstance().setActiveBrowser(this);
                    updateStatus();

                    if (onGameSelected != null) {
                        onGameSelected.accept(finalGameData);
                    } else {
                        log.warn("[LOAD-GAME] onGameSelected is NULL");
                    }
                });

            } catch (IllegalArgumentException e) {
                log.warn("Game is deleted: {}", e.getMessage());
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(lang.get(PGN_BROWSER_STATUS_GAME_DELETED));
                    showNotification(String.format(lang.get(PGN_BROWSER_MSG_GAME_DELETED), row.getId()));
                });
            } catch (Exception e) {
                log.error("Failed to load game", e);
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ERROR), e.getMessage()));
                    showNotification(String.format(lang.get(PGN_BROWSER_MSG_LOAD_ERROR), e.getMessage()));
                });
            }
        }).start();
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
                PgnFileEditor editor = new PgnFileEditor(pgnPath, currentIndex);
                String fullPgn = editor.readGame(selected.getIndexEntry());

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
                // ========== ЗАГРУЖАЕМ СВЕЖИЙ ЛЕНИВЫЙ ИНДЕКС ==========
                PgnIndexManager indexManager = new PgnIndexManager();
                LazyPgnIndex freshIndex = indexManager.loadLazyIndex(pgnPath);
                log.debug("Loaded LAZY index for editing: {} entries", freshIndex.getGameCount());

                // ========== ПОЛУЧАЕМ РЕАЛЬНЫЙ ID ИЗ СТРОКИ ==========
                int realGameId;
                GameIndexEntry oldEntry;

                if (row.getIndexEntry() != null) {
                    oldEntry = row.getIndexEntry();
                    realGameId = oldEntry.getId();
                } else if (row.getLightEntry() != null) {
                    realGameId = row.getLightEntry().id();
                    oldEntry = freshIndex.getFullEntry(realGameId);
                    if (oldEntry == null) {
                        oldEntry = freshIndex.getEntryById(realGameId);
                    }
                } else {
                    throw new IllegalArgumentException("Cannot determine real game ID for row: " + row.getId());
                }

                if (oldEntry == null) {
                    throw new IllegalArgumentException(String.format(
                            lang.get(PGN_BROWSER_GAME_NOT_FOUND_OR_DELETED), realGameId
                    ));
                }

                if (oldEntry.isDeleted()) {
                    throw new IllegalArgumentException(String.format(
                            lang.get(PGN_BROWSER_MSG_GAME_DELETED), realGameId
                    ));
                }

                // ========== 1. УДАЛЯЕМ СТАРУЮ ВЕРСИЮ ==========
                PgnGameOperation operation = new PgnGameOperation(pgnPath, freshIndex);
                PgnGameOperation.OperationResult deleteResult = operation.deleteGame(realGameId);

                if (deleteResult == null) {
                    throw new IllegalStateException("Failed to delete old game (result is null)");
                }
                log.debug("Old game {} marked as deleted: {}", realGameId, deleteResult.message());

                // ========== 2. ДОБАВЛЯЕМ НОВУЮ ВЕРСИЮ ==========
                String newPgn = updatedGameData.pgn();
                PgnGameOperation.OperationResult addResult = operation.addGame(newPgn);

                if (addResult == null) {
                    throw new IllegalStateException("Failed to add new game (result is null)");
                }
                log.debug("New game added with ID: {}", addResult.newEntry().getId());

                // ========== 3. ОБНОВЛЯЕМ ИНДЕКС ==========
                this.currentIndex = indexManager.loadLazyIndex(pgnPath);
                log.debug("Index reloaded after edit: {} entries", currentIndex.getGameCount());

                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(lang.get(PGN_BROWSER_EDIT_SAVED));
                    refreshAfterOperation();
                    showNotification(lang.get(PGN_BROWSER_MSG_EDIT_SUCCESS));
                });

            } catch (IllegalArgumentException e) {
                log.warn("Failed to save edited game: {}", e.getMessage());
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ERROR), e.getMessage()));
                    showNotification(String.format(lang.get(PGN_BROWSER_MSG_EDIT_ERROR), e.getMessage()));
                });
            } catch (Exception e) {
                log.error("Failed to save edited game", e);
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ERROR), e.getMessage()));
                    showNotification(String.format(lang.get(PGN_BROWSER_MSG_EDIT_ERROR), e.getMessage()));
                });
            }
        }).start();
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

        // ========== ПОЛУЧАЕМ ЗАПИСИ ИЗ ИНДЕКСА ==========
        List<GameIndexEntry> entriesToDelete = new ArrayList<>();
        for (GameTableRow row : selected) {
            GameIndexEntry entry = row.getIndexEntry(); // Теперь работает ленивая загрузка!
            if (entry == null) {
                // Пытаемся загрузить через currentIndex напрямую
                if (currentIndex instanceof LazyPgnIndex lazyIndex) {
                    entry = lazyIndex.getFullEntry(row.getId());
                }
                if (entry == null) {
                    entry = currentIndex.getEntryById(row.getId());
                }
            }
            if (entry == null) {
                showNotification(String.format(lang.get(PGN_BROWSER_MSG_DELETE_UNAVAILABLE), row.getId()));
                return;
            }
            entriesToDelete.add(entry);
        }

        int total = entriesToDelete.size();

        // ========== НОВЫЙ ДИАЛОГ ПОДТВЕРЖДЕНИЯ ==========
        DeleteConfirmDialog dialog = new DeleteConfirmDialog(entriesToDelete);
        if (!dialog.showAndWait()) {
            return; // Пользователь отменил
        }

        // ========== БЛОКИРУЕМ UI ==========
        setOperationsEnabled(false);
        progressIndicator.setVisible(true);
        statusLabel.setText(String.format(lang.get(PGN_BROWSER_DELETING), total));

        // ========== ПРОГРЕСС ДЛЯ БОЛЬШИХ ОПЕРАЦИЙ ==========

        ProgressDialog progressDialog = new ProgressDialog(
                String.format(lang.get(PGN_BROWSER_DELETING), total),
                lang.get(PGN_BROWSER_START_DELETING)
        );
        progressDialog.show();

        new Thread(() -> {
            try {
                // ========== ВАЖНО: СОЗДАЁМ НОВЫЙ ЭКЗЕМПЛЯР С АКТУАЛЬНЫМ ИНДЕКСОМ ==========
                PgnBatchOperation batchOp = new PgnBatchOperation(pgnPath, currentIndex);

                BatchOperationResult result = batchOp.deleteGamesBatch(entriesToDelete,
                        processed -> Platform.runLater(() -> progressDialog.updateProgress(
                                (double) processed / total,
                                String.format(lang.get(PGN_BROWSER_DELETING_PROCEED), total, processed),
                                String.format(lang.get(PGN_BROWSER_DELETED), processed)
                        )));

                // ========== ВАЖНО: ОБНОВЛЯЕМ currentIndex ПОСЛЕ ОПЕРАЦИИ ==========
                PgnIndex updatedIndex = batchOp.getIndex();
                if (updatedIndex != null) {
                    this.currentIndex = updatedIndex;
                    log.debug("Index updated after batch delete: {} active entries", currentIndex.getActiveCount());
                } else {
                    // Fallback: перезагружаем индекс
                    PgnIndexManager indexManager = new PgnIndexManager();
                    this.currentIndex = indexManager.loadIndex(pgnPath);
                    log.debug("Index reloaded after batch delete: {} active entries", currentIndex.getActiveCount());
                }

                progressDialog.updateProgress(1.0, String.format(lang.get(PGN_BROWSER_DELETED), result.successful()),
                        lang.get(PGN_BROWSER_STATUS_OPERATION_FINISHED));
                Thread.sleep(500);
                progressDialog.close();

                int finalDeletedCount = result.successful();
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_DELETED), finalDeletedCount));
                    // ========== ВАЖНО: ОБНОВЛЯЕМ ТАБЛИЦУ ==========
                    refreshAfterOperation();
                    showNotification(String.format(lang.get(PGN_BROWSER_MSG_DELETE_SUCCESS), finalDeletedCount));
                    setOperationsEnabled(true);
                });
            } catch (Exception e) {
                log.error("Failed to delete games", e);
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ERROR), e.getMessage()));
                    progressDialog.close();
                    showNotification(String.format(lang.get(PGN_BROWSER_MSG_DELETE_ERROR), e.getMessage()));
                    setOperationsEnabled(true);
                });
            }
        }).start();
    }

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

        // ========== ЗАГРУЖАЕМ СВЕЖИЙ ИНДЕКС ==========
        PgnIndexManager indexManager = new PgnIndexManager();
        PgnIndex freshIndex;
        try {
            freshIndex = indexManager.loadLazyIndex(pgnPath);
            log.debug("Loaded LAZY index for duplicate: {} entries", freshIndex.getGameCount());
        } catch (IOException e) {
            log.error("Failed to load index", e);
            showNotification(lang.get(PGN_BROWSER_MSG_DUPLICATE_ERROR));
            return;
        }

        // ========== ПОЛУЧАЕМ ЗАПИСЬ ==========
        GameIndexEntry entry = freshIndex.getEntryById(selected.getId());
        if (entry == null || entry.isDeleted()) {
            log.warn("Game {} not found or deleted", selected.getId());
            showNotification(String.format(lang.get(PGN_BROWSER_MSG_GAME_DELETED), selected.getId()));
            return;
        }

        progressIndicator.setVisible(true);
        statusLabel.setText(lang.get(PGN_BROWSER_DUPLICATING));

        new Thread(() -> {
            try {
                // ========== ДУБЛИРУЕМ ==========
                PgnGameOperation operation = new PgnGameOperation(pgnPath, freshIndex);
                PgnGameOperation.OperationResult result = operation.duplicateGame(entry.getId());

                // ========== ВАЖНО: ПЕРЕЗАГРУЖАЕМ ИНДЕКС ПОСЛЕ СОХРАНЕНИЯ ==========
                // Операция сохранила индекс, но LazyPgnIndex мог закэшировать старые данные
                // Перезагружаем индекс заново, чтобы получить актуальные данные
                PgnIndexManager reloadManager = new PgnIndexManager();
                this.currentIndex = reloadManager.loadLazyIndex(pgnPath);
                log.debug("Index reloaded after duplicate: {} entries", currentIndex.getGameCount());

                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(result.message());
                    // ========== ПЕРЕЗАГРУЖАЕМ ТАБЛИЦУ ==========
                    refreshAfterOperation();
                    showNotification(result.message());
                });

            } catch (Exception e) {
                log.error("Failed to duplicate game", e);
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ERROR), e.getMessage()));
                    showNotification(String.format(lang.get(PGN_BROWSER_MSG_DUPLICATE_ERROR), e.getMessage()));
                });
            }
        }).start();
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
        List<Integer> skippedIds = new ArrayList<>();

        for (GameTableRow row : selected) {
            // ========== ИСПРАВЛЕНО: ПРОВЕРЯЕМ, ЧТО ЗАПИСЬ НЕ УДАЛЕНА ==========
            GameIndexEntry entry = row.getIndexEntry();
            if (entry == null) {
                if (currentIndex instanceof LazyPgnIndex lazyIndex) {
                    entry = lazyIndex.getFullEntry(row.getId());
                }
                if (entry == null) {
                    entry = currentIndex.getEntryById(row.getId());
                }
            }

            if (entry == null) {
                showNotification(String.format(lang.get(PGN_BROWSER_MSG_COPY_UNAVAILABLE), row.getId()));
                return;
            }

            // ========== ПРОВЕРЯЕМ, НЕ УДАЛЕНА ЛИ ПАРТИЯ ==========
            if (entry.isDeleted()) {
                log.warn("Skipping deleted game: {}", entry.getId());
                skippedIds.add(entry.getId());
                continue;
            }

            entries.add(entry);
        }

        // ========== ЕСЛИ ВСЕ ПАРТИИ УДАЛЕНЫ ==========
        if (entries.isEmpty()) {
            showNotification(String.format(lang.get(PGN_BROWSER_MSG_COPY_SKIPPED_DELETED), skippedIds.size()));
            return;
        }

        // ========== ПРЕДУПРЕЖДАЕМ, ЧТО ЧАСТЬ ПАРТИЙ ПРОПУЩЕНА ==========
        if (!skippedIds.isEmpty()) {
            showNotification(String.format(lang.get(PGN_BROWSER_MSG_COPY_SKIPPED_DELETED_WARNING),
                    skippedIds.size(), entries.size()));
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
        if (currentIndex == null || repackStatusWidget == null) return;

        PgnRepacker.RepackStatus status = repacker.getRepackStatus(currentIndex);
        repackStatusWidget.updateStatus(status);

        if (repackButton != null) {
            boolean canRepack = !isRepacking && status.hasDeleted();
            repackButton.setDisable(!canRepack);

            if (isRepacking) {
                repackButton.setText(String.format(lang.get(PGN_BROWSER_BUTTON_REPACK_COUNT), status.deletedCount()));
            } else if (status.hasDeleted()) {
                repackButton.setText(String.format(lang.get(PGN_BROWSER_BUTTON_REPACK_COUNT), status.deletedCount()));
            } else {
                repackButton.setText(lang.get(PGN_BROWSER_BUTTON_REPACK));
            }
        }
    }

    private void checkAutoRepack() {
        if (currentIndex == null || isRepacking || repacker == null) return;

        if (currentIndex.needsRepack()) {
            double ratio = currentIndex.getGrowthRatio();
            int activeCount = currentIndex.getActiveCount();
            int deletedCount = repacker.getDeletedCount(currentIndex);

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
        if (isRepacking || currentIndex == null) return;

        if (!repacker.hasDeletedGames(currentIndex)) {
            showNotification(lang.get(PGN_BROWSER_MSG_NO_DELETED_GAMES));
            return;
        }

        int deletedCount = repacker.getDeletedCount(currentIndex);
        int activeCount = currentIndex.getActiveCount();
        double ratio = repacker.getGrowthRatio(currentIndex);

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
        if (isRepacking || currentIndex == null) return;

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
                PgnIndex newIndex = repacker.repack(
                        pgnPath,
                        currentIndex,
                        progress -> Platform.runLater(() -> {
                            if (repackDialog != null) {
                                repackDialog.updateProgress(progress);
                            }
                        })
                );

                // ========== ОБНОВЛЯЕМ ИНДЕКС ==========
                currentIndex = newIndex;

                Platform.runLater(() -> {
                    isRepacking = false;
                    setOperationsEnabled(true);

                    // ========== ОБНОВЛЯЕМ ТАБЛИЦУ ==========
                    refreshAfterRepack(newIndex);

                    showNotification(String.format(lang.get(PGN_BROWSER_REPACK_SUCCESS), newIndex.getActiveCount()));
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
        }).start();
    }

    private void refreshAfterRepack(PgnIndex newIndex) {
        log.debug("Refreshing after repack, new index has {} entries", newIndex.getActiveCount());

        // Обновляем индекс
        this.currentIndex = newIndex;

        // ========== ПОЛНАЯ ПЕРЕЗАГРУЗКА БРАУЗЕРА ==========
        refresh(true);

        totalLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_TOTAL), newIndex.getActiveCount()));
        updateRepackStatus();
        updateTitle();

        if (repackButton != null) {
            repackButton.setDisable(false);
        }
    }

    private void refreshAfterOperation() {
        try {
            long startTime = System.currentTimeMillis();
            log.debug("Starting refresh after operation...");

            PgnIndexManager indexManager = new PgnIndexManager();

            if (this.currentIndex instanceof LazyPgnIndex old) {
                old.close();
            }

            // ========== ВСЕГДА ЗАГРУЖАЕМ ЛЕНИВЫЙ ИНДЕКС ==========
            this.currentIndex = indexManager.loadLazyIndex(pgnPath);
            log.debug("Loaded LAZY index after refresh: {} entries", currentIndex.getGameCount());

            if (currentIndex == null) {
                log.error("Failed to load index after operation");
                Platform.runLater(() -> statusLabel.setText(lang.get(PGN_BROWSER_STATUS_ERROR_LOADING)));
                return;
            }

            LazyPgnIndex lazyIndex = (LazyPgnIndex) currentIndex;
            List<LightGameEntry> allLight = lazyIndex.getActiveLightEntries();

            log.debug("Loaded {} active entries ({} ms)", allLight.size(),
                    System.currentTimeMillis() - startTime);

            Platform.runLater(() -> {
                allRows.clear();
                int id = 0;
                for (LightGameEntry light : allLight) {
                    allRows.add(new GameTableRow(++id, light, "", this));
                }

                isSorted = false;
                sortedRows = null;
                currentPage = 0;
                allLoaded = false;
                isLoadingMore = false;

                applyFilter();                   // вместо ручного subList + loadBodiesAsync()

                updateRepackStatus();
                checkAutoRepack();
                updateTitle();
                updateButtonsState();

                log.debug("Table updated without bodies ({} ms)", System.currentTimeMillis() - startTime);

            });

        } catch (Exception e) {
            log.error("Failed to refresh after operation", e);
            Platform.runLater(() -> statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ERROR), e.getMessage())));
        }
    }

    /**
     * Асинхронно загружает тела партий для отображаемых строк
     */
    private void loadBodiesAsync() {
        int visibleCount = Math.min(PAGE_SIZE * 2, tableView.getItems().size());
        if (visibleCount == 0) return;

        // ========== ПРОВЕРЯЕМ, ЧТО ИНДЕКС - ЛЕНИВЫЙ ==========
        if (!(currentIndex instanceof LazyPgnIndex lazyIndex)) {
            log.warn("loadBodiesAsync: currentIndex is not LazyPgnIndex, skipping body loading");
            return;
        }

        statusLabel.setText(lang.get(PGN_BROWSER_STATUS_LOADING_BODIES));
        progressIndicator.setVisible(true);

        List<GameTableRow> visibleRows = new ArrayList<>(tableView.getItems().subList(0, visibleCount));

        new Thread(() -> {
            try {
                int loaded = 0;
                //int total = visibleRows.size();
                int total = lazyIndex.getEntryCount();

                for (GameTableRow row : visibleRows) {
                    LightGameEntry light = row.getLightEntry();
                    if (light == null) continue;

                    GameIndexEntry fullEntry = lazyIndex.getFullEntry(light.id());
                    if (fullEntry != null && !fullEntry.isDeleted()) {
                        try {
                            String body;
                            PgnFileEditor editor = new PgnFileEditor(pgnPath, currentIndex);
                            String bodyPgn = editor.readBody(fullEntry);
                            body = ChessSymbols.convertToChessSymbols(bodyPgn);
                            if (body.length() > 150) {
                                body = body.substring(0, 150) + "...";
                            }

                            final String finalBody = body;
                            final int rowIndex = allRows.indexOf(row);

                            Platform.runLater(() -> {
                                if (rowIndex >= 0 && rowIndex < allRows.size()) {
                                    GameTableRow updatedRow = allRows.get(rowIndex);
                                    updatedRow.setBody(finalBody);
                                    updatedRow.setIndexEntry(fullEntry);

                                    int tableIndex = tableView.getItems().indexOf(row);
                                    if (tableIndex >= 0) {
                                        tableView.getItems().set(tableIndex, updatedRow);
                                    }
                                }
                            });

                            loaded++;
                            if (loaded % 10 == 0) {
                                final int progress = loaded;
                                Platform.runLater(() -> statusLabel.setText(String.format(
                                        lang.get(PGN_BROWSER_STATUS_LOADING_BODIES_PROGRESS),
                                        progress, total
                                )));
                            }
                        } catch (Exception e) {
                            log.trace(" loadedBodyAsync: Failed to load body for game {}", fullEntry.getId());
                        }
                    }
                }

                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(
                            lang.get(PGN_BROWSER_STATUS_READY_WITH_COUNT),
                            allRows.size()
                    ));
                });

            } catch (Exception e) {
                log.error("Failed to load bodies", e);
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(
                            lang.get(PGN_BROWSER_STATUS_ERROR),
                            e.getMessage()
                    ));
                });
            }
        }).start();
    }

    private void setOperationsEnabled(boolean enabled) {
        if (buttonPanel != null) {
            for (Node node : buttonPanel.getChildren()) {
                if (node instanceof Button btn) {
                    if (btn == repackButton) {
                        btn.setDisable(isRepacking);
                        if (isRepacking) {
                            btn.setText(lang.get(PGN_BROWSER_BUTTON_REPACK_IN_PROGRESS));
                        } else {
                            btn.setText(lang.get(PGN_BROWSER_BUTTON_REPACK));
                        }
                    } else {
                        btn.setDisable(!enabled);
                    }
                }
            }
        }
        tableView.setDisable(!enabled);
    }

    // ========== ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ ==========
    private String extractBody(String fullPgn) {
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

    /** Копия GameData с телом из файла (все остальные поля сохраняются). */
    private GameData withRawBody(GameData g, String rawBody) {
        return new GameData(
                g.whitePlayer(), g.blackPlayer(), g.result(),
                g.whiteElo(), g.blackElo(), g.event(), g.site(), g.round(), g.subround(),
                g.date(), g.eco(), g.opening(), g.variation(), g.annotator(),
                g.whiteTeam(), g.blackTeam(), g.source(), g.whiteFideId(), g.blackFideId(),
                g.timeControl(), g.plyCount(), rawBody, g.fen(), g.isSetUp(),
                g.positionType(), g.deleted());
    }

    public void updateTitle() {
        if (stage == null) return;
        String title = String.format(lang.get(PGN_BROWSER_TITLE), pgnPath.getFileName());
        if (active) {
            title += lang.get(PGN_BROWSER_TITLE_ACTIVE);
        }
        if (currentIndex != null) {
            title += String.format(lang.get(PGN_BROWSER_TITLE_GAMES), currentIndex.getActiveCount());
        }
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

    /**
     * Сортирует партии по выбранной колонке
     *
     * @param columnName имя колонки (white, black, result, year, event, eco, opening, id)
     */
    public void sortGamesByColumn(String columnName) {
        log.debug("🔧 [{}] sortGamesByColumn: column={}", pgnPath.getFileName(), columnName);

        if (currentIndex == null) {
            log.warn("Current index is null, cannot sort");
            return;
        }

        progressIndicator.setVisible(true);
        statusLabel.setText(lang.get(PGN_BROWSER_SORTING));

        if (columnName.equals(currentSortColumn)) {
            sortAscending = !sortAscending;
        } else {
            currentSortColumn = columnName;
            sortAscending = true;
        }

        new Thread(() -> {
            try {
                List<LightGameEntry> allLight;
                if (currentIndex instanceof LazyPgnIndex lazyIndex) {
                    allLight = new ArrayList<>(lazyIndex.getLightEntries());
                } else {
                    List<LightGameEntry> fallback = currentIndex.getActiveEntries().stream()
                            .map(LightGameEntry::fromFull)
                            .toList();
                    allLight = new ArrayList<>(fallback);
                }

                Comparator<LightGameEntry> comparator = getComparatorForColumn(columnName);
                if (sortAscending) {
                    allLight.sort(comparator);
                } else {
                    allLight.sort(comparator.reversed());
                }

//                currentPage = 0;
//                allLoaded = false;
//                isLoadingMore = false;

                List<GameTableRow> rows = new ArrayList<>(allLight.size());
                int id = 0;
                for (LightGameEntry light : allLight) {
                    if (light.deleted()) continue;
                    rows.add(new GameTableRow(++id, light, "", this));
                }

                Platform.runLater(() -> {
                    sortedRows = rows;
                    isSorted = true;
                    totalEntriesCount = rows.size();
                    progressIndicator.setVisible(false);
                    updateColumnSortIndicators(columnName, sortAscending);
                    applyFilter();               // сброс currentPage, первая страница, учёт фильтра
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_SORTED), totalEntriesCount));
                });

            } catch (Exception e) {
                log.error("Failed to sort games", e);
                Platform.runLater(() -> {
                    progressIndicator.setVisible(false);
                    statusLabel.setText(String.format(lang.get(PGN_BROWSER_STATUS_ERROR), e.getMessage()));
                    isSorted = false;
                });
            }
        }).start();
    }

    /**
     * Возвращает компаратор для указанной колонки
     */
    private Comparator<LightGameEntry> getComparatorForColumn(String columnName) {
        return switch (columnName) {
            case "white" -> Comparator.comparing(LightGameEntry::white,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "black" -> Comparator.comparing(LightGameEntry::black,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "result" -> Comparator.comparing(LightGameEntry::result,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "year" -> Comparator.comparing(LightGameEntry::year,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "event" -> Comparator.comparing(LightGameEntry::event,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "eco" -> Comparator.comparing(LightGameEntry::eco,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "moves" -> Comparator.comparingInt(LightGameEntry::moveCount);
            default -> Comparator.comparingInt(LightGameEntry::id);
        };
    }

    /**
     * Обновляет индикаторы сортировки в заголовках колонок
     */
    private void updateColumnSortIndicators(String columnName, boolean ascending) {
        String indicator = ascending ? " ▲" : " ▼";

        // Сбрасываем все заголовки (без индикаторов)
        idColumn.setText(lang.get(PGN_BROWSER_COLUMN_ID));
        whiteColumn.setText(lang.get(PGN_BROWSER_COLUMN_WHITE));
        blackColumn.setText(lang.get(PGN_BROWSER_COLUMN_BLACK));
        resultColumn.setText(lang.get(PGN_BROWSER_COLUMN_RESULT));
        yearColumn.setText(lang.get(PGN_BROWSER_COLUMN_YEAR));
        eventColumn.setText(lang.get(PGN_BROWSER_COLUMN_EVENT));
        ecoColumn.setText(lang.get(PGN_BROWSER_COLUMN_ECO));
        movesColumn.setText(lang.get(PGN_BROWSER_COLUMN_MOVES));

        // Добавляем индикатор к нужной колонке
        switch (columnName) {
            case "white" -> whiteColumn.setText(whiteColumn.getText() + indicator);
            case "black" -> blackColumn.setText(blackColumn.getText() + indicator);
            case "result" -> resultColumn.setText(resultColumn.getText() + indicator);
            case "year" -> yearColumn.setText(yearColumn.getText() + indicator);
            case "event" -> eventColumn.setText(eventColumn.getText() + indicator);
            case "eco" -> ecoColumn.setText(ecoColumn.getText() + indicator);
            case "moves" -> movesColumn.setText(movesColumn.getText() + indicator);
            case "id" -> idColumn.setText(idColumn.getText() + indicator);
        }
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
        private GameIndexEntry indexEntry;
        private final LightGameEntry lightEntry;
        private final PgnFileBrowser browser;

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

        /**
         * Лениво загружает полную запись, если она ещё не загружена
         */
        public GameIndexEntry getIndexEntry() {
            if (indexEntry != null) {
                return indexEntry;
            }

            if (lightEntry == null || browser == null) {
                return null;
            }

            // Ленивая загрузка через LazyPgnIndex
            PgnIndex currentIndex = browser.getCurrentIndex();
            if (currentIndex instanceof LazyPgnIndex lazyIndex) {
                indexEntry = lazyIndex.getFullEntry(lightEntry.id());
                if (indexEntry != null) {
                    return indexEntry;
                }
            }

            // Fallback: пытаемся получить через EntryById
            if (currentIndex != null) {
                indexEntry = currentIndex.getEntryById(lightEntry.id());
            }

            return indexEntry;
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