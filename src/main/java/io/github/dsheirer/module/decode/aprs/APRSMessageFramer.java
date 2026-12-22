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

package io.github.dsheirer.module.decode.aprs;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.aprs.message.APRSMessageFactory;
import io.github.dsheirer.module.decode.aprs.sync.APRSSoftSyncDetector;
import io.github.dsheirer.module.decode.aprs.sync.APRSSoftSyncDetectorFactory;
import io.github.dsheirer.sample.Listener;
import java.util.function.LongSupplier;

/**
 * AX.25 (HDLC) message framer for APRS.  NRZI decodes the symbols, detects the frame flags with soft sync detection,
 * removes the stuffed bits, checks the frame check sequence (FCS) and creates a message for each frame.
 *
 * The sync threshold accepts a flag with a bit error, or with weak bits.  Bit stuffing only guarantees that the frame
 * content differs from a flag by a single bit, so frame content is also detected as a flag at this threshold.  A
 * detection is therefore only a candidate for the start and the end of a frame: the framer retains several candidate
 * starts, and it's the FCS over the content between a candidate start and a candidate end that decides.
 *
 * A frame that fails the FCS is only reported, as an invalid message, when both of its flags are error free and it has
 * a whole number of octets and well formed source and destination addresses.
 */
public class APRSMessageFramer
{
    /* Minimum soft sync detection score of a candidate flag, where an error free flag scores 8.0 */
    private static final float SYNC_THRESHOLD = 5.0f;
    private static final int FLAG = 0x7E;
    private static final int FLAG_LENGTH = 8;
    private static final int ADDRESS_LENGTH = 7;
    /* Destination, source, control and FCS octets */
    private static final int MINIMUM_FRAME_OCTETS = 17;
    /* Ten addresses, control, protocol identifier, 256 octets of information and the FCS */
    private static final int MAXIMUM_FRAME_OCTETS = 330;
    private static final int MINIMUM_FRAME_BITS = MINIMUM_FRAME_OCTETS * 8;
    /* A bit is stuffed after at most every 5 bits */
    private static final int MAXIMUM_FRAME_BITS = MAXIMUM_FRAME_OCTETS * 8 * 6 / 5;
    private static final int BUFFER_LENGTH = 4096;
    private static final int BUFFER_MASK = BUFFER_LENGTH - 1;
    private static final int MAXIMUM_STARTS = 16;
    private static final int CRC_POLYNOMIAL = 0x8408;
    private static final int CRC_INITIAL = 0xFFFF;
    /* CRC remainder of an error free frame, including its FCS */
    private static final int CRC_RESIDUAL = 0xF0B8;

    private enum FrameCheck
    {
        /* Complete frame that passes the FCS */
        VALID,
        /* Complete frame with well formed addresses that fails the FCS */
        FCS_ERROR,
        /* Not a whole number of octets: not the end of this frame */
        INCOMPLETE,
        /* Content that can't be a frame, regardless of where it ends */
        NOT_A_FRAME
    }

    private final APRSSoftSyncDetector mSyncDetector = APRSSoftSyncDetectorFactory.getDetector();
    private final boolean[] mBits = new boolean[BUFFER_LENGTH];
    private final int[] mOctets = new int[MAXIMUM_FRAME_BITS / 8 + 1];
    private final long[] mStarts = new long[MAXIMUM_STARTS];
    private final boolean[] mStartExact = new boolean[MAXIMUM_STARTS];
    private int mOctetCount;
    private int mStartCount;
    private long mBitCount;
    private int mRecentBits;
    private float mPreviousSymbol;
    private Listener<IMessage> mMessageListener;
    private LongSupplier mTimestampSupplier = System::currentTimeMillis;

    /**
     * Constructs an instance
     */
    public APRSMessageFramer()
    {
        reset();
    }

    /**
     * Sets the listener to receive messages.
     */
    public void setMessageListener(Listener<IMessage> listener)
    {
        mMessageListener = listener;
    }

