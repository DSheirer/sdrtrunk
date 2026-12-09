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

package io.github.dsheirer.module.decode.tetra.message.sds;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.sds.lip.LipMessage;

/**
 * Creates the SDS content message for short data
 */
public class SdsMessageFactory
{
    private SdsMessageFactory()
    {
    }

    /**
     * Creates an SDS message
     * @param data user defined data
     * @param shortDataType 0 - 3 for user defined data types 1 - 4
     * @param context of the carrying PDU
     * @return message
     */
    public static SdsMessage create(CorrectedBinaryMessage data, int shortDataType, TetraContext context)
    {
        if(shortDataType != 3 || data.size() < 8)
        {
            return new SdsUserDefinedData(data, context);
        }

        int protocol = data.getInt(0, 7);

        if(protocol >= 0x80 && data.size() >= 16)
        {
            int type = data.getInt(8, 11);

            if(type == 0 && data.size() >= 24)
            {
                return switch(SdsProtocolIdentifier.fromValue(protocol))
                {
                    case LOCATION_SYSTEM -> new LocationSystemTransfer(data, context);
                    case USER_DATA_HEADER -> new UdhTransfer(data, context);
                    case TL_CONCATENATED_SDS -> new SdsTlConcatenationTransfer(data, context);
                    default -> new SdsTransfer(data, context);
                };
            }
            else if(type == 1 && data.size() >= 32)
            {
                return new SdsReport(data, context);
            }
            else if(type == 2 && data.size() >= 32)
            {
                return new SdsAcknowledgement(data, context);
            }
        }

        return switch(SdsProtocolIdentifier.fromValue(protocol))
        {
            case SIMPLE_TEXT_MESSAGING, SIMPLE_IMMEDIATE_TEXT_MESSAGING -> data.size() >= 16 ?
                new SimpleTextMessage(data, context) : new SdsProtocolMessage(data, context);
            case SIMPLE_LOCATION -> data.size() >= 16 ? new SimpleLocationMessage(data, context) :
                new SdsProtocolMessage(data, context);
            case CONCATENATED_SDS -> new SdsConcatenationMessage(data, context);
            case LOCATION_INFORMATION_PROTOCOL ->
            {
                LipMessage lip = LipMessage.create(data, context);
                yield lip != null ? lip : new SdsProtocolMessage(data, context);
            }
            default -> new SdsProtocolMessage(data, context);
        };
    }
}
