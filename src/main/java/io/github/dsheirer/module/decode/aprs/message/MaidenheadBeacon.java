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
import io.github.dsheirer.module.decode.aprs.message.component.MaidenheadLocator;

/**
 * Maidenhead grid locator beacon (obsolete): [IO91SX] followed by a comment.
 */
public class MaidenheadBeacon extends APRSMessage implements ILocatedMessage
{
    private final MaidenheadLocator mLocator;

    /**
     * Constructs an instance
     */
    public MaidenheadBeacon(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
        mLocator = new MaidenheadLocator(getInformation(), CONTENT_START);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.MAIDENHEAD_BEACON;
    }

    /**
     * Maidenhead locator
     */
    public MaidenheadLocator getLocator()
    {
        return mLocator;
    }

    /**
     * Comment
     */
    public String getComment()
    {
        int end = getInformation().indexOf(']', CONTENT_START);
        return end > 0 ? getInformation().getText(end + 1) : "";
    }

    @Override
    public boolean hasPosition()
    {
        return mLocator.isValid();
    }

    @Override
    public GeoPosition getGeoPosition()
    {
        return hasPosition() ? mLocator.getGeoPosition() : null;
    }

    @Override
    public String getDetails()
    {
        return hasPosition() ? "GRID:" + mLocator + " " + getComment() : "INVALID GRID LOCATOR";
    }
}