    /**
     * Sets the source of message timestamps, for example the playback position of a recording.  Defaults to the
     * current time.
     */
    public void setTimestampSupplier(LongSupplier timestampSupplier)
    {
        mTimestampSupplier = timestampSupplier != null ? timestampSupplier : System::currentTimeMillis;
    }

    /**
     * Resets the framer to discard any partial frame.
     */
    public void reset()
    {
        mSyncDetector.reset();
        mStartCount = 0;
        mBitCount = 0;
        mRecentBits = 0;
        mPreviousSymbol = 0;
    }

    /**
     * Processes a hard decision symbol, ie from a demodulated bitstream recording.
     * @param symbol true for the mark tone.  The framer doesn't depend on the polarity.
     */
    public void process(boolean symbol)
    {
        process(symbol ? 1.0f : -1.0f);
    }

    /**
     * Processes a soft symbol
     * @param symbol normalized to +/- 1.0, positive for the mark tone
     * @return true if the symbol completes an error free flag
     */
    public boolean process(float symbol)
    {
        symbol = Math.clamp(symbol, -1.0f, 1.0f);
        float softBit = APRSSoftSyncDetector.decodeNRZI(mPreviousSymbol, symbol);
        mPreviousSymbol = symbol;
        boolean bit = softBit > 0;
        mBits[(int)(mBitCount++ & BUFFER_MASK)] = bit;
        mRecentBits = ((mRecentBits << 1) | (bit ? 1 : 0)) & 0xFF;

        boolean exact = mRecentBits == FLAG;

        if(mSyncDetector.process(softBit) >= SYNC_THRESHOLD || exact)
        {
            processFlag(exact);
        }

        return exact;
    }

    /**
     * Processes a candidate flag as the end of a frame, and as the start of the next frame.
     * @param exact true if the flag is error free
     */
    private void processFlag(boolean exact)
    {
        long end = mBitCount - FLAG_LENGTH;
        BinaryMessage invalid = null;

        for(int x = mStartCount - 1; x >= 0; x--)
        {
            long length = end - mStarts[x];

            if(length > MAXIMUM_FRAME_BITS)
            {
                removeStart(x);
            }
            else if(length >= MINIMUM_FRAME_BITS)
            {
                switch(check(mStarts[x], (int)length))
                {
                    case VALID ->
                    {
                        dispatch(getMessage(), true);
                        mStartCount = 0;
                        addStart(exact);
                        return;
                    }
                    case FCS_ERROR ->
                    {
                        if(exact && mStartExact[x] && invalid == null)
                        {
                            invalid = getMessage();
                        }
                    }
                    case NOT_A_FRAME -> removeStart(x);
                    case INCOMPLETE -> {}
                }
            }
        }

        if(invalid != null)
        {
            dispatch(invalid, false);
            mStartCount = 0;
        }

        addStart(exact);
    }

    /**
     * Adds the current bit position as a candidate frame start.  A flag that immediately follows another flag replaces
     * it.  When the candidates are full, the oldest candidate that wasn't an error free flag is discarded.
     */
    private void addStart(boolean exact)
    {
        if(exact && mStartCount > 0 && mBitCount - mStarts[mStartCount - 1] <= FLAG_LENGTH)
        {
            mStartCount--;
        }

        if(mStartCount == MAXIMUM_STARTS)
        {
            int remove = 0;

            for(int x = 0; x < mStartCount; x++)
            {
                if(!mStartExact[x])
                {
                    remove = x;
                    break;
                }
            }

            removeStart(remove);
        }

        mStarts[mStartCount] = mBitCount;
        mStartExact[mStartCount++] = exact;
    }

    /**
     * Removes the candidate frame start
     */
    private void removeStart(int index)
    {
        int remaining = mStartCount - index - 1;
        System.arraycopy(mStarts, index + 1, mStarts, index, remaining);
        System.arraycopy(mStartExact, index + 1, mStartExact, index, remaining);
        mStartCount--;
    }

