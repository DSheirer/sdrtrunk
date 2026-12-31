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
package io.github.dsheirer.module.decode.opensky;

import io.github.dsheirer.module.decode.opensky.message.TeiAssignment;
import io.github.dsheirer.module.decode.opensky.message.TeiRemoval;
import java.util.HashMap;
import java.util.Map;

/**
 * Detects radios that roam to this channel from the site's other channels, or from another site.
 *
 * A radio keeps its temporary equipment identifier (TEI) and its data link's sequence numbers when it changes channels.
 * It polls the network when it arrives, and the RR response, with the final bit, is usually the first frame that the
 * new channel sends to it: 226 of 242 channel changes on Centerpoint Energy.  The network also answers other polls that
 * way, so the response isn't enough.  Its receive sequence number counts the radio's I frames, and registering, which a
 * radio does at regular intervals, takes two.  When the number has advanced by at least that since this channel last sent
 * a frame to the radio, the radio sent those frames on another channel.
 */
class RoamingDetector
{
    /** Indicates if a frame shows that a radio roamed to this channel */
    enum Roaming
    {
        /** The frame doesn't show it, although the radio could have roamed */
        NONE,
        /** Response to a radio that hasn't had a frame on this channel, so it could also have been here before decoding */
        POSSIBLE,
        /** Response to a radio that sent frames on another channel */
        ROAMED
    }

    private static final int MODULO = 128;
    /** Fewest I frames that a radio sends on another channel */
    private static final int MINIMUM_ADVANCE = 2;
    /** Larger advances are an earlier sequence number, from a frame that is repeated */
    private static final int MAXIMUM_ADVANCE = 119;
    /** Receive sequence number of the last frame that this channel sent to each radio, by TEI */
    private final Map<Integer,Integer> mReceiveSequences = new HashMap<>();

    /**
     * Processes the channel's next frame.
     * @param frame to process
     * @return roaming that the frame shows
     */
    Roaming process(LinkFrame frame)
    {
        int tei = frame.getTei();

        if(tei == LinkFrame.BROADCAST)
        {
            //The network assigns a TEI on the channel that the radio is on, and the sequence numbers start at zero
            if(frame.getMessage() instanceof TeiAssignment assignment)
            {
                mReceiveSequences.put(assignment.getTei(), 0);
            }
            else if(frame.getMessage() instanceof TeiRemoval removal)
            {
                mReceiveSequences.remove(removal.getTei());
            }

            return Roaming.NONE;
        }

        switch(frame.getType())
        {
            //The sequence numbers start again
            case SABME, UA -> mReceiveSequences.put(tei, 0);
            case DISC, DM -> mReceiveSequences.remove(tei);
            default ->
            {
                if(frame.getReceiveSequence() >= 0)
                {
                    Integer previous = mReceiveSequences.put(tei, frame.getReceiveSequence());

                    if(frame.getType() == LinkFrame.Type.RR && frame.isPollFinal() && !frame.isCommandResponse())
                    {
                        return getRoaming(previous, frame.getReceiveSequence());
                    }
                }
            }
        }

        return Roaming.NONE;
    }

    private static Roaming getRoaming(Integer previous, int current)
    {
        if(previous == null)
        {
            return Roaming.POSSIBLE;
        }

        int advance = Math.floorMod(current - previous, MODULO);
        return advance >= MINIMUM_ADVANCE && advance <= MAXIMUM_ADVANCE ? Roaming.ROAMED : Roaming.NONE;
    }
}
