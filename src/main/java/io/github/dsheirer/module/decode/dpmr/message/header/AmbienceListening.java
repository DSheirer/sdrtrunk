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

package io.github.dsheirer.module.decode.dpmr.message.header;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;

/**
 * Ambience listening broadcast (MT = 11 with MI_TYPE = 4, clause 5.2.13.5): directs the called MS to transmit a single voice item with an open microphone.
 */
public class AmbienceListening extends HeaderMessage
{
    private static final IntField TRANSMIT_TIME = IntField.length4(64);

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     */
    public AmbienceListening(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.AMBIENCE_LISTENING;
    }

    /**
     * Transmit time (TX_ATMR) in seconds, or 0 when reserved.
     */
    public int getTransmitTime()
    {
        return switch(getMessage().getInt(TRANSMIT_TIME))
        {
            case 1 -> 5;
            case 2 -> 10;
            case 3 -> 20;
            case 4 -> 30;
            case 5 -> 60;
            case 6 -> 120;
            case 7 -> 180;
            default -> 0;
        };
    }

    @Override
    public String toString()
    {
        return getHeaderBuilder().append(" TRANSMIT TIME:").append(getTransmitTime()).append("s").toString();
    }
}
