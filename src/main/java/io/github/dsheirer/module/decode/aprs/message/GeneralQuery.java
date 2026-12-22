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

package io.github.dsheirer.module.decode.aprs.message;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.map.GeoPosition;

/**
 * Query to all stations, for example ?APRS?, ?IGATE? or ?WX?.  The query can be followed by a target footprint (decimal
 * latitude, longitude and radius in miles), so that only the stations inside of it respond.
 */
public class GeneralQuery extends APRSMessage
{
    private static final String NUMBER = "[+-]?(\\d{1,3}\\.?\\d*|\\.\\d+)";
    private final String mQuery;
    private GeoPosition mTarget;
    private double mRadius;

    /**
     * Constructs an instance
     */
    public GeneralQuery(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
        int end = getInformation().indexOf('?', CONTENT_START);
        mQuery = end >= 0 ? getInformation().getText(CONTENT_START, end) : getInformation().getText(CONTENT_START);
        String[] target = end >= 0 ? getInformation().getText(end + 1).trim().split(",", -1) : new String[0];

        if(target.length == 3 && target[0].trim().matches(NUMBER) && target[1].trim().matches(NUMBER) &&
            target[2].trim().matches("\\d{1,5}"))
        {
            double latitude = Double.parseDouble(target[0].trim());
            double longitude = Double.parseDouble(target[1].trim());

            if(Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180)
            {
                mTarget = new GeoPosition(latitude, longitude);
                mRadius = Double.parseDouble(target[2].trim());
            }
        }
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.QUERY;
    }

    /**
     * Query type
     */
    public String getQuery()
    {
        return mQuery;
    }

    /**
     * Center of the target footprint, or null
     */
    public GeoPosition getTarget()
    {
        return mTarget;
    }

    /**
     * Radius of the target footprint in miles
     */
    public double getRadius()
    {
        return mRadius;
    }

    @Override
    public String getDetails()
    {
        return getQuery() + (mTarget != null ? " WITHIN " + (int)getRadius() + " MILES OF " +
            ILocatedMessage.format(mTarget) : "");
    }
}
