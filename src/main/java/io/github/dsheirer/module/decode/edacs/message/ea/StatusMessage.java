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

package io.github.dsheirer.module.decode.edacs.message.ea;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;

/**
 * Radio status or message, or a request for a radio to send its status.
 */
public class StatusMessage extends EDACSExtendedAddressingMessage
{
    private static final IntField STATUS = IntField.length8(20);
    private static final int STATUS_REQUEST = 248;

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public StatusMessage(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.STATUS_MESSAGE;
    }

    /**
     * Status value
     */
    public int getStatus()
    {
        return getMessage().getInt(STATUS);
    }

    /**
     * Indicates if this is a request for the radio to send its status.
     */
    public boolean isStatusRequest()
    {
        return getStatus() == STATUS_REQUEST;
    }

    /**
     * Radio value: the radio that sent the status, or the radio that a status request is addressed to.
     */
    public int getRadio()
    {
        return getMessage().getInt(SOURCE);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();

        if(isStatusRequest())
        {
            sb.append(" STATUS REQUEST TO:").append(getRadio());
        }
        else
        {
            sb.append(" FM:").append(getRadio());
            sb.append(" STATUS:").append(getStatus());
        }

        return sb.toString();
    }
}
