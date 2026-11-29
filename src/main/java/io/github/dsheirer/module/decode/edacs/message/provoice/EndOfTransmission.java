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
 * End of a ProVoice transmission.  The site sends dotting (alternating bits) on the working channel when it drops the
 * channel.  This is the EDACS counterpart of a P25 network commanded call termination.
 */
public class EndOfTransmission extends EDACSProVoiceMessage
{
    /**
     * Number of alternating bits, once voice has been decoded, that is the end of the transmission.  Voice frames and
     * signalling frames do not contain a run this long.
     */
    public static final int DOTTING_LENGTH = 96;

    /**
     * Constructs an instance
     * @param message with the dotting bits
     * @param timestamp for the message
     */
    public EndOfTransmission(CorrectedBinaryMessage message, long timestamp)
    {
        super(message, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.PROVOICE_END_OF_TRANSMISSION;
    }

    @Override
    public String toString()
    {
        return "PROVOICE END OF TRANSMISSION";
    }
}
