package io.github.dsheirer.module.decode.opensky;

import io.github.dsheirer.edac.BerlekempMassey;

/**
 * Experimental Dallas OpenSky packet code. Inputs are 280 raw frequency levels
 * (0 = lowest, 3 = highest) in two consecutive slots. Reset pairing on sync loss.
 * This protects only the 188 selected symbols. Check headers separately.
 * Alternate packets use 292 systematic bits and 84 checks. The header uses the last 54
 * systematic bits with its own offset. Both are shortened RS(63,49) over GF(64).
 * In high-degree-first order the generator roots are alpha^49 through alpha^62.
 * Using the first transmitted symbol as coefficient zero gives roots alpha^1 through alpha^14.
 * Main packets use the nested RS(63,45) code with roots 1 through 18 in decoder order.
 * This leaves 268 systematic bits and corrects nine symbol errors instead of seven.
 * Larger errors can cause miscorrections.
 */
public final class PacketCode
{
    private PacketCode() {}

    /** Packed MSB first, Use informationBits() for the systematic length. -1 means uncorrected. */
    public record Result(byte[] packed, int corrections)
    {
        /** Determines format by code membership independently of the slot header. */
        public int informationBits()
        {
            if(!valid())
            {
                return 0;
            }
            return isCodeword(MAIN, unpack(packed, MAIN_OFFSET, 0)) ? 268 : 292;
        }

        public boolean valid() { return corrections >= 0; }

        /** Indicates a corrected alternate packet, which carries voice. */
        public boolean isAlternate() { return informationBits() == 292; }
    }

    // x^6 + x^5 + 1, coefficients in ascending order.
    private static final BerlekempMassey RS = new BerlekempMassey(6, 63, 49, new int[]{1,0,0,0,0,1,1});
    private static final BerlekempMassey MAIN = new BerlekempMassey(6, 63, 45, new int[]{1,0,0,0,0,1,1});
    private static final int[] MAIN_OFFSET = {16,47,54,37,36,25,29,22,45,46,33,43,3,22,15,42,53,49};
    // Frequency level to two field bits and vice versa (self-inverse).
    private static final int[] MAP = {0,1,3,2};
    private static final int[] OFFSET = {15,59,34,16,0,49,25,2,56,18,63,45,0,14};
    //Header code symbol with slot symbols 0 to 2.  Every bit changes with the alternate sync, 0 0 1 instead of 2 2 3.
    private static final int SYNC_SYMBOL = 39;
    private static final int ALTERNATE_SYNC = 63;
    private static final int[] HEADER_OFFSET = {16,23,17,29,28,56,55,52,56,61,42,51,38,44};

    private static int append(byte[] packed, int pos, int[] slot, int first, int end)
    {
        for(int i = first; i < end; i++, pos++)
        {
            if((slot[i] & ~3) != 0) throw new IllegalArgumentException("Expected levels 0..3");
            packed[pos / 4] |= (byte)(slot[i] << (6 - 2 * (pos % 4)));
        }
        return pos;
    }

    public static Result decode(int[] previous, int[] current)
    {
        if(previous.length != 280 || current.length != 280) throw new IllegalArgumentException("Slot length");
        byte[] word = new byte[47];
        int n = append(word, 0, previous, 183, 185);
        n = append(word, n, previous, 186, 215);
        n = append(word, n, previous, 217, 249);
        n = append(word, n, previous, 251, 280);
        n = append(word, n, current, 79, 110);
        n = append(word, n, current, 113, 145);
        append(word, n, current, 147, 180);
        return correct(word);
    }

    /**
     * Corrected 27 systematic levels and 42 check levels. Slot type is separate.
     * @param alternateSync true if the slot has the alternate sync (see Slot)
     */
    public record Header(int[] levels, int corrections, boolean alternateSync)
    {
        public boolean valid() { return corrections >= 0; }
    }

