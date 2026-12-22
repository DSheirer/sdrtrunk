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
 * D_GROUP_ACTIVATION: activates a group communication (open channel) on a traffic channel.  Also used for the
 * D_ECH_ACTIVATION (emergency open channel) and D_PRIORITY_GRP_ACTIVATION / D_OC_ACTIVATION variants which share the
 * same layout.
 */
public class GroupActivation extends GroupTsdu
{
    private static final IntField CHANNEL_ID = IntField.length12(36);
    private static final IntField U_CH_SCRAMBLING = IntField.length8(48);
    private static final IntField D_CH_SCRAMBLING = IntField.length8(56);
    private static final IntField KEY_REFERENCE = IntField.length8(64);
    private static final IntField OPTIONAL_IEI = IntField.length8(72);
    private static final IntField TTI_ADDRESS_Y = IntField.range(81, 83);
    private static final IntField TTI_ADDRESS_X = IntField.range(84, 95);
    private static final int IEI_TTI = 0x05;

    /**
     * Constructs an instance
     */
    public GroupActivation(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    /**
     * Traffic channel identifier
     */
    public int getChannelId()
    {
        return getIntSafe(CHANNEL_ID);
    }

    /**
     * Uplink channel scrambling code
     */
    public int getUplinkScrambling()
    {
        return getIntSafe(U_CH_SCRAMBLING);
    }

    /**
     * Downlink channel scrambling code
     */
    public int getDownlinkScrambling()
    {
        return getIntSafe(D_CH_SCRAMBLING);
    }

    /**
     * Key reference
     */
    public int getKeyReference()
    {
        return getIntSafe(KEY_REFERENCE);
    }

    /**
     * Indicates if the call is encrypted
     */
    public boolean isEncrypted()
    {
        return KeyReference.isEncrypted(getKeyReference());
    }

    /**
     * Indicates if the optional TTI (link address) is present
     */
    public boolean hasTti()
    {
        return hasOctets(12) && getIntSafe(OPTIONAL_IEI) == IEI_TTI;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getGroupBuilder();
        sb.append(" CHANNEL:").append(getChannelId());
        sb.append(" SCR UP:").append(getUplinkScrambling()).append(" DOWN:").append(getDownlinkScrambling());
        sb.append(" ").append(KeyReference.format(getKeyReference()));

        if(hasTti())
        {
            sb.append(" TTI:").append(getIntSafe(TTI_ADDRESS_Y)).append(".")
                .append(String.format("%03X", getIntSafe(TTI_ADDRESS_X)));
        }

        return sb.toString();
    }
}
