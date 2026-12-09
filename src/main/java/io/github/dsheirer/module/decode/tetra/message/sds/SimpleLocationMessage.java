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
 * Simple location system message (EN 300 392-2 clause 29.5.5).  Location coding scheme zero carries NMEA 0183 text.
 */
public class SimpleLocationMessage extends SdsMessage implements ISdsLocation
{
    private static final IntField LOCATION_CODING_SCHEME = IntField.range(8, 15);
    private static final int DATA_START = 16;

    public SimpleLocationMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getLocationCodingScheme()
    {
        return getInt(LOCATION_CODING_SCHEME);
    }

    @Override
    public String getText()
    {
        return getLocationCodingScheme() == 0 ? SdsTextDecoder.decode(getMessage(), DATA_START, 1) : null;
    }

    /**
     * Position from the NMEA sentences, or null
     */
    public NmeaPosition getPosition()
    {
        return NmeaPosition.parse(getText());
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
        return hasPosition() ? getPosition().summary("SIMPLE LOCATION") : getDescription();
    }

    @Override
    public String getPduName()
    {
        return "SDS SIMPLE LOCATION";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" CODING SCHEME:").append(getLocationCodingScheme()).append(' ')
            .append(getText() != null ? getText().trim() : toHex(DATA_START, length() - DATA_START));
    }
}
