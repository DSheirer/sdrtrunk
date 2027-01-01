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
 * The header is one systematic code word.  Data is in symbols 6 to 32, which include the fixed sync symbols, and parity
 * fills symbols 33 to 74 and 77 to 78.  Each level is Gray mapped, low bit first, and each group of three symbols is a
 * 6-bit unit of the code, least significant bit first.  The fields, as observed on the DART and Centerpoint Energy
 * systems, with l and h for the low and high Gray bits of a symbol:
 * <pre>
 *   symbols 5, 40, 41  slot type: A = -3, -3, +3 and B = +3, +3, -3.  The type is outside of the code.
 *   6-10               echo of a radio's uplink transmission, 10 bits, or the sync levels (see hasUplinkEcho).  This is
 *                      probably a random access ID.
 *   12, 13             2 3 on a network, and 3 2 in scene of incident mode (see isSceneOfIncident)
 *   symbol 11          activity flag, which is an inferred name: -1 when the packet that ends in the slot isn't voice,
 *                      and usually -3 when it is.  In a few voice slots it's +1 or +3, and the reason is unknown.
 *   14l                vocoder of the active call: 1 for AMBE+2 and 0 for the older vocoder
 *   15l                1 when this channel has announced the active call, or from the start of a call that has its
 *                      talker at this site (see isCallAnnounced)
 *   15h                1 when the active call is an emergency, which is inferred: it hasn't been observed in a call.
 *                      It has another, unknown meaning without a call: it was set in half of the DART idle slots in
 *                      October 2025.  In scene of incident mode it's set in every call.
 *   16-23              group of the active call, 16 bits.  Without a call: 1024 plus a number that identifies the site.
 *   24h, 25, 26        index of the channel that carries the active call, or 31 without a call
 *   28h, 29, 24l       number of the active call, or 0 without a call
 *   30-31              slot counter, 1 to 15, without the numbers of the channel's active calls (see getSuperframeSlot),
 *                      or the call number in an announcement
 *   32                 index of the channel that sends the header, or of the call's channel in an announcement
 * </pre>
 * Every channel of a site sends the site's active calls, so a header can be for a call on another channel.
 *
 * A channel also announces the calls on the other channels, with a header that has the call's channel and number in place
 * of its own index and the slot counter (see isCallAnnouncement).  It repeats that about every 10.3 seconds, on a timer
 * that is independent of the calls and of the other channels.  When a call ends, it sends such a header without a call.
 *
 * In scene of incident mode the headers alternate between the active call, always number 8, and no call.  The channel
 * indexes and the vocoder bit don't have these meanings, and a radio sends its own headers (see isRadio).
 *
 * The header is decoded with the Reed-Solomon code, for any content.  When that fails, it's decoded with a codebook that
 * was learned from DART recordings, which corrects more errors: a reference codeword plus the change that each changing
 * bit makes.  The decoder reads the data bits from the received symbols, then tries every correction of up to 3 data
 * symbols, to any level, for each slot type, and picks the codeword nearest to the received symbols.  Headers with other
 * content, such as the groups above 8191, aren't in the codebook.
 */
