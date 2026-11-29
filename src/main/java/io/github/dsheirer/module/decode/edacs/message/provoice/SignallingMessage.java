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

package io.github.dsheirer.module.decode.edacs.message.provoice;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;

/**
 * EDACS ProVoice frame that does not carry the voice marker.  These frames are sent at the start of a transmission.
 * Their content is not decoded.
 */
public class SignallingMessage extends EDACSProVoiceMessage
{
    /**
     * Constructs an instance
     * @param message with the frame bits, starting at the sync pattern, with the polarity corrected
     * @param timestamp for the message
     */
    public SignallingMessage(CorrectedBinaryMessage message, long timestamp)
    {
        super(message, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.PROVOICE_SIGNALLING;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder("PROVOICE SIGNALLING");
        appendFields(sb);
        return sb.toString();
    }
}
