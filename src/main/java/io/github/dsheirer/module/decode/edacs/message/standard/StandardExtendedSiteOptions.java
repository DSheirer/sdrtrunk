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

package io.github.dsheirer.module.decode.edacs.message.standard;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;

/**
 * Extended site options (TSB 69.3 6.2.4.13).
 */
public class StandardExtendedSiteOptions extends EDACSStandardMessage
{
    private static final IntField NUMBER = IntField.length3(12);
    private static final IntField DATA = IntField.range(15, 27);

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public StandardExtendedSiteOptions(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.EXTENDED_SITE_OPTIONS;
    }

    /**
     * Number of the options message
     */
    public int getNumber()
    {
        return getMessage().getInt(NUMBER);
    }

    /**
     * Options, 13 bits
     */
    public int getData()
    {
        return getMessage().getInt(DATA);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" NUMBER:").append(getNumber());
        sb.append(" DATA:").append(String.format("%04X", getData()));
        return sb.toString();
    }
}
