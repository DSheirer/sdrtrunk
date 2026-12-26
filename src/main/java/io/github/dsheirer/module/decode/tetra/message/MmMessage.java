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

package io.github.dsheirer.module.decode.tetra.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.mm.GroupIdentity;
import java.util.ArrayList;
import java.util.List;

/**
 * Base class for Mobility Management (MM) PDUs (EN 300 392-2 clause 16)
 */
public abstract class MmMessage extends TetraLayer3Message
{
    private static final IntField PDU_TYPE = IntField.range(0, 3);
    private static final IntField GROUP_COUNT = IntField.range(0, 5);

    protected MmMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getPduType()
    {
        return getInt(PDU_TYPE);
    }

    /**
     * Indicates if this PDU was sent on the uplink, which changes the meaning of the type 3/4 element identifiers
     */
    public boolean isUplink()
    {
        return getClass().getSimpleName().startsWith("U");
    }

    @Override
    protected String getElementName(int identifier)
    {
        if(isUplink())
        {
            return switch(identifier)
            {
                case 3 -> "GROUP IDENTITY LOCATION DEMAND";
                case 4 -> "GROUP REPORT RESPONSE";
                case 6 -> "DM-MS ADDRESS";
                case 8 -> "GROUP IDENTITY UPLINK";
                case 9 -> "AUTHENTICATION UPLINK";
                case 11 -> "EXTENDED CAPABILITIES";
                case 15 -> "PROPRIETARY";
                default -> super.getElementName(identifier);
            };
        }

        return switch(identifier)
        {
            case 1 -> "DEFAULT GROUP ATTACHMENT LIFETIME";
            case 2 -> "NEW REGISTERED AREA";
            case 4 -> "GROUP REPORT RESPONSE";
            case 5 -> "GROUP IDENTITY LOCATION ACCEPT";
            case 7 -> "GROUP IDENTITY DOWNLINK";
            case 13 -> "CELL TYPE CONTROL";
            case 15 -> "PROPRIETARY";
            default -> super.getElementName(identifier);
        };
    }

    /**
     * Group identities listed in the group identity downlink/uplink elements, including those nested within the group
     * identity location accept and demand elements
     */
    public List<GroupIdentity> getGroupIdentities()
    {
        List<GroupIdentity> groups = new ArrayList<>();

        for(TetraElement element: getElements())
        {
            if(element.identifier() == (isUplink() ? 8 : 7))
            {
                parseGroups(element.start(), element.length(), groups);
            }
            else if(element.identifier() == (isUplink() ? 3 : 5))
            {
                //Accept/reject or reserved (1), reserved or mode (1), then an O-bit, M-bit and nested element
                int pointer = element.start() + 2;
                int end = element.start() + element.length();

                if(pointer < end && getMessage().get(pointer) && pointer + 17 <= end && getMessage().get(pointer + 1))
                {
                    int identifier = getMessage().getInt(pointer + 2, pointer + 5);
                    int length = getMessage().getInt(pointer + 6, pointer + 16);

                    if(identifier == (isUplink() ? 8 : 7))
                    {
                        parseGroups(pointer + 17, Math.min(length, end - pointer - 17), groups);
                    }
                }
            }
        }

        return groups;
    }

    /**
     * Parses a type 4 group identity downlink or uplink element
     */
    private void parseGroups(int start, int length, List<GroupIdentity> groups)
    {
        int end = Math.min(start + length, length());

        if(start + 6 > end)
        {
            return;
        }

        int count = getInt(GROUP_COUNT, start);
        int pointer = start + 6;

        for(int x = 0; x < count && pointer < end; x++)
        {
            GroupIdentity group = GroupIdentity.parse(getMessage(), pointer, !isUplink());
            groups.add(group);
            pointer += group.length();
        }
    }
}
