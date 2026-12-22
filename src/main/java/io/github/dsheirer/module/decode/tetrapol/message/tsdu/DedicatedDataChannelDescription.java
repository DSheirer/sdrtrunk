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
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;

/**
 * D_DDCH_DESCRIPTION (PAS 0001-3-2 4.4.30): characteristics of the cell's dedicated data channels (DDCH), broadcast on
 * the control channel.  After the CODOP, NB_DDCH (4 bits) is followed by a 12-bit CHANNEL_ID for each DDCH, and then,
 * from the next octet boundary, an uplink and a downlink scrambling code octet for each DDCH.  With 3 channels the
 * identifiers fill octets 2 - 6 and the scrambling codes octets 7 - 12, as in figure 32 of the specification.
 */
public class DedicatedDataChannelDescription extends Tsdu
{
    private static final IntField NB_DDCH = IntField.length4(8);
    private static final int CHANNEL_ID_OFFSET = 12;
    private static final int CHANNEL_ID_LENGTH = 12;

    /**
     * Constructs an instance
     */
    public DedicatedDataChannelDescription(CorrectedBinaryMessage message, long timestamp, int linkAddress,
                                           TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    /**
     * Offset of the scrambling codes: the octet boundary after the channel identifiers.
     */
    private int getScramblingOffset(int count)
    {
        int end = CHANNEL_ID_OFFSET + count * CHANNEL_ID_LENGTH;
        return (end + 7) / 8 * 8;
    }

    /**
     * Number of dedicated data channels, limited to the channels contained in the message.
     */
    public int getChannelCount()
    {
        int count = getIntSafe(NB_DDCH);

        while(count > 0 && getScramblingOffset(count) + count * 16 > getMessage().size())
        {
            count--;
        }

        return count;
    }

    /**
     * Channel identifier of the dedicated data channel at the index.
     */
    public int getChannelId(int index)
    {
        int offset = CHANNEL_ID_OFFSET + index * CHANNEL_ID_LENGTH;
        return getMessage().getInt(offset, offset + CHANNEL_ID_LENGTH - 1);
    }

    /**
     * Uplink scrambling code of the dedicated data channel at the index.
     */
    public int getUplinkScramblingCode(int index)
    {
        int offset = getScramblingOffset(getChannelCount()) + index * 16;
        return getMessage().getInt(offset, offset + 7);
    }

    /**
     * Downlink scrambling code of the dedicated data channel at the index.
     */
    public int getDownlinkScramblingCode(int index)
    {
        int offset = getScramblingOffset(getChannelCount()) + index * 16 + 8;
        return getMessage().getInt(offset, offset + 7);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getTsduBuilder();
        int count = getChannelCount();
        sb.append(" CHANNELS:").append(count);

        for(int x = 0; x < count; x++)
        {
            sb.append(" [CHANNEL:").append(getChannelId(x)).append(" UP SCR:").append(getUplinkScramblingCode(x))
                .append(" DOWN SCR:").append(getDownlinkScramblingCode(x)).append("]");
        }

        return sb.toString();
    }
}
