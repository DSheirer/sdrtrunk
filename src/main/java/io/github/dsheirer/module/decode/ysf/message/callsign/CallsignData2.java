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
 * Callsign data 2 (CSD2): repeater downlink and uplink callsigns.  Spaces when the transmission is direct.  Carried
 * by header and terminator frames, frame 1 of V/D mode type 1 and data full rate communication frames.
 */
public class CallsignData2 extends YSFMessage
{
    private static final int DOWNLINK_CALLSIGN = OCTET_0;
    private static final int UPLINK_CALLSIGN = OCTET_10;

    /**
     * Constructs an instance
     * @param message with the dewhitened data channel unit
     * @param frameInformation from the frame
     * @param timestamp of the frame
     * @param valid true if the unit passed the CRC check
     */
    public CallsignData2(CorrectedBinaryMessage message, FrameInformation frameInformation, long timestamp, boolean valid)
    {
        super(message, frameInformation, timestamp, valid);
    }

    @Override
    public YSFMessageType getMessageType()
    {
        return YSFMessageType.CALLSIGN_DATA_2;
    }

    /**
     * Repeater downlink station callsign
     */
    public String getDownlinkCallsign()
    {
        return getText(DOWNLINK_CALLSIGN, CALLSIGN_LENGTH);
    }

    /**
     * Repeater uplink station callsign
     */
    public String getUplinkCallsign()
    {
        return getText(UPLINK_CALLSIGN, CALLSIGN_LENGTH);
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append("CSD2 DOWNLINK:").append(getDownlinkCallsign()).append(" UPLINK:")
            .append(getUplinkCallsign()).toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }
}
