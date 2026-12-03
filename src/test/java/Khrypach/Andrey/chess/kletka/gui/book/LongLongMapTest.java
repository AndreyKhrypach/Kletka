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

package Khrypach.Andrey.chess.kletka.gui.book;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class LongLongMapTest {

    private static final long MISSING = LongLongMap.MISSING;

    // ============================================================
    // БАЗОВЫЕ ОПЕРАЦИИ
    // ============================================================

    @Test
    @DisplayName("MISSING == -1: сентинел отсутствия значения")
    void missingSentinel() {
        assertEquals(-1L, MISSING);
    }

    @Test
    @DisplayName("get по отсутствующему ключу возвращает MISSING")
    void getReturnsMissingForAbsentKey() {
        LongLongMap map = new LongLongMap(16);

        assertEquals(MISSING, map.get(42L));
        assertEquals(MISSING, map.get(-42L));
        assertEquals(MISSING, map.get(0L));
        assertEquals(MISSING, map.get(Long.MAX_VALUE));
        assertEquals(MISSING, map.get(Long.MIN_VALUE));
    }

    @Test
    @DisplayName("put/get: значение сохраняется и читается")
    void putThenGet() {
        LongLongMap map = new LongLongMap(16);

        map.put(1L, 100L);
        map.put(2L, 200L);

        assertEquals(100L, map.get(1L));
        assertEquals(200L, map.get(2L));
        assertEquals(MISSING, map.get(3L));
    }

    @Test
    @DisplayName("put с существующим ключом перезаписывает значение")
    void putOverwritesExistingKey() {
        LongLongMap map = new LongLongMap(16);

        map.put(7L, 1L);
        map.put(7L, 2L);
        map.put(7L, 3L);

        assertEquals(3L, map.get(7L));
    }

    @Test
    @DisplayName("Граничные ключи и значения: 0, MIN/MAX, -1 как ключ")
    void boundaryKeysAndValues() {
        LongLongMap map = new LongLongMap(16);

        map.put(0L, 0L);                       // ключ 0 не конфликтует с «пусто»
        map.put(Long.MAX_VALUE, Long.MAX_VALUE);
        map.put(Long.MIN_VALUE, Long.MIN_VALUE);
        map.put(-1L, 123L);                    // -1 допустим как КЛЮЧ

        assertEquals(0L, map.get(0L));
        assertEquals(Long.MAX_VALUE, map.get(Long.MAX_VALUE));
        assertEquals(Long.MIN_VALUE, map.get(Long.MIN_VALUE));
        assertEquals(123L, map.get(-1L));
    }

    @Test
    @DisplayName("MISSING как значение не сохраняется — известное ограничение")
    void missingValueIsNotStorable() {
        LongLongMap map = new LongLongMap(16);

        map.put(5L, MISSING);

        // Слот остаётся «пустым» по values[], ключ не читается
        assertEquals(MISSING, map.get(5L));

        // И слот переиспользуется другим ключом без исключений
        map.put(6L, 60L);
        assertEquals(60L, map.get(6L));
    }

    // ============================================================
    // РОСТ / ПРОБИРОВАНИЕ
    // ============================================================

    @Test
    @DisplayName("Много вставок: рост таблицы сохраняет все значения")
    void growthKeepsAllEntries() {
        LongLongMap map = new LongLongMap(4);   // старт с минимальной ёмкости
        int n = 100_000;

        for (int i = 0; i < n; i++) {
            map.put(i, (long) i * 3);
        }
        for (int i = 0; i < n; i++) {
            assertEquals((long) i * 3, map.get(i), "потерян ключ " + i);
        }
        assertEquals(MISSING, map.get((long) n));
    }

    @Test
    @DisplayName("Ключи, различающиеся только старшими битами, не теряются")
    void highBitKeysAreDistinguished() {
        LongLongMap map = new LongLongMap(8);
        int n = 8_192;

        for (int i = 0; i < n; i++) {
            long key = ((long) i << 40) | i;    // spread должен развести их по слотам
            map.put(key, i);
        }
        for (int i = 0; i < n; i++) {
            long key = ((long) i << 40) | i;
            assertEquals(i, map.get(key), "потерян ключ " + key);
        }
    }

    @Test
    @DisplayName("Последовательные ключи (линейное пробирование) читаются корректно")
    void sequentialKeysWithProbing() {
        LongLongMap map = new LongLongMap(0);   // минимальная ёмкость 1024
        int n = 3_000;                          // > resizeAt => несколько grow

        for (int i = 0; i < n; i++) {
            map.put(i, ~(long) i);
        }
        for (int i = 0; i < n; i++) {
            assertEquals(~(long) i, map.get(i));
        }
    }

    @Test
    @DisplayName("put после роста по уже существующему ключу обновляет, а не дублирует")
    void putExistingKeyAfterGrowth() {
        LongLongMap map = new LongLongMap(4);
        map.put(11L, 1L);

        for (long i = 1000; i < 3000; i++) {
            map.put(i, i);
        }

        map.put(11L, 2L);
        assertEquals(2L, map.get(11L));

        for (long i = 1000; i < 3000; i++) {
            assertEquals(i, map.get(i));
        }
    }

    @Test
    @DisplayName("Отрицательные ключи и значения работают после роста")
    void negativeKeysSurviveGrowth() {
        LongLongMap map = new LongLongMap(4);

        for (long i = 0; i < 5_000; i++) {
            map.put(-i - 2, -i - 1000);         // без -1, чтобы не задеть сентинел
        }
        for (long i = 0; i < 5_000; i++) {
            assertEquals(-i - 1000, map.get(-i - 2));
        }
    }

    // ============================================================
    // CLEAR
    // ============================================================

    @Test
    @DisplayName("clear: все ключи становятся отсутствующими, ёмкость сохраняется")
    void clearResetsEntries() {
        LongLongMap map = new LongLongMap(16);
        for (long i = 0; i < 1_000; i++) {
            map.put(i, i + 1);
        }

        map.clear();

        for (long i = 0; i < 1_000; i++) {
            assertEquals(MISSING, map.get(i));
        }
    }

    @Test
    @DisplayName("После clear таблица пригодна к повторному использованию")
    void reusableAfterClear() {
        LongLongMap map = new LongLongMap(16);
        for (long i = 0; i < 1_000; i++) {
            map.put(i, i);
        }
        map.clear();

        for (long i = 0; i < 1_000; i++) {
            map.put(i * 7, i * 13);
        }
        for (long i = 0; i < 1_000; i++) {
            assertEquals(i * 13, map.get(i * 7));
            assertEquals(MISSING, map.get(i * 7 + 1));   // старые ключи не «ожили»
        }
    }

    @Test
    @DisplayName("clear на пустой таблице безопасен")
    void clearOnEmptyMap() {
        LongLongMap map = new LongLongMap(16);

        map.clear();

        assertEquals(MISSING, map.get(1L));
        map.put(1L, 1L);
        assertNotEquals(MISSING, map.get(1L));
    }
}