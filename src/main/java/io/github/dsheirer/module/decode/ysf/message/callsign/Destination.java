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
import io.github.dsheirer.module.decode.ysf.identifier.YSFCallsignIdentifier;
import io.github.dsheirer.module.decode.ysf.message.CallMode;
import java.util.Collections;
import java.util.List;

/**
 * V/D mode type 2 destination (frame 0): destination callsign, or the destination radio ID followed by the source
 * radio ID in radio ID call mode.
 */
public class Destination extends YSFMessage
{
    private static final int DESTINATION_CALLSIGN = OCTET_0;
    private static final int DESTINATION_RADIO_ID = OCTET_0;
    private static final int SOURCE_RADIO_ID = OCTET_5;

    private YSFCallsignIdentifier mDestination;

    /**
     * Constructs an instance
     * @param message with the dewhitened data channel unit
     * @param frameInformation from the frame
     * @param timestamp of the frame
     * @param valid true if the unit passed the CRC check
     */
    public Destination(CorrectedBinaryMessage message, FrameInformation frameInformation, long timestamp, boolean valid)
    {
        super(message, frameInformation, timestamp, valid);
    }

    @Override
    public YSFMessageType getMessageType()
    {
        return YSFMessageType.DESTINATION;
    }

    /**
     * Indicates if the field carries radio IDs (radio ID call mode) instead of a callsign.
     */
    public boolean hasRadioIds()
    {
        return getFrameInformation().getCallMode() == CallMode.RADIO_ID;
    }

    /**
     * Destination callsign field text.
     */
    public String getDestinationCallsign()
    {
        return getText(DESTINATION_CALLSIGN, CALLSIGN_LENGTH);
    }

    /**
     * Destination radio ID, in radio ID call mode.
     */
    public String getDestinationRadioId()
    {
        return getText(DESTINATION_RADIO_ID, RADIO_ID_LENGTH);
    }

    /**
     * Source radio ID, in radio ID call mode.
     */
    public String getSourceRadioId()
    {
        return getText(SOURCE_RADIO_ID, RADIO_ID_LENGTH);
    }

    /**
     * Destination (TO) callsign identifier, or null when the destination is all stations or the field carries radio IDs.
     */
    public YSFCallsignIdentifier getDestination()
    {
        if(mDestination == null && !hasRadioIds() && !isAllStations(getDestinationCallsign()))
        {
            mDestination = YSFCallsignIdentifier.createTo(getDestinationCallsign());
        }

        return mDestination;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();

        if(hasRadioIds())
        {
            sb.append("DESTINATION RADIO ID:").append(getDestinationRadioId());
            sb.append(" SOURCE RADIO ID:").append(getSourceRadioId());
        }
        else
        {
            sb.append("DESTINATION:").append(getDestinationCallsign());
        }

        return sb.toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return getDestination() != null ? List.of(getDestination()) : Collections.emptyList();
    }
}
