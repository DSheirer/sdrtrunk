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

package io.github.dsheirer.module.decode.ysf.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import java.util.Collections;
import java.util.List;

/**
 * Frame that can't be decoded: the frame information channel (FICH) failed error correction and couldn't be
 * predicted, or the frame is a test frame.  The message carries the raw 920-bit frame payload.
 */
public class UnknownFrame extends YSFMessage
{
    /**
     * Constructs an instance
     * @param message with the frame payload
     * @param frameInformation from the frame, possibly invalid
     * @param timestamp of the frame
     */
    public UnknownFrame(CorrectedBinaryMessage message, FrameInformation frameInformation, long timestamp)
    {
        super(message, frameInformation, timestamp, frameInformation != null && frameInformation.isValid());
    }

    @Override
    public YSFMessageType getMessageType()
    {
        return YSFMessageType.UNKNOWN;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();

        if(getFrameInformation() != null && getFrameInformation().isValid())
        {
            sb.append(getFrameInformation().getSummary()).append(" ");
        }
        else
        {
            sb.append("[FICH-ERROR] ");
        }

        return sb.append("FRAME:").append(getMessage().toHexString()).toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }
}
