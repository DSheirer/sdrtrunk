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

package io.github.dsheirer.module.decode.edacs;

import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.module.decode.nbfm.NBFMDecoderState;
import io.github.dsheirer.protocol.Protocol;

/**
 * Decoder state for an EDACS analog traffic channel.
 *
 * An analog working channel carries no talkgroup or radio identifiers, so the identifiers from the control channel
 * assignment are the only ones the call has.  The channel state sends them to this decoder state when the traffic
 * channel starts, and they apply until the channel is torn down.  The analog decoder state removes the user
 * identifiers each time the squelch is closed, which is the case from the start of the channel until the first audio,
 * so the TO and FROM of the call would be gone before the call event is created.  They are kept here instead.
 */
public class EDACSAnalogTrafficDecoderState extends NBFMDecoderState
{
    /**
     * Constructs an instance
     * @param channelName of the traffic channel
     * @param decodeConfig for the NBFM decoder
     */
    public EDACSAnalogTrafficDecoderState(String channelName, DecodeConfigNBFM decodeConfig)
    {
        super(channelName, decodeConfig);
    }

    /**
     * The talkgroup of the call is the one from the assignment.  The talkgroup of the NBFM configuration is not used,
     * or it would replace the talkgroup of the call each time the squelch opens.
     */
    @Override
    protected Identifier getTalkgroupIdentifier()
    {
        return null;
    }

    @Override
    protected Protocol getProtocol()
    {
        return Protocol.EDACS;
    }

    /**
     * Keeps the user identifiers from the assignment.  A new call gets a new traffic channel and decoder state.
     */
    @Override
    protected void resetState()
    {
    }
}
