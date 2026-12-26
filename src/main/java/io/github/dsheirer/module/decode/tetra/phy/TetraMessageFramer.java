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

package io.github.dsheirer.module.decode.tetra.phy;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.coding.TetraBlockCode;
import io.github.dsheirer.module.decode.tetra.coding.TetraConvolutionalCode;
import io.github.dsheirer.module.decode.tetra.coding.TetraInterleaver;
import io.github.dsheirer.module.decode.tetra.coding.TetraReedMuller;
import io.github.dsheirer.module.decode.tetra.coding.TetraScrambler;
import java.util.Arrays;

/**
 * Splits demodulated bursts into their logical channel blocks, removes the channel coding (scrambling, interleaving,
 * convolutional and block codes) and tracks the TDMA timeslot, frame and multiframe counters.
 *
 * The scrambling code and counters are taken from the Broadcast Synchronization Channel.  In TMO, the Access Assignment
 * Channel that is present in every downlink slot indicates which slots carry traffic.  For DMO, the scrambling code
 * and traffic state are supplied by the message processor from the DM synchronization and signalling PDUs.
 */
public class TetraMessageFramer implements ITetraBurstListener
{
    //Burst bit positions (0-based, end exclusive)
    private static final int BLOCK_1_START = 14;
    private static final int BLOCK_1_END = 230;
    private static final int SYNC_BLOCK_START = 94;
    private static final int SYNC_BLOCK_END = 214;
    //TMO broadcast block positions for the normal and synchronization bursts
    private static final int NORMAL_BROADCAST_1_START = 230;
    private static final int NORMAL_BROADCAST_2_START = 266;
    private static final int SYNC_BROADCAST_START = 252;
    private static final int TMO_BLOCK_2_START = 282;
    private static final int DMO_BLOCK_2_START = 252;
    private static final int HALF_BLOCK_LENGTH = 216;
    //SYNC PDU (BSCH) fields used to configure the framer
    private static final IntField SYNC_COLOUR_CODE = IntField.length6(4);
    private static final IntField SYNC_TIMESLOT = IntField.length2(10);
    private static final IntField SYNC_FRAME = IntField.length5(12);
    private static final IntField SYNC_MULTIFRAME = IntField.length6(17);
    private static final IntField SYNC_MCC = IntField.length10(31);
    private static final IntField SYNC_MNC = IntField.length14(41);
    //Maximum Reed-Muller bit errors for the access assignment to confirm that synchronization is still good
    private static final int MAX_CONFIRMATION_BIT_ERRORS = 1;
    //Access assignment errors at or above this level are not trusted: noise decodes with three or more bit errors
    private static final int MAX_ACCESS_ASSIGN_BIT_ERRORS = 3;

    private ITetraBlockListener mBlockListener;
    private TetraMode mMode = TetraMode.TMO;
    private boolean mScramblingCodeKnown;
    private int mScramblingCode;
    private boolean[] mScramblingSequence = new boolean[432];
    private final boolean[] mZeroSequence = TetraScrambler.sequence(0, 432);
    private int mTimeslot = 1;
    private int mFrame = 1;
    private int mMultiframe = 1;
    private long mTimestamp;
    //Traffic state for DM channels A and B, used for DMO where there is no access assignment channel
    private final boolean[] mDirectModeTraffic = new boolean[2];

    public void setListener(ITetraBlockListener listener)
    {
        mBlockListener = listener;
    }

    public void setMode(TetraMode mode)
    {
        mMode = mode;
        reset();
    }

    public TetraMode getMode()
    {
        return mMode;
    }

    public void reset()
    {
        mScramblingCodeKnown = false;
        Arrays.fill(mDirectModeTraffic, false);
    }

    /**
     * Sets the scrambling code used for all channels other than the synchronization channels
     * @param code 30-bit (extended or DM) colour code
     */
    public void setScramblingCode(int code)
    {
        if(!mScramblingCodeKnown || code != mScramblingCode)
        {
            mScramblingCode = code;
            mScramblingSequence = TetraScrambler.sequence(code, 432);
            mScramblingCodeKnown = true;
        }
    }

    /**
     * Sets the traffic state for a DM channel
     * @param channel 1 for DM channel A, 2 for DM channel B
     */
    public void setDirectModeTraffic(int channel, boolean traffic)
    {
        mDirectModeTraffic[(channel - 1) & 1] = traffic;
    }

