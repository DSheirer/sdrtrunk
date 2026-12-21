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

package io.github.dsheirer.module.decode.tetrapol.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import java.util.Collections;
import java.util.List;

/**
 * Voice frame (PAS 0001-2): 120 voice codec bits (the first 20 protected by the convolutional code) plus the two
 * associated signalling bits (ASB).  The binary message contains the 122 payload bits in frame order: v0-v19, ASB X,
 * ASB Y, v20-v119.
 */
public class VoiceFrame extends TetrapolMessage
{
    private static final int ASB_X = 20;
    private static final int ASB_Y = 21;
    private final int mFrameNumber;

    /**
     * Constructs an instance
     * @param message with the 122 payload bits
     * @param timestamp of the frame
     * @param valid CRC check of the protected bits
     * @param frameNumber within the superframe, or -1 if unknown
     */
    public VoiceFrame(CorrectedBinaryMessage message, long timestamp, boolean valid, int frameNumber)
    {
        super(message, timestamp, valid);
        mFrameNumber = frameNumber;
    }

    public boolean getAsbX()
    {
        return getMessage().get(ASB_X);
    }

    public boolean getAsbY()
    {
        return getMessage().get(ASB_Y);
    }

    /**
     * Voice codec bits (120) without the associated signalling bits.
     */
    public boolean[] getVoiceBits()
    {
        boolean[] bits = new boolean[120];

        for(int x = 0; x < 20; x++)
        {
            bits[x] = getMessage().get(x);
        }

        for(int x = 20; x < 120; x++)
        {
            bits[x] = getMessage().get(x + 2);
        }

        return bits;
    }

    @Override
    public TetrapolMessageType getMessageType()
    {
        return TetrapolMessageType.VOICE;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append("VOICE FRAME ASB:").append(getAsbX() ? 1 : 0).append(getAsbY() ? 1 : 0);
        sb.append(" CODEC:").append(getMessage().getSubMessage(0, 122).toHexString());
        return sb.toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }
}
