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
 * Channel assignment TSDU: D_CALL_CONNECT (individual call) and D_CONNECT_DCH (data channel).  Octet 1 is the call type
 * (D_CALL_CONNECT) or the data channel low layer (D_CONNECT_DCH), followed by the 12-bit channel identifier and the
 * uplink and downlink scrambling codes.  D_CALL_CONNECT also carries a key reference.
 */
public class ChannelAssignmentTsdu extends Tsdu
{
    private static final IntField PARAMETER = IntField.length8(8);
    private static final IntField CHANNEL_ID = IntField.length12(20);
    private static final IntField U_CH_SCRAMBLING = IntField.length8(32);
    private static final IntField D_CH_SCRAMBLING = IntField.length8(40);
    private static final IntField KEY_REFERENCE = IntField.length8(48);

    /**
     * Constructs an instance
     */
    public ChannelAssignmentTsdu(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    /**
     * Call type (D_CALL_CONNECT) or data channel low layer (D_CONNECT_DCH)
     */
    public int getParameter()
    {
        return getIntSafe(PARAMETER);
    }

    public int getChannelId()
    {
        return getIntSafe(CHANNEL_ID);
    }

    public int getUplinkScrambling()
    {
        return getIntSafe(U_CH_SCRAMBLING);
    }

    public int getDownlinkScrambling()
    {
        return getIntSafe(D_CH_SCRAMBLING);
    }

    /**
     * Indicates if a key reference is present
     */
    public boolean hasKeyReference()
    {
        return getTsduType() == TsduType.D_CALL_CONNECT && hasOctets(7);
    }

    public int getKeyReference()
    {
        return getIntSafe(KEY_REFERENCE);
    }

    /**
     * Indicates if the call is encrypted
     */
    public boolean isEncrypted()
    {
        return hasKeyReference() && KeyReference.isEncrypted(getKeyReference());
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getTsduBuilder();
        sb.append(getTsduType() == TsduType.D_CALL_CONNECT ? " CALL TYPE:" : " LOW LAYER:")
            .append(String.format("%02X", getParameter()));
        sb.append(" CHANNEL:").append(getChannelId());
        sb.append(" SCR UP:").append(getUplinkScrambling()).append(" DOWN:").append(getDownlinkScrambling());

        if(hasKeyReference())
        {
            sb.append(" ").append(KeyReference.format(getKeyReference()));
        }

        return sb.toString();
    }
}
