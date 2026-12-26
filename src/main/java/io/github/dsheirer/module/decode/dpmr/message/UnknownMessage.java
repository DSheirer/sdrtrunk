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

package io.github.dsheirer.module.decode.dpmr.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import java.util.Collections;
import java.util.List;

/**
 * Message that failed error detection or that has an unrecognized type.
 */
public class UnknownMessage extends DPMRMessage
{
    private final String mDescription;

    /**
     * Constructs an instance
     * @param message binary content
     * @param timestamp of the frame
     * @param valid true if the message passed error detection
     * @param description of the frame
     */
    public UnknownMessage(CorrectedBinaryMessage message, long timestamp, boolean valid, String description)
    {
        super(message, timestamp, valid);
        mDescription = description;
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.UNKNOWN;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder().append(" ").append(mDescription);

        if(getMessage() != null)
        {
            sb.append(" ").append(getMessage().toHexString());
        }

        return sb.toString();
    }
}
