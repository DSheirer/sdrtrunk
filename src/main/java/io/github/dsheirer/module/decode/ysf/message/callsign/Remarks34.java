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
 * V/D mode type 2 remarks 3 and 4 (frame 5): VoIP (relay) station ID and the source station radio ID.
 */
public class Remarks34 extends YSFMessage
{
    private static final int VOIP_STATION_ID = OCTET_0;
    private static final int SOURCE_RADIO_ID = OCTET_5;

    /**
     * Constructs an instance
     * @param message with the dewhitened data channel unit
     * @param frameInformation from the frame
     * @param timestamp of the frame
     * @param valid true if the unit passed the CRC check
     */
    public Remarks34(CorrectedBinaryMessage message, FrameInformation frameInformation, long timestamp, boolean valid)
    {
        super(message, frameInformation, timestamp, valid);
    }

    @Override
    public YSFMessageType getMessageType()
    {
        return YSFMessageType.REMARKS_3_4;
    }

    /**
     * Remarks 3: VoIP station (relay system) ID
     */
    public String getVoIPStationId()
    {
        return getText(VOIP_STATION_ID, RADIO_ID_LENGTH);
    }

    /**
     * Remarks 4: radio ID of the source station
     */
    public String getSourceRadioId()
    {
        return getText(SOURCE_RADIO_ID, RADIO_ID_LENGTH);
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append("REMARKS SOURCE RADIO ID:").append(getSourceRadioId())
            .append(" VOIP STATION ID:").append(getVoIPStationId()).toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }
}
