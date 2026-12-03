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

/**
 * Base message for a voice call that is assigned to a working channel.
 */
public abstract class VoiceChannelGrant extends EDACSExtendedAddressingMessage
{
    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    protected VoiceChannelGrant(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    /**
     * Logical channel number (LCN) of the working channel.  Values above 25 are call status values.
     */
    public abstract int getLcn();

    /**
     * Indicates if the call is digital voice (ProVoice) or analog voice.
     */
    public abstract boolean isDigital();

    /**
     * Indicates if this is an update for a call in progress or the assignment that starts the call.
     */
    public abstract boolean isUpdate();

    /**
     * Indicates if this message assigns the call to a working channel that can be followed.
     */
    public boolean hasVoiceChannel()
    {
        return isChannel(getLcn());
    }
}
