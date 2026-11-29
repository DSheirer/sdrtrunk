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

package io.github.dsheirer.module.decode.edacs.message.ea;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;

/**
 * Site ID and area of an Extended Addressing site.
 */
public class SiteId extends EDACSExtendedAddressingMessage
{
    private static final FragmentedIntField SITE = FragmentedIntField.of(13, 14, 15, 23, 24, 25, 26, 27);
    private static final IntField AREA = IntField.length7(16);

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public SiteId(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.SITE_ID;
    }

    /**
     * Site ID
     */
    public int getSite()
    {
        return getMessage().getInt(SITE);
    }

    /**
     * Area
     */
    public int getArea()
    {
        return getMessage().getInt(AREA);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" SITE:").append(getSite());
        sb.append(" AREA:").append(getArea());
        return sb.toString();
    }
}