public final class Header
{
    /** First slot symbol of the header */
    public static final int START = 5;
    /** Header symbols, from START */
    public static final int LENGTH = 70;
    /** Smallest number of symbols that differ between two codewords of the same slot type */
    public static final int MINIMUM_SPACING = 23;
    /**
     * Largest distance, in frequency-level steps summed over the header symbols, accepted by the codebook.  Two codewords of
     * the same slot type differ by at least MINIMUM_SPACING steps, so up to this many are corrected unambiguously.
     */
    public static final int MAX_DISTANCE = (MINIMUM_SPACING - 1) / 2;
    /** Most data symbols corrected in the search for the nearest codeword */
    private static final int MAX_DATA_CORRECTIONS = 3;
    /** Counter digit of each level: levels -3, -1, +3, +1 count 0, 1, 2, 3. */
    private static final int[] COUNTER_DIGIT = {0, 1, 3, 2};
    private static final int TYPE = 5;
    /** First of the two marker symbols that also have the slot type */
    private static final int MARKER = 40;
    private static final int FORMAT = 11;
    /** Level of the format symbol in a slot that doesn't have voice */
    private static final int FORMAT_MAIN = 1;
    private static final int TIMESLOTS = 4;
    /** Symbols of the uplink echo, which have the sync levels without an echo */
    private static final int[] ECHO = {6, 7, 8, 9, 10};
    private static final int[] NO_ECHO = {0, 2, 2, 0, 3};
    private static final int VOCODER = 14;
    /** Header symbols that have the mode, and their levels in scene of incident mode */
    private static final int MODE = 12;
    private static final int[] SOI_MODE = {3, 2};
    private static final int ANNOUNCED = 15;
    private static final int EMERGENCY = 15;
    private static final int COUNTER_HIGH = 31;
    private static final int COUNTER_LOW = 30;
    /**
     * Header bits of the call number, call channel, group and own channel, most significant first, as 2 x symbol + 0 for
     * the low Gray bit or 1 for the high Gray bit
     */
    private static final int[] FIELD_BITS = {48, 59, 58, 57, 53, 52, 51, 50, 49, 35, 34, 33, 32, 41, 40, 39, 38, 37, 36, 47,
        46, 45, 44, 43, 42, 65, 64};
    /** Mask of each of the bits */
    private static final int[] FIELD_MASK = {0, 1, 0, 1, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0, 0, 1, 1, 1, 1, 1, 1, 0, 1, 0, 1, 0, 1};
    private static final IntField CALL_NUMBER = IntField.length4(0);
    private static final IntField CALL_CHANNEL = IntField.range(4, 8);
    private static final IntField CALL_GROUP = IntField.range(9, 24);
    private static final IntField CHANNEL = IntField.range(25, 26);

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
    private final boolean mValid;
    private final boolean mAlternateSync;
    private CorrectedBinaryMessage mFields;

    private Header(int[] codeword, int distance, boolean valid, boolean alternateSync)
    {
        mCodeword = codeword;
        mDistance = distance;
        mValid = valid;
        mAlternateSync = alternateSync;
    }

    /**
     * Decodes the header of a slot.
     * @param levels of the 280 slot symbols, 0 to 3
     * @return nearest header, valid or not
     */
    public static Header decode(int[] levels)
    {
        PacketCode.Header corrected = PacketCode.decodeHeader(levels);
        return corrected.valid() ? create(levels, corrected) : decodeCodebook(levels);
    }

    /**
     * Creates a header from the corrected code word, which doesn't include the three slot type symbols.
     * @param levels received
     * @param header with the corrected levels of symbols 6 to 39, 42 to 74, and 77 to 78
     */
    private static Header create(int[] levels, PacketCode.Header header)
    {
        int[] corrected = header.levels();
        int[] codeword = new int[LENGTH];
        System.arraycopy(corrected, 0, codeword, TYPE + 1 - START, MARKER - TYPE - 1);
        System.arraycopy(corrected, MARKER - TYPE - 1, codeword, MARKER + 2 - START, START + LENGTH - MARKER - 2);
        //The distance to type A, of 9, is more than half for type B
        int distance = levels[TYPE] + levels[MARKER] + 3 - levels[MARKER + 1];
        int type = 2 * distance > 9 ? 3 : 0;
        codeword[TYPE - START] = type;
        codeword[MARKER - START] = type;
        codeword[MARKER + 1 - START] = 3 - type;
        return new Header(codeword, distance(levels, codeword, new int[0], Integer.MAX_VALUE), true,
            header.alternateSync());
    }

    /** Decodes the header with the codebook. */
    private static Header decodeCodebook(int[] levels)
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

