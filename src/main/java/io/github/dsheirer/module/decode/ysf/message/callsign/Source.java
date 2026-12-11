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
import java.util.Collections;
import java.util.List;

/**
 * V/D mode type 2 source (frame 1): source station callsign.
 */
public class Source extends YSFMessage
{
    private static final int SOURCE_CALLSIGN = OCTET_0;

    private YSFCallsignIdentifier mSource;

    /**
     * Constructs an instance
     * @param message with the dewhitened data channel unit
     * @param frameInformation from the frame
     * @param timestamp of the frame
     * @param valid true if the unit passed the CRC check
     */
    public Source(CorrectedBinaryMessage message, FrameInformation frameInformation, long timestamp, boolean valid)
    {
        super(message, frameInformation, timestamp, valid);
    }

    @Override
    public YSFMessageType getMessageType()
    {
        return YSFMessageType.SOURCE;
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

    @Override
    public String toString()
    {
        return getMessageBuilder().append("SOURCE:").append(getSourceCallsign()).toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return getSource().isValid() ? List.of(getSource()) : Collections.emptyList();
    }
}
