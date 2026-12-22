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

package io.github.dsheirer.module.decode.dgps.message;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.bits.IntField;
import java.util.ArrayList;
import java.util.List;

/** Unstuffed, FCS-checked link frame with each HDLC octet in canonical bit order. */
public record DgpsFrame(BinaryMessage message)
{
    private static final IntField CHARACTER = IntField.length7(0);
    private static final int DESTINATION_LAST = 55;
    private static final int SOURCE_LAST = 111;
    //Combine the destination and source SSIDs to keep station fragments on the same link.
    private static final FragmentedIntField LINK = FragmentedIntField.of(51, 52, 53, 54, 107, 108, 109, 110);
    private static final IntField CONTROL = IntField.length8(112);
    private static final IntField SEQUENCE = IntField.length4(124);
    private static final int PAYLOAD = 128;

    public int getLink()
    {
        return message.getInt(LINK);
    }

    public int getSequence()
    {
        return message.getInt(SEQUENCE);
    }

    private boolean matches(int offset, String address)
    {
        for(int i = 0; i < address.length(); i++, offset += 8)
        {
            if(message.get(offset + 7) || message.getInt(CHARACTER, offset) != address.charAt(i))
            {
                return false;
            }
        }
        return true;
    }

    /** Reject the entire frame if any embedded CMR record is truncated or fails its checksum. */
    public List<CmrMessage> getMessages()
    {
        if(message.size() <= PAYLOAD || message.get(DESTINATION_LAST) || !message.get(SOURCE_LAST) ||
            message.getInt(CONTROL) != 0x13 || !matches(0, "DGPS  ") || !matches(56, "REF   "))
        {
            return List.of();
        }

        List<CmrMessage> messages = new ArrayList<>();
        for(int offset = PAYLOAD; offset < message.size(); )
        {
            CmrMessage record = CmrMessage.parse(message, offset);
            if(record == null)
            {
                return List.of();
            }
            messages.add(record);
            offset += record.getMessage().size();
        }
        return messages;
    }
}
