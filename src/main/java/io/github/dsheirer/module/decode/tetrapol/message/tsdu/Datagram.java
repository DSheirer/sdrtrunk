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

package io.github.dsheirer.module.decode.tetrapol.message.tsdu;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;

/**
 * D_DATAGRAM and D_DATAGRAM_NOTIFY: short data datagram delivery or notification.  Octet 1 contains the call priority
 * (low nibble), octets 2-3 the message reference (least significant octet first) and octet 4 the key reference,
 * followed by the data.
 */
public class Datagram extends Tsdu
{
    private static final IntField CALL_PRIORITY = IntField.length4(12);
    /**
     * Message reference is transmitted least significant octet first (octets 2 and 3).
     */
    private static final FragmentedIntField MESSAGE_REFERENCE = FragmentedIntField.of(24, 25, 26, 27, 28, 29, 30, 31,
        16, 17, 18, 19, 20, 21, 22, 23);
    private static final IntField KEY_REFERENCE = IntField.length8(32);
    private static final int DATA_OCTET = 5;

    /**
     * Constructs an instance
     */
    public Datagram(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    public int getCallPriority()
    {
        return getIntSafe(CALL_PRIORITY);
    }

    public int getMessageReference()
    {
        return getMessage().size() >= 32 ? getMessage().getInt(MESSAGE_REFERENCE) : 0;
    }

    public int getKeyReference()
    {
        return getIntSafe(KEY_REFERENCE);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getTsduBuilder();
        sb.append(" PRIORITY:").append(getCallPriority());
        sb.append(" REFERENCE:").append(getMessageReference());

        if(hasOctets(5))
        {
            sb.append(" ").append(KeyReference.format(getKeyReference()));
        }

        if(getLength() > DATA_OCTET)
        {
            sb.append(" DATA:").append(toHex(DATA_OCTET, getLength()));
        }

        return sb.toString();
    }
}
