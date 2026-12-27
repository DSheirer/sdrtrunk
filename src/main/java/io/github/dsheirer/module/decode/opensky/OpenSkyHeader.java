/*
 * *****************************************************************************
 * Copyright (C) 2014-2026 Dennis Sheirer
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 * ****************************************************************************
 */
package io.github.dsheirer.module.decode.opensky;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;

/**
 * OpenSky slot header, decoded from slot symbols 5 to 74: the first two 35-symbol blocks of the slot.
 *
 * The header is one systematic linear block code, observed on DART recordings from 2020, 2024 and 2025 (March and October).  Data is in
 * symbols 5 to 32, which include the slot type (symbol 5) and the fixed sync symbols, and parity fills symbols 33 to
 * 74.  The data bits that change in the recordings are:
 * <pre>
 *   symbols 5, 40, 41  slot type: A = -3, -3, +3 and B = +3, +3, -3.  The type changes only these three symbols, so
 *                      it is outside the parity.
 *   symbol 11          slot format: -1 for the main format, -3 for the alternate format (about 1 slot in 9)
 *   symbols 30-31      superframe slot counter, 1 to 15 (see getSuperframeSlot)
 *   17 other bits      shown as getHeaderValue.  They include a call number and the call's group, see getCallNumber.
 *                      Without a call, they have a value that depends on the site.  In October 2025 about half the idle
 *                      slots on every channel have a second value that is the same at all sites.
 * </pre>
 * The other data bits never change in the recordings.  The code is learned from them: a reference codeword plus the
 * change that each changing bit makes.  The decoder reads the data bits from the received symbols, then tries every
 * correction of up to 3 data symbols, to any level, for each slot type, and picks the codeword nearest to the received
 * symbols.  A slot
 * whose unchanging data bits differ, for example from another system, won't match and decodes as invalid.
 */
public final class OpenSkyHeader
{
    /** First slot symbol of the header */
    public static final int START = 5;
    /** Header symbols, from START */
    public static final int LENGTH = 70;
    /** Smallest number of symbols that differ between two codewords of the same slot type */
    public static final int MINIMUM_SPACING = 23;
    /**
     * Largest distance, in frequency-level steps summed over the header symbols, accepted as a header.  Two codewords of
     * the same slot type differ by at least MINIMUM_SPACING steps, so up to this many are corrected unambiguously.
     */
    public static final int MAX_DISTANCE = (MINIMUM_SPACING - 1) / 2;
    /** Most data symbols corrected in the search for the nearest codeword */
    private static final int MAX_DATA_CORRECTIONS = 3;
    /** Counter digit of each level: levels -3, -1, +3, +1 count 0, 1, 2, 3. */
    private static final int[] COUNTER_DIGIT = {0, 1, 3, 2};
    private static final int TYPE = 5;
    private static final int FORMAT = 11;
    private static final int COUNTER_HIGH = 31;
    private static final int COUNTER_LOW = 30;
    /**
     * Header bits of the header value, as {symbol, bit} with bit 1 = high bit of the level (0 to 3) and bit 0 = low
     * bit, from the most significant bit of the value.
     */
    private static final int[][] VALUE_BITS = {{32, 1}, {29, 0}, {29, 1}, {28, 0}, {26, 1}, {25, 0}, {24, 1}, {24, 0},
        {23, 1}, {23, 0}, {22, 1}, {22, 0}, {21, 1}, {21, 0}, {18, 0}, {15, 0}, {14, 0}};

    /**
     * Header bits of the call number and group, most significant first, as 2 x symbol + 0 for the low Gray bit or 1 for
     * the high Gray bit
     */
    private static final int[] CALL_BITS = {48, 59, 58, 57, 32, 41, 40, 39, 38, 37, 36, 47, 46, 45, 44, 43, 42};
    /** Mask of each of the bits */
    private static final int[] CALL_MASK = {0, 1, 0, 1, 0, 0, 0, 1, 1, 1, 1, 1, 1, 0, 1, 0, 1};
    private static final IntField CALL_NUMBER = IntField.length4(0);
    private static final IntField CALL_GROUP = IntField.range(4, 16);

