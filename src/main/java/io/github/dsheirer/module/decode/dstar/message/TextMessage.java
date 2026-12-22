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

package io.github.dsheirer.module.decode.dstar.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import java.nio.ByteOrder;

/**
 * 20 character text message from the slow data.  The radio repeats it during the transmission.  It has no error
 * detection.
 */
public class TextMessage extends DSTARMessage
{
    private final String mText;

    /**
     * Constructs an instance
     * @param data characters
     * @param timestamp of the final part of the message
     */
    public TextMessage(byte[] data, long timestamp)
    {
        super(CorrectedBinaryMessage.from(data, ByteOrder.LITTLE_ENDIAN), timestamp, true);
        mText = toText(data, 0, data.length).strip();
    }

    @Override
    public DSTARMessageType getMessageType()
    {
        return DSTARMessageType.TEXT;
    }

    /**
     * Message text, without leading or trailing spaces
     */
    public String getText()
    {
        return mText;
    }

    @Override
    public String toString()
    {
        return "TEXT:" + mText;
    }
}