    /**
     * Removes the stuffed bits and checks the frame content, leaving the frame in the octets buffer.
     * @param start bit position
     * @param length of the content in bits
     */
    private FrameCheck check(long start, int length)
    {
        int ones = 0;
        int octet = 0;
        int bitCount = 0;
        int crc = CRC_INITIAL;
        mOctetCount = 0;

        for(int x = 0; x < length; x++)
        {
            boolean bit = mBits[(int)((start + x) & BUFFER_MASK)];

            if(ones == 5)
            {
                if(bit)
                {
                    return FrameCheck.NOT_A_FRAME;
                }

                ones = 0;
                continue;
            }

            ones = bit ? ones + 1 : 0;
            //Octets are transmitted least significant bit first
            octet = (octet >> 1) | (bit ? 0x80 : 0);

            if(++bitCount == 8)
            {
                mOctets[mOctetCount++] = octet;
                crc = updateCRC(crc, octet);
                octet = 0;
                bitCount = 0;

                if(mOctetCount == 2 * ADDRESS_LENGTH && !(isAddress(0) && isAddress(ADDRESS_LENGTH)))
                {
                    return FrameCheck.NOT_A_FRAME;
                }
            }
        }

        if(bitCount != 0 || ones == 5 || mOctetCount < MINIMUM_FRAME_OCTETS || mOctetCount > MAXIMUM_FRAME_OCTETS)
        {
            return FrameCheck.INCOMPLETE;
        }

        return crc == CRC_RESIDUAL ? FrameCheck.VALID : FrameCheck.FCS_ERROR;
    }

    /**
     * Indicates if the octets contain a well formed address: letters and digits, padded with spaces, each shifted left
     * by one bit.  The extension bit is only set in the final octet of the final address, so it's never set in the
     * destination address.
     * @param start octet
     */
    private boolean isAddress(int start)
    {
        boolean padding = false;

        for(int x = start; x < start + ADDRESS_LENGTH - 1; x++)
        {
            int character = mOctets[x] >> 1;
            boolean space = character == ' ';
            boolean alphanumeric = (character >= 'A' && character <= 'Z') || (character >= '0' && character <= '9');

            if((mOctets[x] & 1) != 0 || !(space || alphanumeric) || (padding && !space) || (space && x == start))
            {
                return false;
            }

            padding = space;
        }

        return start != 0 || (mOctets[ADDRESS_LENGTH - 1] & 1) == 0;
    }

    /**
     * Updates the CRC with an octet
     */
    private static int updateCRC(int crc, int octet)
    {
        crc ^= octet;

        for(int x = 0; x < 8; x++)
        {
            crc = (crc & 1) != 0 ? (crc >> 1) ^ CRC_POLYNOMIAL : crc >> 1;
        }

        return crc;
    }

    /**
     * Calculates the frame check sequence for the octets.
     * @param octets of the frame, without the FCS
     * @return FCS, transmitted least significant octet first
     */
    public static int calculateFCS(byte[] octets)
    {
        int crc = CRC_INITIAL;

        for(byte octet : octets)
        {
            crc = updateCRC(crc, octet & 0xFF);
        }

        return ~crc & 0xFFFF;
    }

    /**
     * Creates a binary message from the checked frame, including the FCS.  The octets are in most significant bit first
     * order, so that the message fields are contiguous.
     */
    private BinaryMessage getMessage()
    {
        BinaryMessage message = new BinaryMessage(mOctetCount * 8);

        for(int x = 0; x < mOctetCount; x++)
        {
            message.setByte(x * 8, (byte)mOctets[x]);
        }

        return message;
    }

    /**
     * Creates the APRS message and sends it to the listener.
     */
    private void dispatch(BinaryMessage message, boolean valid)
    {
        if(mMessageListener != null)
        {
            mMessageListener.receive(APRSMessageFactory.create(message, valid, mTimestampSupplier.getAsLong()));
        }
    }
}
