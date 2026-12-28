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

package io.github.dsheirer.module.decode.tetrapol.message.link;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolMessage;
import java.util.Collections;
import java.util.List;

/**
 * HDLC frame (PAS 0001-3-3 7.4): address (2 octets), command (1 octet), information (0 or more octets) and frame check
 * sequence (2 octets).
 */
public abstract class HdlcFrame extends TetrapolMessage
{
    private static final int ADDRESS_Z = 0;
    private static final IntField ADDRESS_Y = IntField.range(1, 3);
    private static final IntField ADDRESS_X = IntField.range(4, 15);
    private static final IntField COMMAND = IntField.length8(16);
    private static final IntField N_R = IntField.range(16, 18);
    private static final int P_E = 19;
    private static final IntField N_S = IntField.range(20, 22);
    public static final int INFORMATION_OFFSET = 24;
    public static final int HEADER_AND_FCS_OCTETS = 5;

    /**
     * Constructs an instance
     * @param message of the complete HDLC frame (including FCS) in field order
     * @param timestamp of the frame
     * @param valid FCS check
     */
    protected HdlcFrame(CorrectedBinaryMessage message, long timestamp, boolean valid)
    {
        super(message, timestamp, valid);
    }

    /**
     * Address Z bit
     */
    public boolean getAddressZ()
    {
        return getMessage().get(ADDRESS_Z);
    }

    /**
     * Address Y field (3 bits)
     */
    public int getAddressY()
    {
        return getMessage().getInt(ADDRESS_Y);
    }

    /**
     * Address X field (12 bits)
     */
    public int getAddressX()
    {
        return getMessage().getInt(ADDRESS_X);
    }

    /**
     * Indicates if the address is the all stations (broadcast) address.
     */
    public boolean isAllStations()
    {
        return getAddressY() == 7 && getAddressX() == 0xFFF;
    }

    /**
     * Indicates if the address is the no station address.
     */
    public boolean isNoStation()
    {
        return getAddressY() == 7 && getAddressX() == 0;
    }

    /**
     * Formats the link address
     */
    public String getAddressDescription()
    {
        if(isAllStations())
        {
            return "ALL";
        }

        if(isNoStation())
        {
            return "NONE";
        }

        return (getAddressZ() ? "1." : "0.") + getAddressY() + "." + String.format("%03X", getAddressX());
    }

    /**
     * Command octet value
     */
    public int getCommandValue()
    {
        return getMessage().getInt(COMMAND);
    }

    /**
     * Command
     */
    public HdlcCommand getCommand()
    {
        return HdlcCommand.fromValue(getCommandValue());
    }

    /**
     * Receive sequence number N(R) for I and S frames.
     */
    public int getReceiveSequenceNumber()
    {
        return getMessage().getInt(N_R);
    }

    /**
     * Send sequence number N(S) for I frames.
     */
    public int getSendSequenceNumber()
    {
        return getMessage().getInt(N_S);
    }

    /**
     * Poll / end flag
     */
    public boolean isPollEnd()
    {
        return getMessage().get(P_E);
    }

    /**
     * Number of information octets.
     */
    public int getInformationLength()
    {
        return Math.max(0, getOctetCount() - HEADER_AND_FCS_OCTETS);
    }

    /**
     * Information octets as hex
     */
    public String getInformationHex()
    {
        return toHex(3, 3 + getInformationLength());
    }

    /**
     * Creates a string builder with the address and command
     */
    protected StringBuilder getFrameBuilder()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(getCommand()).append(" ADDR:").append(getAddressDescription());
        return sb;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }
}