    /**
     * Sets the DMO slot and frame counters from the DM synchronization PDU.  The counters are kept in channel A
     * numbering: a call on DM channel A uses timeslots 1 and 3, and channel B uses the other two timeslots, which its
     * DM-MSs number 1 and 3 (EN 300 396-3 clauses 4.2 and 8.4.1.3), so channel B slot N is channel A slot N + 1.
     * @param timeslot slot number from the PDU
     * @param frame frame number from the PDU
     * @param channelB true when the PDU is from a call on DM channel B
     */
    public void setCounters(int timeslot, int frame, boolean channelB)
    {
        mTimeslot = channelB ? timeslot % 4 + 1 : timeslot;
        mFrame = frame;
    }

    /**
     * DM channel of a timeslot in channel A numbering: 1 (channel A) for timeslots 1 and 3, otherwise 2 (channel B)
     */
    public static int directModeChannel(int timeslot)
    {
        return (timeslot & 1) == 1 ? 1 : 2;
    }

    @Override
    public boolean receive(TetraBurst burst)
    {
        mTimestamp = burst.timestamp();
        advance(burst.slotsSinceLast());
        return mMode == TetraMode.TMO ? processTrunked(burst) : processDirect(burst);
    }

    @Override
    public void syncLost(int bitsProcessed)
    {
        Arrays.fill(mDirectModeTraffic, false);

        if(mBlockListener != null)
        {
            mBlockListener.syncLost(bitsProcessed, mTimestamp);
        }
    }

    private void advance(int slots)
    {
        for(int x = 0; x < slots; x++)
        {
            if(++mTimeslot > 4)
            {
                mTimeslot = 1;

                if(++mFrame > 18)
                {
                    mFrame = 1;

                    if(++mMultiframe > 60)
                    {
                        mMultiframe = 1;
                    }
                }
            }
        }
    }

    private boolean processTrunked(TetraBurst burst)
    {
        float[] softBits = burst.softBits();

        if(burst.type() == TetraTrainingSequence.SYNCHRONIZATION)
        {
            boolean[] sync = decode(Arrays.copyOfRange(softBits, SYNC_BLOCK_START, SYNC_BLOCK_END), 11, 60,
                mZeroSequence);

            if(sync != null)
            {
                CorrectedBinaryMessage message = message(sync, 60);
                mTimeslot = message.getInt(SYNC_TIMESLOT) + 1;
                mFrame = message.getInt(SYNC_FRAME);
                mMultiframe = message.getInt(SYNC_MULTIFRAME);
                setScramblingCode(TetraScrambler.extendedColourCode(message.getInt(SYNC_MCC),
                    message.getInt(SYNC_MNC), message.getInt(SYNC_COLOUR_CODE)));
                dispatch(TetraLogicalChannel.BSCH, message, 0);
            }

            if(!mScramblingCodeKnown)
            {
                return false;
            }

            float[] broadcast = Arrays.copyOfRange(softBits, SYNC_BROADCAST_START, SYNC_BROADCAST_START + 30);
            boolean confirmed = processAccessAssign(broadcast) <= MAX_CONFIRMATION_BIT_ERRORS;
            boolean block2 = processControlHalfSlot(softBits, TMO_BLOCK_2_START, TetraLogicalChannel.SCH_HD, 2);
            return sync != null || block2 || confirmed;
        }

        if(!mScramblingCodeKnown)
        {
            return false;
        }

        float[] broadcast = new float[30];
        System.arraycopy(softBits, NORMAL_BROADCAST_1_START, broadcast, 0, 14);
        System.arraycopy(softBits, NORMAL_BROADCAST_2_START, broadcast, 14, 16);
        TetraReedMuller.Result access = accessAssign(broadcast);
        boolean traffic = isTrafficSlot(access);

        if(access.bitErrors() < MAX_ACCESS_ASSIGN_BIT_ERRORS)
        {
            dispatch(TetraLogicalChannel.AACH, message(access.message(), 14), 0);
        }

        boolean confirmed = access.bitErrors() <= MAX_CONFIRMATION_BIT_ERRORS;

        if(burst.type() == TetraTrainingSequence.NORMAL_1)
        {
            float[] block = fullSlot(softBits, TMO_BLOCK_2_START);

            if(traffic)
            {
                dispatchTraffic(TetraLogicalChannel.TCH, block, 0);
                return confirmed;
            }

            boolean[] decoded = decode(block, 103, 268, mScramblingSequence);

            if(decoded != null)
            {
                dispatch(TetraLogicalChannel.SCH_F, message(decoded, 268), 0);
                return true;
            }

            blockFailed(TetraLogicalChannel.SCH_F);
            return confirmed;
        }

        TetraLogicalChannel channel = traffic ? TetraLogicalChannel.STCH : TetraLogicalChannel.SCH_HD;
        boolean block1 = processControlHalfSlot(softBits, BLOCK_1_START, channel, 1);
        boolean block2 = processControlHalfSlot(softBits, TMO_BLOCK_2_START, channel, 2);

        if(traffic && !block2)
        {
            //Only the first half slot was stolen: the second half carries traffic
            dispatchTraffic(TetraLogicalChannel.TCH,
                Arrays.copyOfRange(softBits, TMO_BLOCK_2_START, TMO_BLOCK_2_START + HALF_BLOCK_LENGTH), 2);
        }

        return block1 || block2 || confirmed;
    }