    /** Type B codeword with every changing data bit at its most common value */
    private static final int[] REFERENCE = levels("3022031230002321213032223130310311030111312320100301021000023030300020");
    /** Change, as level XOR, between a type A and a type B slot */
    private static final int[] TYPE_ROW = levels("3000000000000000000000000000000000033000000000000000000000000000000000");
    /** Data bit, as {symbol, bit}, that each row changes */
    private static final int[][] PIVOTS = {{32, 1}, {31, 0}, {31, 1}, {30, 0}, {30, 1}, {29, 0}, {29, 1}, {28, 0},
        {26, 1}, {25, 0}, {24, 0}, {23, 0}, {23, 1}, {22, 0}, {22, 1}, {15, 0}, {14, 0}, {11, 0}, {24, 1}, {21, 1}, {21, 0},
        {18, 0}, {11, 1}};
    /**
     * Change, as level XOR, that each changing data bit makes to the codeword.  Each row changes only its own data bit
     * among the changing data bits, so the data bits are read independently.
     */
    private static final int[][] ROWS = {
        levels("0000000000000000000000000002111110100123222131320111030213120230211310"),
        levels("0000000000000000000000000010230033000231112211232002233030123133033303"),
        levels("0000000000000000000000000020121131100112221033111100012101222302103212"),
        levels("0000000000000000000000000100333330200301212232010332030321201320323021"),
        levels("0000000000000000000000000200221321100212130011121310101332113331332123"),
        levels("0000000000000000000000001000213020300101330200123001103033032120310110"),
        levels("0000000000000000000000002000030011300303310111223102202102100320330220"),
        levels("0000000000000000000000030000203310200000133103311003021011012330203303"),
        levels("0000000000010001000022000000103012200121000011112312332313120202321010"),
        levels("0000000000200202000010000000311203200011332022212201233322303221222303"),
        levels("0000000000000000000100000000010211200131213102313011011132003303021002"),
        levels("0000000000010003001000000000133322300110012330223221302120112231211220"),
        levels("0000000000000000002000000000320212000331323002231301100032213301030332"),
        levels("0000000000000000010000000000101022300101230013221330332133321022233102"),
        levels("0000000000000000020000000000202113300303110022033311310302233020013300"),
        levels("0000000000100000000000000000311121000320323333303200101023001333313020"),
        levels("0000000001000000000000000000302101200120301312102303230133113100232113"),
        levels("0000001000000000000000000000102313200331212210112303032313332013313222"),
        levels("0000000000200202000200000000330213000132311032220012322003000300000200"),
        levels("0000000000000000200000000000013101300021120200033123213002030220103022"),
        levels("0000000000010003100000000000001200200220113201322330001330001221030110"),
        levels("0000000000000100000000000000322233100113202002012003233012322011210010"),
        levels("0000002000000000000000000000302230000212131030221212101232211123232030")};
    /**
     * Data corrections tried by the decoder, as the rows to apply: every combination of up to MAX_DATA_CORRECTIONS data
     * symbols, each changed to any other level that its changing bits allow.
     */
    private static final int[][] CORRECTIONS = corrections();

    private final int[] mCodeword;
    private final int mDistance;

    private OpenSkyHeader(int[] codeword, int distance)
    {
        mCodeword = codeword;
        mDistance = distance;
    }

    /**
     * Decodes the header of a slot.
     * @param levels of the 280 slot symbols, 0 to 3
     * @return nearest header, valid or not
     */
    public static OpenSkyHeader decode(int[] levels)
    {
        int[] best = null;
        int bestDistance = Integer.MAX_VALUE;

        for(int type = 0; type < 2; type++)
        {
            //Codeword of this slot type with the data bits as received
            int[] base = REFERENCE.clone();

            if(type == 1)
            {
                xor(base, TYPE_ROW);
            }

            for(int row = 0; row < ROWS.length; row++)
            {
                int bit = 1 << PIVOTS[row][1];

                if(((levels[PIVOTS[row][0]] ^ base[PIVOTS[row][0] - START]) & bit) != 0)
                {
                    xor(base, ROWS[row]);
                }
            }

            for(int[] correction : CORRECTIONS)
            {
                int distance = distance(levels, base, correction, bestDistance);

                if(distance < bestDistance)
                {
                    bestDistance = distance;
                    best = base.clone();

                    for(int row : correction)
                    {
                        xor(best, ROWS[row]);
                    }
                }
            }
        }

        return new OpenSkyHeader(best, bestDistance);
    }

    /** Indicates the slot header matches a header codeword within MAX_DISTANCE. */
    public boolean isValid()
    {
        return mDistance <= MAX_DISTANCE;
    }

    /** Distance, in frequency-level steps, from the received header to the decoded codeword: 0 if no errors. */
    public int getDistance()
    {
        return mDistance;
    }

    /**
     * Slot type, from the decoded slot type symbol.
     * @return A or B
     */
    public char getSlotType()
    {
        return getLevel(TYPE) == 0 ? 'A' : 'B';
    }

    /** Indicates the alternate slot format: sync symbol 11 at -3 instead of -1. */
    public boolean isAlternateFormat()
    {
        return getLevel(FORMAT) == 0;
    }

    /**
     * Superframe slot counter: steps 1 to 15 from slot to slot, then starts again at 1.  On DART it skips a value
     * about once every 20 slots, with no slot missing, so it isn't a plain slot index.  Symbol 31 is the high base-4
     * digit and symbol 30 the low digit, with levels -3, -1, +3, +1 counting 0, 1, 2, 3.
     * @return 1 to 15
     */
    public int getSuperframeSlot()
    {
        return 4 * COUNTER_DIGIT[getLevel(COUNTER_HIGH)] + COUNTER_DIGIT[getLevel(COUNTER_LOW)];
    }

