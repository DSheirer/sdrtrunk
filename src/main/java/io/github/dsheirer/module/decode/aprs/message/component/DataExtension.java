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

package io.github.dsheirer.module.decode.aprs.message.component;

import io.github.dsheirer.module.decode.aprs.message.InformationField;

/**
 * Data extension: seven octets that can follow a position.
 */
public abstract class DataExtension
{
    /**
     * Length of a data extension in octets
     */
    public static final int LENGTH = 7;
    private final InformationField mInformation;
    private final int mStart;

    /**
     * Constructs an instance
     * @param information field
     * @param start octet of the data extension
     */
    protected DataExtension(InformationField information, int start)
    {
        mInformation = information;
        mStart = start;
    }

    /**
     * Creates the data extension that the content indicates
     * @param information field
     * @param start octet following the position
     * @param symbol of the position
     * @return data extension or null if there isn't one
     */
    public static DataExtension create(InformationField information, int start, APRSSymbol symbol)
    {
        DataExtension extension;

        if(symbol.isArea())
        {
            extension = new AreaDescriptor(information, start);
        }
        else if(information.startsWith("PHG", start))
        {
            extension = new PowerHeightGain(information, start);
        }
        else if(information.startsWith("RNG", start))
        {
            extension = new RadioRange(information, start);
        }
        else if(information.startsWith("DFS", start))
        {
            extension = new SignalStrength(information, start);
        }
        else
        {
            extension = new CourseSpeed(information, start);
        }

        return extension.isValid() ? extension : null;
    }

    protected InformationField getInformation()
    {
        return mInformation;
    }

    protected int getStart()
    {
        return mStart;
    }

    /**
     * Indicates if the content is valid for this type of data extension
     */
    public abstract boolean isValid();
}