    private boolean processDirect(TetraBurst burst)
    {
        float[] softBits = burst.softBits();

        if(burst.type() == TetraTrainingSequence.SYNCHRONIZATION)
        {
            boolean[] sync = decode(Arrays.copyOfRange(softBits, SYNC_BLOCK_START, SYNC_BLOCK_END), 11, 60,
                mZeroSequence);

            if(sync != null)
            {
                dispatch(TetraLogicalChannel.DM_SCH_S, message(sync, 60), 1);
            }

            //SCH/H in the synchronization burst is scrambled with a zero colour code
            boolean[] half = decode(Arrays.copyOfRange(softBits, DMO_BLOCK_2_START,
                DMO_BLOCK_2_START + HALF_BLOCK_LENGTH), 101, 124, mZeroSequence);

            if(half != null)
            {
                dispatch(TetraLogicalChannel.DM_SCH_H, message(half, 124), 2);
            }

            return sync != null || half != null;
        }

        if(!mScramblingCodeKnown)
        {
            return false;
        }

        //Traffic is only sent in slot 1 of frames 1 to 17 of the DM channel (EN 300 396-3 clause 4.3.1), which is
        //timeslot 1 for channel A and timeslot 2 for channel B
        boolean traffic = (mTimeslot == 1 || mTimeslot == 2) && mDirectModeTraffic[directModeChannel(mTimeslot) - 1] &&
            mFrame != 18;

        if(burst.type() == TetraTrainingSequence.NORMAL_1)
        {
            float[] block = fullSlot(softBits, DMO_BLOCK_2_START);
            boolean[] decoded = decode(block.clone(), 103, 268, mScramblingSequence);

            if(decoded != null)
            {
                dispatch(TetraLogicalChannel.DM_SCH_F, message(decoded, 268), 0);
                return true;
            }

            if(traffic)
            {
                dispatchTraffic(TetraLogicalChannel.DM_TCH, block, 0);
            }

            return traffic;
        }

        boolean block1 = processHalfSlot(softBits, BLOCK_1_START, TetraLogicalChannel.DM_STCH, 1);
        boolean block2 = processHalfSlot(softBits, DMO_BLOCK_2_START, TetraLogicalChannel.DM_STCH, 2);

        if(traffic && !block2)
        {
            dispatchTraffic(TetraLogicalChannel.DM_TCH,
                Arrays.copyOfRange(softBits, DMO_BLOCK_2_START, DMO_BLOCK_2_START + HALF_BLOCK_LENGTH), 2);
        }

        return block1 || block2;
    }

    private static float[] fullSlot(float[] softBits, int block2Start)
    {
        float[] block = new float[HALF_BLOCK_LENGTH * 2];
        System.arraycopy(softBits, BLOCK_1_START, block, 0, BLOCK_1_END - BLOCK_1_START);
        System.arraycopy(softBits, block2Start, block, HALF_BLOCK_LENGTH, HALF_BLOCK_LENGTH);
        return block;
    }

    private boolean processHalfSlot(float[] softBits, int start, TetraLogicalChannel channel, int blockNumber)
    {
        boolean[] decoded = decode(Arrays.copyOfRange(softBits, start, start + HALF_BLOCK_LENGTH), 101, 124,
            mScramblingSequence);

        if(decoded != null)
        {
            dispatch(channel, message(decoded, 124), blockNumber);
            return true;
        }

        return false;
    }

