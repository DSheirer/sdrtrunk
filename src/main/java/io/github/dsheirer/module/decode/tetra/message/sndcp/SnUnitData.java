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

package io.github.dsheirer.module.decode.tetra.message.sndcp;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.SndcpMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.sds.lip.LipLocationReport;
import io.github.dsheirer.module.decode.tetra.message.sds.lip.LipMessage;

/**
 * SNDCP SN-UNITDATA: packet data carrying a network layer (IP) datagram
 */
public class SnUnitData extends SndcpMessage
{
    private static final IntField NSAPI = IntField.range(4, 7);
    private static final IntField PCOMP = IntField.range(8, 11);
    private static final IntField DCOMP = IntField.range(12, 15);

    public SnUnitData(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getNsapiValue()
    {
        return getInt(NSAPI);
    }

    public int getPcompValue()
    {
        return getInt(PCOMP);
    }

    public int getDcompValue()
    {
        return getInt(DCOMP);
    }

    @Override
    public String getPduName()
    {
        return "SN-UNITDATA";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" NSAPI:").append(getNsapiValue());
        sb.append(" PCOMP:").append(getPcompValue());
        sb.append(" DCOMP:").append(getDcompValue());
        String ip = getIpv4Summary();

        if(ip != null)
        {
            sb.append(' ').append(ip);
        }

        sb.append(" N-PDU LENGTH:").append(getNpdu().size());
        LipLocationReport lip = getLipReport();

        if(lip != null)
        {
            sb.append(' ').append(lip.getDescription());
        }
    }

    /**
     * Network protocol data unit (ie IP datagram).  Only meaningful when no header or data compression is used.
     */
    public CorrectedBinaryMessage getNpdu()
    {
        return getRemainder(16);
    }

    /**
     * Uncompressed IPv4 packet in the N-PDU, or null when header or data compression is used or it isn't IPv4
     */
    public Ipv4Packet getIpv4Packet()
    {
        return getPcompValue() == 0 && getDcompValue() == 0 ? Ipv4Packet.parse(getNpdu()) : null;
    }

    /**
     * Summary of an uncompressed IPv4 header, or null
     */
    public String getIpv4Summary()
    {
        Ipv4Packet packet = getIpv4Packet();
        return packet != null ? packet.summary() : null;
    }

    /**
     * LIP location report carried in a UDP datagram, or null
     */
    public LipLocationReport getLipReport()
    {
        Ipv4Packet packet = getIpv4Packet();
        return packet != null && packet.isUdp() ? LipMessage.fromPacket(packet.payload(), getContext()) : null;
    }
}