    /**
     * The header uses the last 54 input bits, with a different affine offset.  The offset includes the sync symbols
     * that precede the header, so a slot with the alternate sync has another offset.
     */
    public static Header decodeHeader(int[] slot)
    {
        if(slot.length != 280) throw new IllegalArgumentException("Slot length");
        byte[] word = new byte[47];
        int n = append(word, 119, slot, 6, 40);
        n = append(word, n, slot, 42, 75);
        append(word, n, slot, 77, 79);
        Result result = correctWord(word, RS, HEADER_OFFSET, 119, 0);
        boolean alternateSync = false;

        if(!result.valid())
        {
            //Symbol 3 is the same value, which a radio doesn't repeat in symbol 6.  Try the usual sync first, since a
            //slot with many errors can also match the alternate sync.
            word[119 / 4] = (byte)(word[119 / 4] & ~3 | (slot[3] ^ 1));
            Result retry = correctWord(word, RS, HEADER_OFFSET, 119, 0);

            if(!retry.valid())
            {
                retry = correctWord(word, RS, HEADER_OFFSET, 119, ALTERNATE_SYNC);
                alternateSync = retry.valid();
            }

            if(retry.valid())
            {
                result = retry;
            }
        }

        int[] levels = new int[69];
        for(int i = 119; i < 188; i++)
        {
            levels[i - 119] = (result.packed()[i / 4] >>> (6 - 2 * (i % 4))) & 3;
        }
        return new Header(levels, result.corrections(), alternateSync);
    }

    /** Decodes a complete packet. The correction count is in raw bits, as for the header. */
    public static Result correct(byte[] received)
    {
        if(received.length != 47) throw new IllegalArgumentException("Expected 47 bytes");
        // Both formats satisfy the 14 checks. Try 18 checks for recovery beyond seven errors.
        Result result = correctWord(received, RS, OFFSET, 0, 0);
        return result.valid() ? result : correctWord(received, MAIN, MAIN_OFFSET, 0, 0);
    }

    // Symbol zero contains only two levels. All remaining symbols hold three, low pair first.
    private static int pairIndex(int level)
    {
        return level < 2 ? level : level + 1;
    }

    private static int[] unpack(byte[] received, int[] offset, int firstLevel)
    {
        int[] input = new int[63];
        for(int i = firstLevel; i < 188; i++)
        {
            int level = (received[i / 4] >>> (6 - 2 * (i % 4))) & 3;
            int index = pairIndex(i);
            input[index / 3] |= MAP[level] << (2 * (index % 3));
        }
        for(int i = 0; i < offset.length; i++)
        {
            input[63 - offset.length + i] ^= offset[i];
        }

        return input;
    }

    private static boolean isCodeword(BerlekempMassey decoder, int[] input)
    {
        int[] output = new int[63];
        return !decoder.decode(input, output) && java.util.Arrays.equals(input, output);
    }

    /** @param sync value of the code symbol with the sync, which isn't in the received levels */
    private static Result correctWord(byte[] received, BerlekempMassey decoder, int[] offset, int firstLevel, int sync)
    {
        int[] input = unpack(received, offset, firstLevel);
        input[SYNC_SYMBOL] ^= sync;
        int[] output = new int[63];
        if(decoder.decode(input, output) || output[0] >= 16)
        {
            return new Result(received.clone(), -1);
        }

        // The shortened header has forty implicit zero symbols. Reject changes to any of them.
        int changed = 0;
        for(int i = 0; i < 63; i++)
        {
            if(input[i] == output[i])
            {
                continue;
            }
            changed++;
            if(i < pairIndex(firstLevel) / 3 || changed > offset.length / 2)
            {
                return new Result(received.clone(), -1);
            }
        }

        if(changed > 0 && !isCodeword(decoder, output))
        {
            return new Result(received.clone(), -1);
        }

        byte[] word = received.clone();
        int bits = 0;
        for(int i = firstLevel; i < 188; i++)
        {
            int index = pairIndex(i);
            int delta = input[index / 3] ^ output[index / 3];
            int flip = MAP[(delta >>> (2 * (index % 3))) & 3];
            bits += Integer.bitCount(flip);
            word[i / 4] ^= (byte)(flip << (6 - 2 * (i % 4)));
        }
        return new Result(word, bits);
    }
}
