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

/**
 * SNDCP SN-UNITDATA: packet data carrying a network layer (IP) datagram
 */
public class SnUnitData extends SndcpMessage
{
    private static final IntField NSAPI = IntField.range(4, 7);
    private static final IntField PCOMP = IntField.range(8, 11);
    private static final IntField DCOMP = IntField.range(12, 15);
    private static final IntField IP_VERSION = IntField.range(0, 3);
    private static final IntField IP_PROTOCOL = IntField.range(72, 79);
    private static final IntField IP_OCTET = IntField.range(0, 7);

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
    }

    /**
     * Network protocol data unit (ie IP datagram).  Only meaningful when no header or data compression is used.
     */
    public CorrectedBinaryMessage getNpdu()
    {
        return getRemainder(16);
    }

    /**
     * Summary of an uncompressed IPv4 header, or null
     */
    public String getIpv4Summary()
    {
        CorrectedBinaryMessage npdu = getNpdu();

        if(getPcompValue() != 0 || npdu.size() < 160 || npdu.getInt(IP_VERSION) != 4)
        {
            return null;
        }

        return "IP " + address(npdu, 96) + " > " + address(npdu, 128) + " PROTOCOL:" + npdu.getInt(IP_PROTOCOL);
    }

    private static String address(CorrectedBinaryMessage npdu, int start)
    {
        StringBuilder sb = new StringBuilder();

        for(int x = 0; x < 4; x++)
        {
            sb.append(npdu.getInt(IP_OCTET, start + x * 8)).append(x < 3 ? "." : "");
        }

        return sb.toString();
    }
}
