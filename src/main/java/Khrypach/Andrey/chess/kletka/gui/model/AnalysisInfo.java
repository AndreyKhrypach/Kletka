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

package Khrypach.Andrey.chess.kletka.gui.model;

import Khrypach.Andrey.chess.kletka.gui.languages.LanguageKeys;
import Khrypach.Andrey.chess.kletka.gui.languages.LanguageManager;
import lombok.Getter;
import lombok.Setter;

@Setter
@Getter
public class AnalysisInfo {

    private final LanguageManager lang = LanguageManager.getInstance();

    private int depth = 0;
    private int selDepth = 0;
    private int score = 0;
    private boolean scoreIsMate = false;
    private String pv = "";
    private int nodes = 0;
    private int nps = 0;
    private int time = 0;
    private int hashFull = 0;
    private int tbHits = 0;
    private boolean lowerBound = false;
    private boolean upperbound = false;
    private String currMove = "";
    private int currMoveNumber = 0;

    private int wdlWin = -1;
    private int wdlDraw = -1;
    private int wdlLoss = -1;

    public boolean hasWdl() {
        return wdlWin >= 0 && wdlDraw >= 0 && wdlLoss >= 0;
    }

    /**
     * Возвращает отформатированную строку WDL
     * @param sideName - название стороны, для которой отображается WDL ("Белые" или "Черные")
     */
    public String getFormattedWdl(String sideName) {
        if (!hasWdl()) return "";

        LanguageManager lang = LanguageManager.getInstance();

        // WDL приходит в промилле (тысячных долях), делим на 10 для процентов
        return String.format("%s %s %d%% %s %d%% %s %d%%",
                sideName,
                lang.get(LanguageKeys.WDL_WIN),
                wdlWin / 10,
                lang.get(LanguageKeys.WDL_DRAW),
                wdlDraw / 10,
                lang.get(LanguageKeys.WDL_LOSS),
                wdlLoss / 10
        );
    }
}