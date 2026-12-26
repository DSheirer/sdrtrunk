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

package io.github.dsheirer.module.decode.tetrapol.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import java.util.Collections;
import java.util.List;

/**
 * Random access answer channel (RCH) message (PAS 0001-3-3): acknowledgements of uplink random access attempts.
 * A single block with three entries [A(1) Y(3) X(12)] followed by an FCS.  An entry with A=0 acknowledges the link
 * address and A=1 is a negative acknowledgement where Y=4 indicates noise and Y=5 a collision.  A no station address
 * (Y=7, X=0) is an unused entry.
 */
public class RandomAccessAnswer extends TetrapolMessage
{
    private static final int ENTRY_COUNT = 3;

    /**
     * Constructs an instance
     */
    public RandomAccessAnswer(CorrectedBinaryMessage message, long timestamp, boolean valid)
    {
        super(message, timestamp, valid);
    }

    private boolean isNack(int index)
    {
        return getMessage().get(index * 16);
    }

    private int getY(int index)
    {
        return getMessage().getInt(index * 16 + 1, index * 16 + 3);
    }

    private int getX(int index)
    {
        return getMessage().getInt(index * 16 + 4, index * 16 + 15);
    }

    @Override
    public TetrapolMessageType getMessageType()
    {
        return TetrapolMessageType.RANDOM_ACCESS;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append("RANDOM ACCESS ANSWER");
        int count = 0;

        for(int x = 0; x < ENTRY_COUNT; x++)
        {
            if(!isNack(x) && getY(x) == 7 && getX(x) == 0)
            {
                continue;
            }

            count++;

            if(isNack(x))
            {
                sb.append(" NACK:").append(getY(x) == 4 ? "NOISE" : getY(x) == 5 ? "COLLISION" : "Y" + getY(x));
            }
            else
            {
                sb.append(" ACK:").append(getY(x)).append(".").append(String.format("%03X", getX(x)));
            }
        }

        if(count == 0)
        {
            sb.append(" NONE");
        }

        return sb.toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }
}