    /**
     * Processes a downlink half slot block and reports an SCH/HD block that fails to decode.  A failed STCH block
     * isn't reported: fragments on the STCH are reassembled under different rules (EN 300 392-2 clause 23.4.3.1.7).
     */
    private boolean processControlHalfSlot(float[] softBits, int start, TetraLogicalChannel channel, int blockNumber)
    {
        boolean decoded = processHalfSlot(softBits, start, channel, blockNumber);

        if(!decoded && channel == TetraLogicalChannel.SCH_HD)
        {
            blockFailed(channel);
        }

        return decoded;
    }

    /**
     * Reports a downlink SCH block that failed to decode.  The MS discards a partially reconstructed TM-SDU when it
     * fails to decode an SCH MAC block on the control channel (EN 300 392-2 clause 23.4.3.1.1 criterion ii).
     */
    private void blockFailed(TetraLogicalChannel channel)
    {
        if(mBlockListener != null)
        {
            mBlockListener.blockFailed(channel, mTimeslot, mTimestamp);
        }
    }

    private TetraReedMuller.Result accessAssign(float[] broadcast)
    {
        TetraScrambler.descramble(broadcast, mScramblingSequence);
        return TetraReedMuller.decode(broadcast);
    }

    private int processAccessAssign(float[] broadcast)
    {
        TetraReedMuller.Result access = accessAssign(broadcast);

        if(access.bitErrors() < MAX_ACCESS_ASSIGN_BIT_ERRORS)
        {
            dispatch(TetraLogicalChannel.AACH, message(access.message(), 14), 0);
        }

        return access.bitErrors();
    }

    /**
     * Indicates if the access assignment marks the slot as a downlink traffic slot (EN 300 392-2 clause 21.4.7.2):
     * frames 1 to 17 with a header other than common control and a downlink usage marker of 4 or greater.
     */
    private boolean isTrafficSlot(TetraReedMuller.Result access)
    {
        if(mFrame >= 18 || access.bitErrors() >= MAX_ACCESS_ASSIGN_BIT_ERRORS)
        {
            return false;
        }

        int header = (access.message() >> 12) & 0x3;
        int field1 = (access.message() >> 6) & 0x3F;
        return header != 0 && field1 >= 4;
    }

    /**
     * Descrambles, deinterleaves, convolutional decodes and block code checks a block
     * @return type-1 bits, or null if the block code check fails
     */
    private static boolean[] decode(float[] softBits, int interleaver, int length, boolean[] scramblingSequence)
    {
        TetraScrambler.descramble(softBits, scramblingSequence);
        boolean[] bits = TetraConvolutionalCode.decode(TetraInterleaver.deinterleave(softBits, interleaver));

        if(TetraBlockCode.check(bits, length))
        {
            return Arrays.copyOf(bits, length);
        }

        return null;
    }

    private static CorrectedBinaryMessage message(boolean[] bits, int length)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(length);

        for(int x = 0; x < length; x++)
        {
            if(bits[x])
            {
                message.set(x);
            }
        }

        return message;
    }

    private static CorrectedBinaryMessage message(int value, int width)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(width);

        for(int x = 0; x < width; x++)
        {
            if(((value >> (width - 1 - x)) & 1) == 1)
            {
                message.set(x);
            }
        }

        return message;
    }

    private void dispatchTraffic(TetraLogicalChannel channel, float[] softBits, int blockNumber)
    {
        //A half slot speech block (blockNumber 2) is scrambled from the start of the sequence, like a half slot channel
        TetraScrambler.descramble(softBits, mScramblingSequence);
        boolean[] bits = new boolean[softBits.length];

        for(int x = 0; x < bits.length; x++)
        {
            bits[x] = softBits[x] > 0;
        }

        dispatch(channel, message(bits, bits.length), blockNumber, softBits);
    }

    private void dispatch(TetraLogicalChannel channel, CorrectedBinaryMessage bits, int blockNumber)
    {
        dispatch(channel, bits, blockNumber, null);
    }

    private void dispatch(TetraLogicalChannel channel, CorrectedBinaryMessage bits, int blockNumber, float[] softBits)
    {
        if(mBlockListener != null)
        {
            //A DMO block is reported for its DM channel: 1 for channel A, 2 for channel B
            int timeslot = mMode == TetraMode.DMO ? directModeChannel(mTimeslot) : mTimeslot;
            mBlockListener.receive(new TetraBlock(channel, bits, blockNumber, timeslot, mFrame, mMultiframe,
                mTimestamp, softBits));
        }
    }
}