        return new Header(best, bestDistance, bestDistance <= MAX_DISTANCE, false);
    }

    /**
     * Indicates scene of incident (SOI) mode, where a vehicle repeats for the radios around it on one channel with two
     * timeslots, instead of a network site.  Every slot has it, with and without a call.
     */
    public boolean isSceneOfIncident()
    {
        return isValid() && getLevel(MODE) == SOI_MODE[0] && getLevel(MODE + 1) == SOI_MODE[1];
    }

    /** Indicates that the slot starts with the alternate sync (see Slot). */
    public boolean hasAlternateSync()
    {
        return mAlternateSync;
    }

    /**
     * Indicates that a radio sent the slot in scene of incident mode, instead of the vehicle.  This is inferred from
     * the alternate sync, which every slot of some calls has.  The value in getUplinkEcho() is then the radio's own
     * value for its transmission.
     */
    public boolean isRadio()
    {
        return mAlternateSync && isSceneOfIncident();
    }

    /** Indicates the header was decoded. */
    public boolean isValid()
    {
        return mValid;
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

    /**
     * Indicates that the packet that ends in this slot is voice, even when the packet itself can't be corrected.  This
     * matched all but 4 of about 28,400 voice packets, and all of the call header and data link packets.
     */
    public boolean isVoice()
    {
        return getLevel(FORMAT) != FORMAT_MAIN;
    }

    /**
     * Slot counter: steps 1 to 15 from slot to slot, then starts again at 1.  It skips the number of each call that is
     * active on the channel that sends the header, but not of the calls on the site's other channels (see
     * getSkippedCallNumbers), because the same field has the call number in an announcement of the call (see
     * isCallAnnouncement).  Symbol 31 is the high base-4 digit and symbol 30 the low digit, with levels -3, -1, +3, +1
     * counting 0, 1, 2, 3.
     * @return 1 to 15
     */
    public int getSuperframeSlot()
    {
        return 4 * COUNTER_DIGIT[getLevel(COUNTER_HIGH)] + COUNTER_DIGIT[getLevel(COUNTER_LOW)];
    }

    /**
     * Numbers of calls that are active on this channel, from the values that the slot counter skipped.  They don't depend
     * on the header's call number, which can be for another call.  A call's number is only skipped when the counter gets to
     * it, about once every 14 slots, so no skipped value doesn't mean that there isn't a call.
     * @param previous header, which must be from the slot directly before this one
     * @return numbers, 1 to 15, or an empty list if nothing was skipped, either header isn't valid or doesn't have the
     * slot counter of this channel, or more values were skipped than the channel has timeslots, which means that slots are
     * missing
     */
    public java.util.List<Integer> getSkippedCallNumbers(Header previous)
    {
        if(previous == null || !previous.isValid() || !isValid() || previous.getChannel() != getChannel() ||
            isCallAnnouncement() || previous.isCallAnnouncement())
        {
            return java.util.List.of();
        }

        java.util.List<Integer> skipped = new java.util.ArrayList<>();
        int expected = previous.getSuperframeSlot() % 15 + 1;

        while(expected != getSuperframeSlot() && skipped.size() <= TIMESLOTS)
        {
            skipped.add(expected);
            expected = expected % 15 + 1;
        }

        return skipped.size() > TIMESLOTS ? java.util.List.of() : skipped;
    }

    /** Call number, call channel, group and own channel, with the field mask removed. */
    private CorrectedBinaryMessage getFields()
    {
        if(mFields == null)
        {
            CorrectedBinaryMessage fields = new CorrectedBinaryMessage(FIELD_BITS.length);

            for(int x = 0; x < FIELD_BITS.length; x++)
            {
                int level = getLevel(FIELD_BITS[x] / 2);
                int bit = FIELD_BITS[x] % 2 == 0 ? (level ^ level >>> 1) & 1 : level >>> 1;

                if((bit ^ FIELD_MASK[x]) == 1)
                {
                    fields.set(x);
                }
            }

            mFields = fields;
        }

        return mFields;
    }

    /**
     * Number of an active call at the site.  The call can be in this timeslot, in the other timeslot with the same slot
     * type, or on another channel (see getCallChannel).
     * @return 1 to 15, the same number as in the call's voice packets, or 0 without a call
     */
    public int getCallNumber()
    {
        return getFields().getInt(CALL_NUMBER);
    }

    /**
     * Indicates that this channel announces a call on another of the site's channels.  The header has the call's channel
     * in getChannel(), and the call number in place of the slot counter.  A channel's own slot counter never has the
     * number of a call that is active on the channel.  This matched all but 4 of 1087 announcements, and none of the
     * 100,170 headers for a call on the sending channel, on Centerpoint Energy.
     */
    public boolean isCallAnnouncement()
    {
        return isValid() && getCallNumber() > 0 && getCallChannel() == getChannel() &&
            getSuperframeSlot() == getCallNumber();
    }

    /**
     * Indicates that this channel has announced the active call.  It's set in the call's first announcement, and stays set
     * until the call ends.  When the radio that talks is at this site, it's set from the start of the call, on all of the
     * site's channels (see LocalTalkerDetector).  Only meaningful when there is a call number.
     */
    public boolean isCallAnnounced()
    {
        return getLowBit(ANNOUNCED) == 1;
    }

    /**
     * Indicates that the site receives a radio's transmission, and echoes a value for it in this slot.  A call with a
     * talker at this site has the same value in every fourth slot, until the radio stops transmitting, and symbol 10 is
     * +3.  Each transmission has a new value.  Other echoes have any level in symbol 10, usually in four slots that are
     * two slots apart, and are probably for data.  A value that matches the sync isn't detected, and the codebook always
     * has the sync levels.
     */
    public boolean hasUplinkEcho()
    {
        for(int x = 0; x < ECHO.length; x++)
        {
            if(getLevel(ECHO[x]) != NO_ECHO[x])
            {
                return isValid() && !isRadio();
            }
        }

        return false;
    }

    /**
     * Value that the site echoes for a radio's transmission.  It looks random, and doesn't identify the radio.  It's
     * probably a random access ID, which a radio compares with the value that it sent, to find out if the site receives
     * it.  Only meaningful with hasUplinkEcho() or isRadio().
     * @return 0 to 1023
     */
    public int getUplinkEcho()
    {
        int value = 0;

        for(int x = 0; x < ECHO.length; x++)
        {
            int level = getLevel(ECHO[x]);
            value |= (level ^ level >>> 1) << 2 * x;
        }

        return value;
    }

    /**
     * Indicates that the active call is an emergency.  The meaning is inferred, and it hasn't been observed in
     * recordings.  Always false without a call, because idle slots can have the bit set, and in scene of incident mode,
     * where every call has it set.
     */
    public boolean isEmergency()
    {
        return isValid() && !isSceneOfIncident() && getCallNumber() > 0 && getHighBit(EMERGENCY) == 1;
    }

    /** High Gray bit of a header symbol */
    private int getHighBit(int symbol)
    {
        return getLevel(symbol) >>> 1;
    }

    /** Low Gray bit of a header symbol */
    private int getLowBit(int symbol)
    {
        int level = getLevel(symbol);
        return (level ^ level >>> 1) & 1;
    }

    /**
     * Indicates that the header is for a call on the channel that sends it.  Calls on two of a site's channels can have the
     * same number at the same time.
     * @param callNumber of the call, from its voice packets
     */
    public boolean isForCall(int callNumber)
    {
        return isValid() && callNumber > 0 && getCallNumber() == callNumber && getCallChannel() == getChannel() &&
            !isCallAnnouncement();
    }

    /**
     * Indicates that the active call uses the AMBE+2 vocoder, instead of the older vocoder.  Only meaningful when there is
     * a call number, and not in scene of incident mode.
     */
    public boolean isAmbePlus2()
    {
        return getLowBit(VOCODER) == 1;
    }

    /**
     * Index at the site, from 1, of the channel that carries the active call, as in the site broadcast (see
     * SiteInformation).  Only meaningful when there is a call number.  Indexes 1 to 3 have been observed.
     */
    public int getCallChannel()
    {
        return getFields().getInt(CALL_CHANNEL);
    }

    /**
     * Group of the active call.  Only meaningful when there is a call number.  This is a talkgroup, or a talkgroup set (see
     * TalkgroupSetBroadcast).
     */
    public int getGroup()
    {
        return getFields().getInt(CALL_GROUP);
    }

    /**
     * Index at the site, from 1, of the channel that sends the header, or of the call's channel when the header announces
     * a call on another channel or its end (see isCallAnnouncement and OpenSkyMessage.getEndedCallNumber).
     */
    public int getChannel()
    {
        return getFields().getInt(CHANNEL);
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
