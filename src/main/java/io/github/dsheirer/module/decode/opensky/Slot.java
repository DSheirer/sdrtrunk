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

import io.github.dsheirer.dsp.symbol.Dibit;

/**
 * OpenSky slot structure, as observed on the DART system.
 *
 * The channel is a continuous sequence of 280-symbol (29.17 ms) slots.  Symbols are numbered here by frequency level,
 * from 0 (-3, lowest frequency) to 3 (+3, highest frequency).  Each slot starts with:
 * <pre>
 *   0-4   2 2 3 1 3            fixed
 *   5     0 or 3               alternates from slot to slot: slot type A (0) or B (3)
 *   6-13  0 2 2 0 3 1 2 3      sync; symbol 11 is 0 in the alternate slot format, and 6 to 10 change while the site
 *                              receives a radio (see Header.hasUplinkEcho).  Symbol 3 is then symbol 6 with its
 *                              lowest bit inverted, as it is in the sync.
 *   14-17 usually 0 0 0 2      header data
 * </pre>
 * Symbols 5 to 74 carry the slot header: data in 5 to 32, which includes the slot type and the sync, and parity in 33
 * to 74 (see Header).  The slot is laid out as eight 35-symbol blocks from symbol 5, each starting with marker
 * symbols that depend on the slot type: 40-41, 75-76, 110-112, 145-146, 180-182, 215-216 and 250.
 * The packet ending in this slot starts in the preceding slot.
 *
 * In scene of incident (SOI) mode, where a vehicle repeats for the radios around it, symbols 12 and 13 are 3 2.
 *
 * Some slots start with an alternate sync, 0 0 1 x 3 instead of 2 2 3 1 3.  A network site sends it in about one of 300
 * slots, for an unknown reason.  In SOI mode, every slot of some calls has it, and those are probably sent by a radio
 * instead of the vehicle.  The x changes with the radio's transmission.
 * See PacketCode for the protected symbols and the extended header checks at 77-78.
 *
 * Bitstream recordings use the dibit convention of the other 4-level FSK protocols: +3 = 01, +1 = 00, -1 = 10 and
 * -3 = 11.  Messages show the levels as two bits each in level order: -3 = 00, -1 = 01, +1 = 10 and +3 = 11.
 */
public final class Slot
{
    /** Symbols in a slot */
    public static final int LENGTH = 280;
    /** Slot position of the symbol that identifies the slot type */
    public static final int TYPE = 5;
    /**
     * Symbols in the sync span, from the start of the slot: the fixed sync symbols, plus header symbols that the framer
     * decides to measure the levels over a longer span.
     */
    public static final int SYNC_SPAN = 18;
    /**
     * Slot positions of the fixed symbols within the sync span.  Symbol 11, which is the slot format, and symbols 14
     * onward are header data that changes, so they are left out.
     */
    static final int[] SYNC_POSITIONS = {0, 1, 2, 3, 4, 6, 7, 8, 9, 10, 12, 13};
    /** Level, 0 to 3, of each fixed sync symbol */
    static final int[] SYNC_LEVELS = {2, 2, 3, 1, 3, 0, 2, 2, 0, 3, 2, 3};
    /** The same for a slot in SOI mode.  Only the last two differ, and they have the same levels in the other order. */
    static final int[] SOI_SYNC_LEVELS = {2, 2, 3, 1, 3, 0, 2, 2, 0, 3, 3, 2};
    /** Sync levels to search for when the mode is a network, is SOI, or isn't known */
    static final int[][] NETWORK_SYNC = {SYNC_LEVELS};
    static final int[][] SOI_SYNC = {SOI_SYNC_LEVELS};
    static final int[][] ANY_SYNC = {SYNC_LEVELS, SOI_SYNC_LEVELS};
    /** Fixed symbols, and their levels, of a slot with the alternate sync, on a network and in SOI mode */
    private static final int[] ALTERNATE_SYNC_POSITIONS = {0, 1, 2, 4, 12, 13};
    private static final int[] ALTERNATE_SYNC_LEVELS = {0, 0, 1, 3, 2, 3};
    private static final int[] SOI_ALTERNATE_SYNC_LEVELS = {0, 0, 1, 3, 3, 2};
    /** First and last of the sync symbols that have an uplink echo */
    static final int ECHO_START = 6;
    private static final int ECHO_END = 10;
    /** Sync symbol that changes with the first echo symbol */
    private static final int ECHO_CHECK = 3;
    private static final Dibit[] DIBITS = {Dibit.D11_MINUS_3, Dibit.D10_MINUS_1, Dibit.D00_PLUS_1, Dibit.D01_PLUS_3};

    private Slot()
    {
    }

    /**
     * Converts a frequency level to the dibit for a bitstream recording.
     * @param level 0 to 3, from lowest to highest frequency
     * @return dibit
     */
    public static Dibit toDibit(int level)
    {
        return DIBITS[level];
    }

    /**
     * Converts a dibit from a bitstream recording to a frequency level.
     * @param dibit to convert
     * @return level 0 to 3, from lowest to highest frequency
     */
    public static int toLevel(Dibit dibit)
    {
        return switch(dibit)
        {
            case D11_MINUS_3 -> 0;
            case D10_MINUS_1 -> 1;
            case D00_PLUS_1 -> 2;
            case D01_PLUS_3 -> 3;
        };
    }

    /**
     * Counts the fixed sync symbols that don't match, for the nearest sync.
     * @param levels of the slot, or of a longer sequence
     * @param start of the slot in the levels
     * @param syncs to compare: NETWORK_SYNC, SOI_SYNC or ANY_SYNC
     * @return mismatched symbols, 0 to 12
     */
    static int countSyncErrors(int[] levels, int start, int[][] syncs)
    {
        int errors = SYNC_POSITIONS.length;

        for(int[] sync : syncs)
        {
            errors = Math.min(errors, countErrors(levels, start, SYNC_POSITIONS, sync));
        }

        return errors;
    }

    /**
     * Counts the fixed sync symbols that don't match, in a slot with the alternate sync.
     * @param levels of the slot
     * @param sceneOfIncident true in SOI mode
     * @return mismatched symbols, 0 to 6
     */
    static int countAlternateSyncErrors(int[] levels, boolean sceneOfIncident)
    {
        return countErrors(levels, 0, ALTERNATE_SYNC_POSITIONS,
            sceneOfIncident ? SOI_ALTERNATE_SYNC_LEVELS : ALTERNATE_SYNC_LEVELS);
    }

    private static int countErrors(int[] levels, int start, int[] positions, int[] expected)
    {
        int errors = 0;

        for(int x = 0; x < positions.length; x++)
        {
            if(levels[start + positions[x]] != expected[x])
            {
                errors++;
            }
        }

        return errors;
    }

    /**
     * Counts the sync symbols that don't match, in a slot with an uplink echo: the symbols without the echo, and the symbol
     * that changes with the echo.
     * @param levels of the slot
     * @param echo level of the first echo symbol, after error correction
     * @return mismatched symbols, 0 to 7
     */
    static int countEchoSyncErrors(int[] levels, int echo)
    {
        int errors = 0;

        for(int x = 0; x < SYNC_POSITIONS.length; x++)
        {
            int position = SYNC_POSITIONS[x];

            if(position < ECHO_START || position > ECHO_END)
            {
                int expected = position == ECHO_CHECK ? echo ^ 1 : SYNC_LEVELS[x];
                errors += levels[position] == expected ? 0 : 1;
            }
        }

        return errors;
    }
}
