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
 * HDLC frame that carries a transport protocol data unit (TPDU) without a complete TSDU: connection management TPDUs
 * (connection request/confirm, disconnect) and segments of segmented TSDUs (PAS 0001-3-3 9).
 */
public class TransportFrame extends HdlcFrame
{
    private static final int TPDU_SEGMENTED = INFORMATION_OFFSET + 1;
    private static final IntField TPDU_CODE = IntField.range(INFORMATION_OFFSET + 3, INFORMATION_OFFSET + 7);
    private static final IntField PAR_FIELD = IntField.length4(INFORMATION_OFFSET + 8);
    private static final IntField DEST_REF = IntField.length4(INFORMATION_OFFSET + 12);
    private final String mDescription;

    /**
     * Constructs an instance
     * @param description of the transport operation (e.g. segment received)
     */
    public TransportFrame(CorrectedBinaryMessage message, long timestamp, boolean valid, String description)
    {
        super(message, timestamp, valid);
        mDescription = description;
    }

    /**
     * TPDU code description
     */
    public String getTpduCode()
    {
        if(getInformationLength() < 1)
        {
            return "-";
        }

        int code = getMessage().getInt(TPDU_CODE);

        return switch(code >> 3)
        {
            case 0 -> "CR";
            case 1 -> "CC";
            case 2 -> "FCR";
            default -> switch(code)
            {
                case 0x18 -> "DR";
                case 0x19 -> "FDR";
                case 0x1A -> "DC";
                case 0x1B -> "DT";
                case 0x1C -> "DTE";
                default -> "CODE " + code;
            };
        };
    }

    @Override
    public TetrapolMessageType getMessageType()
    {
        return TetrapolMessageType.TRANSPORT;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getFrameBuilder();

        if(getCommand() == HdlcCommand.INFORMATION)
        {
            sb.append(" N(S):").append(getSendSequenceNumber()).append(" N(R):").append(getReceiveSequenceNumber());

            if(getInformationLength() >= 2)
            {
                sb.append(" TPDU:").append(getTpduCode());
                sb.append(" PAR:").append(getMessage().getInt(PAR_FIELD));
                sb.append(" DEST REF:").append(getMessage().getInt(DEST_REF));

                if(getMessage().get(TPDU_SEGMENTED))
                {
                    sb.append(" SEGMENTED");
                }
            }
        }

        if(mDescription != null)
        {
            sb.append(" ").append(mDescription);
        }

        if(getInformationLength() > 0)
        {
            sb.append(" INFO:").append(getInformationHex());
        }

        return sb.toString();
    }
}
