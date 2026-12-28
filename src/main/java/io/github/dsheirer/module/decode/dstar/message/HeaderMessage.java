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

package io.github.dsheirer.module.decode.dstar.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.dstar.identifier.DSTARCallsignIdentifier;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * Radio header: control flags and the callsigns of the source, destination and repeaters.  It's sent once at the start
 * of a transmission, and radios can repeat it in the slow data, for receivers that join late.
 */
public class HeaderMessage extends DSTARMessage
{
    private static final int FLAG_DATA = 0x80;
    private static final int FLAG_REPEATER = 0x40;
    private static final int FLAG_INTERRUPTED = 0x20;
    private static final int FLAG_CONTROL = 0x10;
    private static final int FLAG_URGENT = 0x08;
    private static final int CALLSIGN_LENGTH = 8;
    private static final int SUFFIX_LENGTH = 4;
    private static final int DESTINATION_REPEATER = 3;
    private static final int DEPARTURE_REPEATER = 11;
    private static final int DESTINATION = 19;
    private static final int SOURCE = 27;
    private static final int SOURCE_SUFFIX = 35;
    private final byte[] mData;
    private final boolean mSlowData;

    /**
     * Constructs an instance
     * @param data header bytes, including the CRC
     * @param bitErrors corrected
     * @param timestamp of the header
     * @param valid true if the CRC passed
     * @param slowData true if the header was received in the slow data
     */
    public HeaderMessage(byte[] data, int bitErrors, long timestamp, boolean valid, boolean slowData)
    {
        //Loads the bytes most significant bit first
        super(CorrectedBinaryMessage.from(data, ByteOrder.LITTLE_ENDIAN), timestamp, valid);
        getMessage().setCorrectedBitCount(bitErrors);
        mData = data;
        mSlowData = slowData;
    }

    @Override
    public DSTARMessageType getMessageType()
    {
        return DSTARMessageType.HEADER;
    }

    /**
     * Indicates if the header was received in the slow data of a transmission.
     */
    public boolean isSlowData()
    {
        return mSlowData;
    }

    private boolean hasFlag(int flag)
    {
        return (mData[0] & flag) == flag;
    }

    /**
     * Indicates if the transmission carries data in place of voice.
     */
    public boolean isData()
    {
        return hasFlag(FLAG_DATA);
    }

    /**
     * Indicates if the transmission is through a repeater, otherwise it's direct (simplex).
     */
    public boolean isRepeater()
    {
        return hasFlag(FLAG_REPEATER);
    }

    /**
     * Indicates if this is an urgent (break-in) transmission.
     */
    public boolean isUrgent()
    {
        return hasFlag(FLAG_URGENT);
    }

    private String getField(int offset, int length)
    {
        return toText(mData, offset, length).strip();
    }

    /**
     * RPT2 callsign: the repeater or gateway that the transmission goes to
     */
    public String getDestinationRepeater()
    {
        return getField(DESTINATION_REPEATER, CALLSIGN_LENGTH);
    }

    /**
     * RPT1 callsign: the repeater that the station transmits to
     */
    public String getDepartureRepeater()
    {
        return getField(DEPARTURE_REPEATER, CALLSIGN_LENGTH);
    }

    /**
     * UR callsign: the called station, CQCQCQ for a general call, or a gateway command.
     */
    public DSTARCallsignIdentifier getDestination()
    {
        return DSTARCallsignIdentifier.createTo(getField(DESTINATION, CALLSIGN_LENGTH));
    }

    /**
     * MY callsign: the transmitting station
     */
    public DSTARCallsignIdentifier getSource()
    {
        return DSTARCallsignIdentifier.createFrom(getField(SOURCE, CALLSIGN_LENGTH));
    }

    /**
     * MY callsign suffix: a short note that the operator enters, often the radio model.
     */
    public String getSourceSuffix()
    {
        return getField(SOURCE_SUFFIX, SUFFIX_LENGTH);
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        List<Identifier> identifiers = new ArrayList<>();

        if(isValid())
        {
            if(getSource().isValid())
            {
                identifiers.add(getSource());
            }

            if(getDestination().isValid())
            {
                identifiers.add(getDestination());
            }
        }

        return identifiers;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();

        if(!isValid())
        {
            sb.append("[CRC-ERROR] ");
        }

        sb.append(isSlowData() ? "SLOW DATA HEADER" : "HEADER");
        sb.append(" FM:").append(getSource());

        if(!getSourceSuffix().isEmpty())
        {
            sb.append("/").append(getSourceSuffix());
        }

        sb.append(" TO:").append(getDestination());
        sb.append(" RPT1:").append(getDepartureRepeater());
        sb.append(" RPT2:").append(getDestinationRepeater());
        sb.append(isData() ? " DATA" : " VOICE");
        sb.append(isRepeater() ? " REPEATER" : " DIRECT");

        if(hasFlag(FLAG_INTERRUPTED))
        {
            sb.append(" INTERRUPTED");
        }

        if(hasFlag(FLAG_CONTROL))
        {
            sb.append(" CONTROL");
        }

        if(isUrgent())
        {
            sb.append(" URGENT");
        }

        return sb.append(String.format(" FLAGS:%02X%02X%02X", mData[0], mData[1], mData[2])).toString();
    }
}
