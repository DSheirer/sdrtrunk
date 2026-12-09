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


package io.github.dsheirer.module.decode.tetra.message.sds;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * Location system SDS-TRANSFER (EN 300 392-2 clause 29.5.6, protocol identifier 0x83).  The user data is the location
 * system coding scheme (8 bits) followed by the location data: NMEA 0183 text for coding scheme 0, RTCM SC-104 for
 * coding scheme 1, or application defined data.
 */
public class LocationSystemTransfer extends SdsTransfer implements ISdsLocation
{
    public static final int CODING_SCHEME_NMEA = 0;
    public static final int CODING_SCHEME_RTCM = 1;
    private static final IntField CODING_SCHEME = IntField.range(0, 7);
    private NmeaPosition mPosition;
    private boolean mParsed;

    public LocationSystemTransfer(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    /**
     * Location system coding scheme, or -1 if the user data is too short
     */
    public int getCodingScheme()
    {
        return getUserDataStart() + 8 <= length() ? getInt(CODING_SCHEME, getUserDataStart()) : -1;
    }

    /**
     * NMEA text for coding scheme 0, otherwise null
     */
    @Override
    public String getText()
    {
        return getCodingScheme() == CODING_SCHEME_NMEA ?
            SdsTextDecoder.decode(getMessage(), getUserDataStart() + 8, 1) : null;
    }

    public NmeaPosition getPosition()
    {
        if(!mParsed)
        {
            mPosition = NmeaPosition.parse(getText());
            mParsed = true;
        }

        return mPosition;
    }

    @Override
    public boolean hasPosition()
    {
        return getPosition() != null;
    }

    @Override
    public double getLatitude()
    {
        return hasPosition() ? getPosition().latitude() : 0;
    }

    @Override
    public double getLongitude()
    {
        return hasPosition() ? getPosition().longitude() : 0;
    }

    @Override
    public Double getSpeed()
    {
        return hasPosition() ? getPosition().speed() : null;
    }

    @Override
    public Double getHeading()
    {
        return hasPosition() ? getPosition().heading() : null;
    }

    @Override
    public String getLocationSummary()
    {
        if(hasPosition())
        {
            return getPosition().summary("LOCATION SYSTEM");
        }

        return "LOCATION SYSTEM " + codingSchemeLabel() + " NO POSITION";
    }

    private String codingSchemeLabel()
    {
        int scheme = getCodingScheme();

        return switch(scheme)
        {
            case CODING_SCHEME_NMEA -> "NMEA";
            case CODING_SCHEME_RTCM -> "RTCM SC-104";
            default -> scheme >= 0x80 && scheme < 0xFF ? "USER SCHEME " + scheme : "RESERVED SCHEME " + scheme;
        };
    }

    @Override
    public String getPduName()
    {
        return "SDS-TRANSFER LOCATION SYSTEM";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" REFERENCE:").append(getMessageReference()).append(' ').append(codingSchemeLabel());
        String text = getText();
        int dataStart = getUserDataStart() + 8;

        if(text != null)
        {
            sb.append(' ').append(text.trim());
        }
        else if(dataStart < length())
        {
            sb.append(" DATA:").append(toHex(dataStart, length() - dataStart));
        }
    }
}
