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

package io.github.dsheirer.module.decode.p25.phase2.timeslot;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.edac.CRC16;
import io.github.dsheirer.module.decode.nxdn.layer3.coding.Convolution;
import io.github.dsheirer.module.decode.nxdn.layer3.coding.PunctureProvider;
import io.github.dsheirer.module.decode.nxdn.layer3.coding.PunctureProviderNone;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.DataUnitID;
import io.github.dsheirer.module.decode.p25.phase2.message.datch.DatchInboundSchedule;
import io.github.dsheirer.module.decode.p25.phase2.message.datch.DatchMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessageFactory;
import java.util.List;

/**
 * Motorola TDMA Data Channel (DATCH) timeslot.
 *
 * Uses the standard P25 Phase 2 scrambling sequence.  The 312 bits that remain without the 8 DUID bits are interleaved
 * (written by column and transmitted by row in 18 columns) and encoded with a rate 1/2, K=5 convolutional code that has
 * the same generators as NXDN: 1+D^3+D^4 and 1+D+D^2+D^4.  This decodes to 17 octets, a CRC-16 and 4 flushing bits.
 *
 * The first octet is the message type.  The timeslot carries either MAC structures, the same as the SACCH, or a message
 * that is specific to this channel.
 *
 * Identified from Victoria Radio Network (VRN) recordings, where 7,952 of 7,953 timeslots pass the CRC check.  Those
 * recordings had no outbound user data, so the message type for that isn't known.
 */
public class DatchTimeslot extends AbstractSignalingTimeslot
{
    private static final PunctureProvider NO_PUNCTURE = new PunctureProviderNone();
    private static final int TIMESLOT_LENGTH = 320;
    private static final int ENCODED_LENGTH = 312;
    private static final int INTERLEAVE_COLUMNS = 18;
    private static final int INFORMATION_LENGTH = 136;
    private static final int MESSAGE_LENGTH = INFORMATION_LENGTH + 16;
    /**
     * Transmitted bit index within the timeslot for each encoded bit.
     */
    private static final int[] DEINTERLEAVE = createDeinterleave();
    private CorrectedBinaryMessage mDecodedMessage;
    private boolean mPassesCRC;
    private DatchMessage mDatchMessage;
    private List<MacMessage> mMacMessages;

    /**
     * Constructs a scrambled DATCH timeslot
     *
     * @param message containing 320 scrambled bits for the timeslot
     * @param scramblingSequence to descramble the message
     * @param timeslot of the message
     * @param timestamp of the message
     */
    public DatchTimeslot(CorrectedBinaryMessage message, BinaryMessage scramblingSequence, int timeslot,
                         long timestamp)
    {
        super(message, DataUnitID.SCRAMBLED_DATCH, scramblingSequence, timeslot, timestamp);
    }

    /**
     * Creates the transmitted bit index for each encoded bit, leaving out the DUID bits.
     */
    private static int[] createDeinterleave()
    {
        int[] transmitted = new int[ENCODED_LENGTH];
        int pointer = 0;

        for(int x = 0; x < TIMESLOT_LENGTH; x++)
        {
            if(!isDuidBit(x))
            {
                transmitted[pointer++] = x;
            }
        }

        int[] deinterleave = new int[ENCODED_LENGTH];
        pointer = 0;

        for(int column = 0; column < INTERLEAVE_COLUMNS; column++)
        {
            for(int x = column; x < ENCODED_LENGTH; x += INTERLEAVE_COLUMNS)
            {
                deinterleave[pointer++] = transmitted[x];
            }
        }

        return deinterleave;
    }

    /**
     * Decoded message with 136 information bits, the CRC-16 and the corrected bit count.
     */
    private CorrectedBinaryMessage getDecodedMessage()
    {
        if(mDecodedMessage == null)
        {
            float[] softBits = new float[ENCODED_LENGTH];

            for(int x = 0; x < ENCODED_LENGTH; x++)
            {
                float reliability = getBitReliability(DEINTERLEAVE[x]);
                softBits[x] = getMessage().get(DEINTERLEAVE[x]) ? reliability : -reliability;
            }

            CorrectedBinaryMessage decoded = Convolution.decodeSoft(softBits, NO_PUNCTURE);
            mDecodedMessage = decoded.getSubMessage(0, MESSAGE_LENGTH);
            mDecodedMessage.setCorrectedBitCount(decoded.getCorrectedBitCount());
            mPassesCRC = CRC16.check(mDecodedMessage);
        }

        return mDecodedMessage;
    }

    /**
     * Indicates if this timeslot carries MAC messages, and not a data channel message.
     */
    public boolean hasMacMessages()
    {
        return !getMacMessages().isEmpty();
    }

    /**
     * MAC messages carried by this timeslot.
     * @return messages, or an empty list if this timeslot has a data channel message or fails the CRC check.
     */
    @Override
    public List<MacMessage> getMacMessages()
    {
        if(mMacMessages == null)
        {
            CorrectedBinaryMessage message = getDecodedMessage();

            if(mPassesCRC && DatchMessage.getType(message) == DatchMessage.TYPE_MAC_SIGNALING)
            {
                mMacMessages = MacMessageFactory.create(getTimeslot(), getDataUnitID(), message, getTimestamp(),
                        INFORMATION_LENGTH);
            }
            else
            {
                mMacMessages = List.of();
            }
        }

        return mMacMessages;
    }

    /**
     * Data channel message carried by this timeslot.  Use when this timeslot doesn't have MAC messages.
     * @return message that is flagged as invalid if it fails the CRC check.
     */
    public DatchMessage getDatchMessage()
    {
        if(mDatchMessage == null)
        {
            CorrectedBinaryMessage message = getDecodedMessage();

            if(mPassesCRC && DatchMessage.getType(message) == DatchMessage.TYPE_INBOUND_SCHEDULE)
            {
                mDatchMessage = new DatchInboundSchedule(message, getTimeslot(), getTimestamp());
            }
            else
            {
                mDatchMessage = new DatchMessage(message, getTimeslot(), getTimestamp());
                mDatchMessage.setValid(mPassesCRC);
            }
        }

        return mDatchMessage;
    }

    @Override
    public String toString()
    {
        return hasMacMessages() ? getMacMessages().toString() : getDatchMessage().toString();
    }
}
