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

/**
 * Item report: the position of a named item that the source station reports.  An item is an object without a timestamp,
 * with a name of three to nine characters.
 */
public class ItemReport extends LocationReport
{
    private static final int MINIMUM_NAME_LENGTH = 3;
    private static final int MAXIMUM_NAME_LENGTH = 9;
    private final int mNameEnd;

    /**
     * Constructs an instance
     */
    public ItemReport(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
        int end = CONTENT_START + MINIMUM_NAME_LENGTH;

        while(end < CONTENT_START + MAXIMUM_NAME_LENGTH && !getInformation().is(end, '!') &&
            !getInformation().is(end, '_'))
        {
            end++;
        }

        mNameEnd = end;
        parsePosition(mNameEnd + 1);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.ITEM;
    }

    /**
     * Item name
     */
    public String getName()
    {
        return getInformation().getText(CONTENT_START, mNameEnd);
    }

    /**
     * Indicates if the item is live (true), or killed (false) which removes it from the map
     */
    public boolean isLive()
    {
        return getInformation().is(mNameEnd, '!');
    }

    @Override
    public String getLocatedName()
    {
        return getName();
    }

    @Override
    public String getDetails()
    {
        return "NAME:" + getName() + (isLive() ? "" : " (KILLED)") + " " + super.getDetails();
    }
}
