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

package io.github.dsheirer.module.decode.dpmr.message.payload;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessage;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;
import java.util.Collections;
import java.util.List;

/**
 * End frame (FS3, clause 5.3): terminates a transmission item, with the acknowledgement request, the transmit wait time
 * and an optional status code.
 */
public class EndFrame extends DPMRMessage
{
    private static final IntField END_TYPE = IntField.length2(0);
    private static final IntField ACKNOWLEDGEMENT_REQUEST = IntField.length2(2);
    private static final IntField TRANSMIT_WAIT = IntField.length4(4);
    private static final IntField STATUS = IntField.length5(8);

    /**
     * Constructs an instance
     * @param message 17-bit end data
     * @param timestamp of the frame
     * @param valid true if the end data passed error detection
     */
    public EndFrame(CorrectedBinaryMessage message, long timestamp, boolean valid)
    {
        super(message, timestamp, valid);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.END;
    }

    /**
     * Indicates if the end frame carries a status message (END_TYPE = 1).
     */
    public boolean hasStatus()
    {
        return getMessage().getInt(END_TYPE) == 1;
    }

    /**
     * Status code (0 - 31)
     */
    public int getStatus()
    {
        return getMessage().getInt(STATUS);
    }

    /**
     * Indicates if the sender requests an acknowledgement from the called station.
     */
    public boolean isAcknowledgementRequested()
    {
        return getMessage().getInt(ACKNOWLEDGEMENT_REQUEST) == 1;
    }

    /**
     * Transmit wait time in milliseconds that the called stations wait before transmitting, or 0 when not specified.
     */
    public int getTransmitWait()
    {
        return switch(getMessage().getInt(TRANSMIT_WAIT))
        {
            case 1 -> 40;
            case 2 -> 80;
            case 3 -> 160;
            case 4 -> 320;
            default -> 0;
        };
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();

        if(hasStatus())
        {
            sb.append(" STATUS:").append(getStatus());
        }

        if(isAcknowledgementRequested())
        {
            sb.append(" ACK REQUESTED");
        }

        if(getTransmitWait() > 0)
        {
            sb.append(" TX WAIT:").append(getTransmitWait()).append("ms");
        }

        return sb.toString();
    }
}
