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
import java.util.ArrayList;
import java.util.List;

/**
 * Callsign data 1 (CSD1): destination and source callsigns.  Carried by header and terminator frames, frame 0 of
 * V/D mode type 1 and data full rate communication frames.  In radio ID call mode, the destination callsign field
 * carries the destination radio ID followed by the source radio ID.
 */
public class CallsignData1 extends YSFMessage
{
    private static final int DESTINATION_CALLSIGN = OCTET_0;
    private static final int DESTINATION_RADIO_ID = OCTET_0;
    private static final int SOURCE_RADIO_ID = OCTET_5;
    private static final int SOURCE_CALLSIGN = OCTET_10;

    private YSFCallsignIdentifier mSource;
    private YSFCallsignIdentifier mDestination;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param message with the dewhitened data channel unit
     * @param frameInformation from the frame
     * @param timestamp of the frame
     * @param valid true if the unit passed the CRC check
     */
    public CallsignData1(CorrectedBinaryMessage message, FrameInformation frameInformation, long timestamp, boolean valid)
    {
        super(message, frameInformation, timestamp, valid);
    }

    @Override
    public YSFMessageType getMessageType()
    {
        return YSFMessageType.CALLSIGN_DATA_1;
    }

    /**
     * Indicates if the destination field carries radio IDs (radio ID call mode) instead of a callsign.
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
     * Source callsign field text.
     */
    public String getSourceCallsign()
    {
        return getText(SOURCE_CALLSIGN, CALLSIGN_LENGTH);
    }

    /**
     * Source (FROM) callsign identifier
     */
    public YSFCallsignIdentifier getSource()
    {
        if(mSource == null)
        {
            mSource = YSFCallsignIdentifier.createFrom(getSourceCallsign());
        }

        return mSource;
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
        StringBuilder sb = getMessageBuilder().append("CSD1");
        sb.append(" SOURCE:").append(getSourceCallsign());

        if(hasRadioIds())
        {
            sb.append(" SOURCE RADIO ID:").append(getSourceRadioId());
            sb.append(" DESTINATION RADIO ID:").append(getDestinationRadioId());
        }
        else
        {
            sb.append(" DESTINATION:").append(getDestinationCallsign());
        }

        return sb.toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            List<Identifier> identifiers = new ArrayList<>();

            if(getSource().isValid())
            {
                identifiers.add(getSource());
            }

            if(getDestination() != null)
            {
                identifiers.add(getDestination());
            }

            mIdentifiers = identifiers;
        }

        return mIdentifiers;
    }
}
