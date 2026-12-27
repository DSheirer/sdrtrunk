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

package io.github.dsheirer.module.decode.tetrapol.message.link;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolMessageType;

/**
 * Voice channel signalling (LSDU VCH) carried in a UI_VCH frame on a traffic channel (PAS 0001-3-4).
 */
public class VoiceChannelSignalling extends HdlcFrame
{
    private static final IntField CODOP = IntField.length8(INFORMATION_OFFSET);
    private static final IntField NUM_BLOCK = IntField.length8(INFORMATION_OFFSET + 8);
    private static final IntField TRANSMIT_PRIORITY = IntField.range(INFORMATION_OFFSET + 20, INFORMATION_OFFSET + 23);

    /**
     * Constructs an instance
     */
    public VoiceChannelSignalling(CorrectedBinaryMessage message, long timestamp, boolean valid)
    {
        super(message, timestamp, valid);
    }

    /**
     * LSDU VCH operation code
     */
    public int getCodop()
    {
        return getMessage().getInt(CODOP);
    }

    /**
     * Operation description
     */
    public String getOperation()
    {
        return switch(getCodop())
        {
            case 0x00 -> "CHANNEL FREE";
            case 0x01 -> "FORCED LISTENING";
            case 0x02 -> "VOICE STUFFING";
            case 0x03 -> "START SPEECH";
            case 0x04 -> "VOICE STUFFING 2";
            case 0x10 -> "U START SPEECH";
            case 0x11 -> "U END SPEECH 1";
            case 0x12 -> "U END SPEECH 2";
            case 0x13 -> "U END SPEECH 3";
            default -> "CODOP " + String.format("%02X", getCodop());
        };
    }

    /**
     * Indicates the channel is free (no voice activity).
     */
    public boolean isChannelFree()
    {
        return getCodop() == 0x00;
    }

    /**
     * Indicates a start of speech.
     */
    public boolean isStartSpeech()
    {
        return getCodop() == 0x03 || getCodop() == 0x10;
    }

    /**
     * Number of voice blocks
     */
    public int getNumBlock()
    {
        return getMessage().getInt(NUM_BLOCK);
    }

    /**
     * Transmit priority
     */
    public int getTransmitPriority()
    {
        return getMessage().getInt(TRANSMIT_PRIORITY);
    }

    @Override
    public TetrapolMessageType getMessageType()
    {
        return TetrapolMessageType.VOICE_CHANNEL_SIGNALLING;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append("VOICE CHANNEL ").append(getOperation());

        int codop = getCodop();

        if((codop == 0x02 || codop == 0x03) && getInformationLength() >= 3)
        {
            sb.append(" NUM BLOCK:").append(getNumBlock()).append(" PRIORITY:").append(getTransmitPriority());
        }
        else if(codop == 0x10 && getInformationLength() >= 3)
        {
            sb.append(" PRIORITY:").append(getTransmitPriority());
        }

        sb.append(" ADDR:").append(getAddressDescription());
        return sb.toString();
    }
}
