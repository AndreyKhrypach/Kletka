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

import Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageManager;
import Khrypach.Andrey.chess.kletka.pgn.index.search.SearchCriteria;
import Khrypach.Andrey.chess.kletka.pgn.index.search.SearchCriteria.SortDir;
import Khrypach.Andrey.chess.kletka.pgn.index.search.SearchCriteria.SortGroup;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PgnSearchDialog {

    private final LanguageManager lang = LanguageManager.getInstance();

    private final Window owner;
    private final SearchCriteria initial;

    private Dialog<SearchCriteria> dialog;

    private TextField whiteField, blackField;
    private CheckBox ignoreColoursCheck;
    private TextField eventField, openingField, ecoFromField, ecoToField;
    private TextField yearFromField, yearToField;
    private TextField movesFromField, movesToField;
    private TextField whiteEloFromField, whiteEloToField;
    private TextField blackEloFromField, blackEloToField;
    private ComboBox<String> result1Combo, result2Combo;

    private final Map<String, List<ToggleButton[]>> sortGroups = new HashMap<>();
    private String activeSortGroup = null;

    private ToggleButton wNameUp, wNameDown, bNameUp, bNameDown;
    private ToggleButton wEloUp, wEloDown, bEloUp, bEloDown;
    private ToggleButton movesUp, movesDown;

    public PgnSearchDialog(Window owner, SearchCriteria initial) {
        this.owner = owner;
        this.initial = initial != null ? initial : SearchCriteria.empty();
        createDialog();
        fillFromCriteria();
    }

    public SearchCriteria showAndWait() {
        return dialog.showAndWait().orElse(null);
    }

    private void createDialog() {
        dialog = new Dialog<>();
        dialog.setTitle(lang.get(LanguageKeys.PGN_SEARCH_TITLE));
        dialog.setHeaderText(null);
        if (owner != null) {
            dialog.initOwner(owner);
            dialog.initModality(Modality.APPLICATION_MODAL);
        }

        ButtonType findType = new ButtonType(lang.get(LanguageKeys.PGN_SEARCH_FIND), ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelType = new ButtonType(lang.get(LanguageKeys.PGN_SEARCH_CANCEL), ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().addAll(findType, cancelType);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.setPadding(new Insets(16));

        int row = 0;

        // ---- Игроки ----
        whiteField = textField();
        blackField = textField();
        wNameUp = dir("↑"); wNameDown = dir("↓");
        bNameUp = dir("↑"); bNameDown = dir("↓");
        registerDirGroup("NAMES", wNameUp, wNameDown);
        registerDirGroup("NAMES", bNameUp, bNameDown);

        grid.add(new Label(lang.get(LanguageKeys.SAVE_LABEL_WHITE)), 0, row);
        grid.add(whiteField, 1, row);
        grid.add(dirBox(wNameUp, wNameDown), 2, row);
        row++;

        grid.add(new Label(lang.get(LanguageKeys.SAVE_LABEL_BLACK)), 0, row);
        grid.add(blackField, 1, row);
        grid.add(dirBox(bNameUp, bNameDown), 2, row);
        row++;

        ignoreColoursCheck = new CheckBox(lang.get(LanguageKeys.PGN_BROWSER_SEARCH_ELO_BOTH));
        grid.add(ignoreColoursCheck, 0, row, 3, 1);
        row++;

        // ---- Турнир / дебют ----
        eventField = textField();
        openingField = textField();
        ecoFromField = textField(); ecoToField = textField();
        yearFromField = intField(); yearToField = intField();

        grid.add(new Label(lang.get(LanguageKeys.SAVE_LABEL_EVENT)), 0, row);
        grid.add(eventField, 1, row, 2, 1);
        row++;

        grid.add(new Label(lang.get(LanguageKeys.SAVE_LABEL_OPENING)), 0, row);
        grid.add(openingField, 1, row, 2, 1);
        row++;

        grid.add(new Label(lang.get(LanguageKeys.SAVE_LABEL_ECO)), 0, row);
        grid.add(ecoFromField, 1, row);
        grid.add(ecoToField, 2, row);
        row++;

        grid.add(new Label(lang.get(LanguageKeys.SAVE_LABEL_YEAR)), 0, row);
        grid.add(yearFromField, 1, row);
        grid.add(yearToField, 2, row);
        row++;

        // ---- Ходы ----
        movesFromField = intField(); movesToField = intField();
        movesUp = dir("↑"); movesDown = dir("↓");
        registerDirGroup("MOVES", movesUp, movesDown);

        grid.add(new Label(lang.get(LanguageKeys.PGN_BROWSER_COLUMN_MOVES)), 0, row);
        grid.add(movesFromField, 1, row);
        grid.add(movesToField, 2, row);
        grid.add(dirBox(movesUp, movesDown), 3, row);
        row++;

        // ---- Elo ----
        whiteEloFromField = intField(); whiteEloToField = intField();
        blackEloFromField = intField(); blackEloToField = intField();
        wEloUp = dir("↑"); wEloDown = dir("↓");
        bEloUp = dir("↑"); bEloDown = dir("↓");
        registerDirGroup("ELO", wEloUp, wEloDown);
        registerDirGroup("ELO", bEloUp, bEloDown);

        grid.add(new Label(lang.get(LanguageKeys.SAVE_LABEL_ELO_WHITE)), 0, row);
        grid.add(whiteEloFromField, 1, row);
        grid.add(whiteEloToField, 2, row);
        grid.add(dirBox(wEloUp, wEloDown), 3, row);
        row++;

        grid.add(new Label(lang.get(LanguageKeys.SAVE_LABEL_ELO_BLACK)), 0, row);
        grid.add(blackEloFromField, 1, row);
        grid.add(blackEloToField, 2, row);
        grid.add(dirBox(bEloUp, bEloDown), 3, row);
        row++;

        // ---- Результат (2 слота) ----
        result1Combo = resultCombo();
        result2Combo = resultCombo();

        grid.add(new Label(lang.get(LanguageKeys.SAVE_LABEL_RESULT)), 0, row);
        grid.add(new HBox(8, result1Combo, result2Combo), 1, row, 3, 1);
        row++;

        // ---- Подсказка по сортировке ----
        Label sortHint = new Label(lang.get(LanguageKeys.PGN_SEARCH_SORT_HINT));
        sortHint.setStyle("-fx-font-size: 10px; -fx-text-fill: #888;");
        sortHint.setWrapText(true);
        grid.add(sortHint, 0, row, 4, 1);

        dialog.getDialogPane().setContent(grid);

        dialog.setResultConverter(btn -> {
            if (btn == findType) {
                return collect();
            }
            return null;
        });
    }

    // ========== элементы ==========

    private TextField textField() {
        TextField tf = new TextField();
        tf.setPrefWidth(200);
        return tf;
    }

    private TextField intField() {
        TextField tf = new TextField();
        tf.setPrefWidth(70);
        tf.setTextFormatter(new TextFormatter<>(c ->
                c.getControlNewText().matches("\\d{0,5}") ? c : null));
        return tf;
    }

    private ComboBox<String> resultCombo() {
        ComboBox<String> cb = new ComboBox<>();
        cb.getItems().addAll("—", "1-0", "0-1", "1/2-1/2", "*");
        cb.setValue("—");
        cb.setPrefWidth(110);
        return cb;
    }

    private ToggleButton dir(String text) {
        ToggleButton b = new ToggleButton(text);
        b.setPrefWidth(30);
        b.setOnAction(e -> onDirClick(b));
        return b;
    }

    private HBox dirBox(ToggleButton up, ToggleButton down) {
        HBox box = new HBox(2, up, down);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private void registerDirGroup(String group, ToggleButton up, ToggleButton down) {
        sortGroups.computeIfAbsent(group, k -> new ArrayList<>()).add(new ToggleButton[]{up, down});
    }

    private void onDirClick(ToggleButton clicked) {
        String group = groupOf(clicked);
        if (group == null) return;

        // снять «соседа» в той же паре
        for (ToggleButton[] pair : sortGroups.get(group)) {
            if (pair[0] != clicked) pair[0].setSelected(false);
            if (pair[1] != clicked) pair[1].setSelected(false);
        }

        if (clicked.isSelected()) {
            if (activeSortGroup != null && !activeSortGroup.equals(group)) {
                clearSortGroup(activeSortGroup);
            }
            activeSortGroup = group;
        } else {
            // клик по активной — снятие
            if (isSortGroupEmpty(group)) activeSortGroup = null;
        }
    }

    private String groupOf(ToggleButton b) {
        for (Map.Entry<String, List<ToggleButton[]>> en : sortGroups.entrySet()) {
            for (ToggleButton[] pair : en.getValue()) {
                if (pair[0] == b || pair[1] == b) return en.getKey();
            }
        }
        return null;
    }

    private void clearSortGroup(String group) {
        for (ToggleButton[] pair : sortGroups.getOrDefault(group, List.of())) {
            pair[0].setSelected(false);
            pair[1].setSelected(false);
        }
    }

    private boolean isSortGroupEmpty(String group) {
        for (ToggleButton[] pair : sortGroups.getOrDefault(group, List.of())) {
            if (pair[0].isSelected() || pair[1].isSelected()) return false;
        }
        return true;
    }

    private SortDir dirOf(ToggleButton up, ToggleButton down) {
        if (up.isSelected()) return SortDir.ASC;
        if (down.isSelected()) return SortDir.DESC;
        return SortDir.NONE;
    }

    // ========== заполнение / сбор ==========

    private void fillFromCriteria() {
        set(whiteField, initial.white());
        set(blackField, initial.black());
        ignoreColoursCheck.setSelected(initial.ignoreColours());

        set(eventField, initial.event());
        set(openingField, initial.opening());
        set(ecoFromField, initial.ecoFrom());
        set(ecoToField, initial.ecoTo());

        setInt(yearFromField, initial.yearFrom());
        setInt(yearToField, initial.yearTo());
        setInt(movesFromField, initial.movesFrom());
        setInt(movesToField, initial.movesTo());

        setInt(whiteEloFromField, initial.whiteEloFrom());
        setInt(whiteEloToField, initial.whiteEloTo());
        setInt(blackEloFromField, initial.blackEloFrom());
        setInt(blackEloToField, initial.blackEloTo());

        result1Combo.setValue(initial.result1() == null ? "—" : initial.result1());
        result2Combo.setValue(initial.result2() == null ? "—" : initial.result2());

        // сортировка
        if (initial.sortGroup() == SortGroup.NAMES) {
            wNameUp.setSelected(initial.whiteDir() == SortDir.ASC);
            wNameDown.setSelected(initial.whiteDir() == SortDir.DESC);
            bNameUp.setSelected(initial.blackDir() == SortDir.ASC);
            bNameDown.setSelected(initial.blackDir() == SortDir.DESC);
            activeSortGroup = "NAMES";
        } else if (initial.sortGroup() == SortGroup.ELO) {
            wEloUp.setSelected(initial.whiteDir() == SortDir.ASC);
            wEloDown.setSelected(initial.whiteDir() == SortDir.DESC);
            bEloUp.setSelected(initial.blackDir() == SortDir.ASC);
            bEloDown.setSelected(initial.blackDir() == SortDir.DESC);
            activeSortGroup = "ELO";
        } else if (initial.sortGroup() == SortGroup.MOVES) {
            movesUp.setSelected(initial.movesDir() == SortDir.ASC);
            movesDown.setSelected(initial.movesDir() == SortDir.DESC);
            activeSortGroup = "MOVES";
        }
    }

    private SearchCriteria collect() {
        SortGroup group = SortGroup.NONE;
        SortDir wDir = SortDir.NONE, bDir = SortDir.NONE, mDir = SortDir.NONE;

        if ("NAMES".equals(activeSortGroup)) {
            group = SortGroup.NAMES;
            wDir = dirOf(wNameUp, wNameDown);
            bDir = dirOf(bNameUp, bNameDown);
        } else if ("ELO".equals(activeSortGroup)) {
            group = SortGroup.ELO;
            wDir = dirOf(wEloUp, wEloDown);
            bDir = dirOf(bEloUp, bEloDown);
        } else if ("MOVES".equals(activeSortGroup)) {
            group = SortGroup.MOVES;
            mDir = dirOf(movesUp, movesDown);
        }

        return new SearchCriteria(
                trim(whiteField), trim(blackField), ignoreColoursCheck.isSelected(),
                trim(eventField), trim(openingField),
                trim(ecoFromField), trim(ecoToField),
                intVal(yearFromField), intVal(yearToField),
                intVal(movesFromField), intVal(movesToField),
                intVal(whiteEloFromField), intVal(whiteEloToField),
                intVal(blackEloFromField), intVal(blackEloToField),
                comboVal(result1Combo), comboVal(result2Combo),
                group, wDir, bDir, mDir
        );
    }

    private static void set(TextField f, String v) { f.setText(v == null ? "" : v); }
    private static void setInt(TextField f, Integer v) { f.setText(v == null ? "" : String.valueOf(v)); }
    private static String trim(TextField f) {
        String t = f.getText();
        return (t == null || t.trim().isEmpty()) ? null : t.trim();
    }
    private static Integer intVal(TextField f) {
        String t = trim(f);
        if (t == null) return null;
        try { return Integer.parseInt(t); } catch (NumberFormatException e) { return null; }
    }
    private static String comboVal(ComboBox<String> cb) {
        String v = cb.getValue();
        return (v == null || "—".equals(v)) ? null : v;
    }
}
