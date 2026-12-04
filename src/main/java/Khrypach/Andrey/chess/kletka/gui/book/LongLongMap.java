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

import java.util.Arrays;

/**
 * Компактная хеш-таблица long -> long (open addressing, линейное пробирование).
 * Нужна вместо HashMap&lt;Long,Long&gt;: 1-2 млн позиций занимают десятки МБ,
 * а не сотни (боксинг ключей и значений).
 */
final class LongLongMap {

    static final long MISSING = -1L;

    private long[] keys;
    private long[] values;
    private int mask;
    private int size;
    private int resizeAt;

    LongLongMap(int expected) {
        int cap = 1 << 10;
        while (cap < expected * 2 && cap < (1 << 26)) {
            cap <<= 1;
        }
        allocate(cap);
    }

    private void allocate(int cap) {
        keys = new long[cap];
        values = new long[cap];
        Arrays.fill(values, MISSING);
        mask = cap - 1;
        resizeAt = cap >>> 1;
        size = 0;
    }

    long get(long key) {
        int i = spread(key) & mask;
        while (true) {
            long v = values[i];
            if (v == MISSING) return MISSING;
            if (keys[i] == key) return v;
            i = (i + 1) & mask;
        }
    }

    void put(long key, long value) {
        if (size >= resizeAt) grow();
        int i = spread(key) & mask;
        while (values[i] != MISSING && keys[i] != key) {
            i = (i + 1) & mask;
        }
        if (values[i] == MISSING) {
            keys[i] = key;
            size++;
        }
        values[i] = value;
    }

    void clear() {
        Arrays.fill(values, MISSING);
        size = 0;
    }

    private void grow() {
        long[] oldKeys = keys;
        long[] oldValues = values;
        allocate(oldKeys.length << 1);
        for (int i = 0; i < oldKeys.length; i++) {
            if (oldValues[i] != MISSING) {
                put(oldKeys[i], oldValues[i]);
            }
        }
    }

    private static int spread(long h) {
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        h *= 0xc4ceb9fe1a85ec53L;
        h ^= h >>> 33;
        return (int) h;
    }
}
