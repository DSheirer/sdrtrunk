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

package io.github.dsheirer.module.decode.ysf.message.callsign;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.ysf.message.FrameInformation;
import io.github.dsheirer.module.decode.ysf.message.YSFMessage;
import io.github.dsheirer.module.decode.ysf.message.YSFMessageType;
import java.util.Collections;
import java.util.List;

/**
 * V/D mode type 2 downlink: repeater downlink station callsign (frame 2).
 */
public class Downlink extends YSFMessage
{
    private static final int CALLSIGN = OCTET_0;

    /**
     * Constructs an instance
     * @param message with the dewhitened data channel unit
     * @param frameInformation from the frame
     * @param timestamp of the frame
     * @param valid true if the unit passed the CRC check
     */
    public Downlink(CorrectedBinaryMessage message, FrameInformation frameInformation, long timestamp, boolean valid)
    {
        super(message, frameInformation, timestamp, valid);
    }

    @Override
    public YSFMessageType getMessageType()
    {
        return YSFMessageType.DOWNLINK;
    }

    /**
     * Callsign field text, blank for a direct transmission.
     */
    public String getDownlinkCallsign()
    {
        return getText(CALLSIGN, CALLSIGN_LENGTH);
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append("DOWNLINK:").append(getDownlinkCallsign()).toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }
}
