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
package io.github.dsheirer.module.decode.opensky.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import java.util.StringJoiner;

/**
 * Information of a frame reject (FRMR): the control field of the rejected frame, the sequence state of the sender, and the
 * reasons, in the format of the ISDN link access protocol (LAPD).  One has been observed, for an acknowledgement with a
 * receive sequence number that was no longer valid.
 */
public class FrameReject extends LinkMessage
{
    private static final int LENGTH = 5;
    private static final int INVALID_CONTROL = 1;
    private static final int INVALID_INFORMATION = 2;
    private static final int TOO_LONG = 4;
    private static final int INVALID_RECEIVE_SEQUENCE = 8;

    private FrameReject(CorrectedBinaryMessage message)
    {
        super(message);
    }

    /**
     * Creates the message
     * @param message with the information field
     * @return frame reject, or an unknown message if the length is wrong
     */
    static LinkMessage create(CorrectedBinaryMessage message)
    {
        return getOctets(message) == LENGTH ? new FrameReject(message) : new UnknownLinkMessage(message);
    }

    /** Control field of the rejected frame, two octets.  The second is zero for an unnumbered frame. */
    public int getRejectedControl()
    {
        return getOctet(getMessage(), 0) << 8 | getOctet(getMessage(), 1);
    }

    /** Next frame that the sender of the reject sends */
    public int getSendSequence()
    {
        return getOctet(getMessage(), 2) >>> 1;
    }

    /** Next frame that the sender of the reject expects */
    public int getReceiveSequence()
    {
        return getOctet(getMessage(), 3) >>> 1;
    }

    public boolean isInvalidReceiveSequence()
    {
        return hasReason(INVALID_RECEIVE_SEQUENCE);
    }

    private boolean hasReason(int reason)
    {
        return (getOctet(getMessage(), 4) & reason) != 0;
    }

    @Override
    public String toString()
    {
        StringJoiner reasons = new StringJoiner(", ");

        if(hasReason(INVALID_CONTROL))
        {
            reasons.add("INVALID CONTROL FIELD");
        }

        if(hasReason(INVALID_INFORMATION))
        {
            reasons.add("INFORMATION NOT PERMITTED");
        }

        if(hasReason(TOO_LONG))
        {
            reasons.add("INFORMATION TOO LONG");
        }

        if(isInvalidReceiveSequence())
        {
            reasons.add("INVALID NR");
        }

        return String.format("FRAME REJECT CONTROL:%04X NEXT NS:%d NEXT NR:%d REASON:%s", getRejectedControl(),
            getSendSequence(), getReceiveSequence(), reasons.length() == 0 ? "NONE" : reasons.toString());
    }
}
