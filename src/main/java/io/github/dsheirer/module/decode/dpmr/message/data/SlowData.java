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

package io.github.dsheirer.module.decode.dpmr.message.data;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessage;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;
import java.util.ArrayList;
import java.util.List;

/**
 * User data reassembled from the slow data (SLD) bytes of the control channel (CCH) during a voice + slow data call
 * (clause 5.5.29.1), from the first byte after the previous terminating byte through the terminating byte.
 */
public class SlowData extends DPMRMessage
{
    private final List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param message user data bytes
     * @param timestamp of the final frame
     * @param identifiers of the call (calling and called parties) when known
     */
    public SlowData(CorrectedBinaryMessage message, long timestamp, List<Identifier> identifiers)
    {
        super(message, timestamp, true);
        mIdentifiers = new ArrayList<>(identifiers);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.SLOW_DATA;
    }

    /**
     * User data bytes
     */
    public byte[] getData()
    {
        return getMessage().toByteArray();
    }

    /**
     * User data as text, with non-printable characters shown as a period.
     */
    public String getText()
    {
        StringBuilder sb = new StringBuilder();

        for(byte value : getData())
        {
            int character = value & 0xFF;
            sb.append(character >= 0x20 && character != 0x7F ? (char)character : '.');
        }

        return sb.toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return mIdentifiers;
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append(" TEXT:").append(getText()).append(" HEX:")
            .append(getMessage().toHexString()).toString();
    }
}
