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

package io.github.dsheirer.module.decode.tetra.message.mm;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;

/**
 * Group identity downlink or uplink type 4 sub-element (EN 300 392-2 clauses 16.10.22 and 16.10.27)
 * @param attach true to attach the group, false to detach
 * @param gssi group short subscriber identity, or zero if not present
 * @param mcc of the address extension, or zero
 * @param mnc of the address extension, or zero
 * @param visitorGssi visitor group SSI, or zero
 * @param length of the sub-element in bits
 */
public record GroupIdentity(boolean attach, int gssi, int mcc, int mnc, int visitorGssi, int length)
{
    private static final IntField ADDRESS_TYPE = IntField.range(0, 1);
    private static final IntField SSI = IntField.range(0, 23);
    private static final IntField MCC = IntField.range(0, 9);
    private static final IntField MNC = IntField.range(10, 23);

    public static GroupIdentity parse(CorrectedBinaryMessage message, int start, boolean downlink)
    {
        int pointer = start;
        boolean attach = !message.get(pointer++);

        if(attach)
        {
            //Downlink attachment: lifetime (2) and class of usage (3).  Uplink: class of usage (3).
            pointer += downlink ? 5 : 3;
        }
        else
        {
            pointer += 2; //Detachment reason
        }

        int type = message.getInt(ADDRESS_TYPE, pointer);
        pointer += 2;
        int gssi = 0;
        int mcc = 0;
        int mnc = 0;
        int visitor = 0;

        if(type != 2)
        {
            gssi = message.getInt(SSI, pointer);
            pointer += 24;
        }

        if(type == 1 || type == 3)
        {
            mcc = message.getInt(MCC, pointer);
            mnc = message.getInt(MNC, pointer);
            pointer += 24;
        }

        if(type == 2 || type == 3)
        {
            visitor = message.getInt(SSI, pointer);
            pointer += 24;
        }

        return new GroupIdentity(attach, gssi, mcc, mnc, visitor, pointer - start);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder(attach ? "ATTACH " : "DETACH ");

        if(gssi != 0)
        {
            sb.append("GSSI:");

            if(mcc != 0)
            {
                sb.append(mcc).append('.').append(mnc).append('.');
            }

            sb.append(gssi);
        }

        if(visitorGssi != 0)
        {
            sb.append(" VGSSI:").append(visitorGssi);
        }

        return sb.toString();
    }
}
