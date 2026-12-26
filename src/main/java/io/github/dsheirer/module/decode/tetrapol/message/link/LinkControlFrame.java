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
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolMessageType;

/**
 * HDLC link control frame: supervisory frames, unnumbered frames without a transport layer payload, unknown commands
 * and frames that fail the frame check sequence.
 */
public class LinkControlFrame extends HdlcFrame
{
    /**
     * Constructs an instance
     */
    public LinkControlFrame(CorrectedBinaryMessage message, long timestamp, boolean valid)
    {
        super(message, timestamp, valid);
    }

    @Override
    public TetrapolMessageType getMessageType()
    {
        return isValid() ? TetrapolMessageType.LINK_CONTROL : TetrapolMessageType.UNKNOWN;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getFrameBuilder();
        HdlcCommand command = getCommand();

        switch(command)
        {
            case INFORMATION:
                sb.append(" N(S):").append(getSendSequenceNumber()).append(" N(R):")
                    .append(getReceiveSequenceNumber());
                break;
            case RECEIVE_READY:
            case RECEIVE_NOT_READY:
            case REJECT:
                sb.append(" N(R):").append(getReceiveSequenceNumber());
                break;
            case UNKNOWN:
                sb.append(" COMMAND:").append(String.format("%02X", getCommandValue()));
                break;
            default:
                break;
        }

        if(isPollEnd())
        {
            sb.append(" P/E");
        }

        if(getInformationLength() > 0)
        {
            sb.append(" INFO:").append(getInformationHex());
        }

        return sb.toString();
    }
}