    /**
     * Header data bits from symbols 14 to 31, with the field mask removed and the most significant bit first.  Each
     * level is Gray mapped, low bit first, and each group of three symbols is a 6-bit unit of the header code, least
     * significant bit first.  Only the bits of the call number and group have known mask values.
     */
    private CorrectedBinaryMessage getCallFields()
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(CALL_BITS.length);

        for(int x = 0; x < CALL_BITS.length; x++)
        {
            int level = getLevel(CALL_BITS[x] / 2);
            int bit = CALL_BITS[x] % 2 == 0 ? (level ^ level >>> 1) & 1 : level >>> 1;

            if((bit ^ CALL_MASK[x]) == 1)
            {
                message.set(x);
            }
        }

        return message;
    }

    /**
     * Number of the call that is active in this timeslot or in the other timeslot with the same slot type.
     * @return 1 to 15, the same number as in the call's voice packets, or 0 without a call
     */
    public int getCallNumber()
    {
        return getCallFields().getInt(CALL_NUMBER);
    }

    /**
     * Group of the active call.  Only meaningful when there is a call number.  The bits for values above 4095 are
     * inferred from two groups, 4201 and 4202.
     */
    public int getGroup()
    {
        return getCallFields().getInt(CALL_GROUP);
    }

    /** The 17 other changing header bits, including the call number and group. */
    public int getHeaderValue()
    {
        int value = 0;

        for(int[] bit : VALUE_BITS)
        {
            value = (value << 1) | ((getLevel(bit[0]) >> bit[1]) & 1);
        }

        return value;
    }

    /**
     * Level of a decoded header symbol.
     * @param position in the slot, START to START + LENGTH - 1
     * @return level 0 to 3
     */
    public int getLevel(int position)
    {
        return mCodeword[position - START];
    }

    /**
     * Distance from the received symbols to the base codeword with the correction rows applied, or a value of at least
     * limit if it is no closer than limit.
     */
    private static int distance(int[] levels, int[] base, int[] correction, int limit)
    {
        int distance = 0;

        for(int x = 0; x < LENGTH && distance < limit; x++)
        {
            int level = base[x];

            for(int row : correction)
            {
                level ^= ROWS[row][x];
            }

            distance += Math.abs(levels[START + x] - level);
        }

        return distance;
    }

    /**
     * Builds the corrections: no correction, then every combination of 1 to MAX_DATA_CORRECTIONS data symbols, each
     * with any non-empty set of its rows.
     */
    private static int[][] corrections()
    {
        //Row sets of each data symbol: each non-empty set of the rows that change that symbol
        java.util.Map<Integer,java.util.List<Integer>> bySymbol = new java.util.TreeMap<>();

        for(int row = 0; row < PIVOTS.length; row++)
        {
            bySymbol.computeIfAbsent(PIVOTS[row][0], k -> new java.util.ArrayList<>()).add(row);
        }

        java.util.List<java.util.List<int[]>> options = new java.util.ArrayList<>();

        for(java.util.List<Integer> rows : bySymbol.values())
        {
            java.util.List<int[]> sets = new java.util.ArrayList<>();

            for(int mask = 1; mask < (1 << rows.size()); mask++)
            {
                int[] set = new int[Integer.bitCount(mask)];
                int count = 0;

                for(int x = 0; x < rows.size(); x++)
                {
                    if((mask & (1 << x)) != 0)
                    {
                        set[count++] = rows.get(x);
                    }
                }

                sets.add(set);
            }

            options.add(sets);
        }

        java.util.List<int[]> corrections = new java.util.ArrayList<>();
        corrections.add(new int[0]);
        addCorrections(options, 0, new int[0], 0, corrections);
        return corrections.toArray(new int[0][]);
    }

    private static void addCorrections(java.util.List<java.util.List<int[]>> options, int first, int[] rows, int symbols,
                                       java.util.List<int[]> corrections)
    {
        if(symbols == MAX_DATA_CORRECTIONS)
        {
            return;
        }

        for(int symbol = first; symbol < options.size(); symbol++)
        {
            for(int[] set : options.get(symbol))
            {
                int[] combined = java.util.Arrays.copyOf(rows, rows.length + set.length);
                System.arraycopy(set, 0, combined, rows.length, set.length);
                corrections.add(combined);
                addCorrections(options, symbol + 1, combined, symbols + 1, corrections);
            }
        }
    }

    private static void xor(int[] codeword, int[] row)
    {
        for(int x = 0; x < LENGTH; x++)
        {
            codeword[x] ^= row[x];
        }
    }

    private static int[] levels(String symbols)
    {
        int[] levels = new int[symbols.length()];

        for(int x = 0; x < levels.length; x++)
        {
            levels[x] = symbols.charAt(x) - '0';
        }

        return levels;
    }
}
