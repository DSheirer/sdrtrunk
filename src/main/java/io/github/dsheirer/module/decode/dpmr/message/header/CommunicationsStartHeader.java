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

package io.github.dsheirer.module.decode.dpmr.message.header;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;

/**
 * Communications_Start header (MT = 0, clause 5.2.1): starts a traffic channel transmission item; a payload superframe follows.  Powersave (wake-up) headers (MI_TYPE = 7) precede the normal header.
 */
public class CommunicationsStartHeader extends HeaderMessage
{

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     */
    public CommunicationsStartHeader(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.COMMUNICATIONS_START;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getHeaderBuilder();
        appendCommon(sb);
        if(getMessageInformationType() != 0 && !isPowersave())
        {
            sb.append(" MI:").append(getMessageInformationType()).append("/").append(getMessageDetail());
        }
        return sb.toString();
    }
}
