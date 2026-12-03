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

package io.github.dsheirer.module.decode.edacs.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.message.Message;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import io.github.dsheirer.protocol.Protocol;
import java.util.Collections;
import java.util.List;

/**
 * Base EDACS message.
 */
public abstract class EDACSMessage extends Message
{
    private final CorrectedBinaryMessage mMessage;
    private boolean mValid = true;

    /**
     * Constructs an instance
     * @param message with the binary content
     * @param timestamp for the message
     */
    public EDACSMessage(CorrectedBinaryMessage message, long timestamp)
    {
        super(timestamp);
        mMessage = message;
    }

    /**
     * Message type
     */
    public abstract EDACSMessageType getMessageType();

    /**
     * Underlying binary message
     */
    public CorrectedBinaryMessage getMessage()
    {
        return mMessage;
    }

    @Override
    public boolean isValid()
    {
        return mValid;
    }

    /**
     * Sets the valid flag for this message.
     * @param valid true if the message passed error detection.
     */
    protected void setValid(boolean valid)
    {
        mValid = valid;
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.EDACS;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }
}
