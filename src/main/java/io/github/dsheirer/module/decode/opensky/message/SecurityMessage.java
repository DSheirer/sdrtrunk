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
import io.github.dsheirer.bits.IntField;
import java.util.Optional;

/**
 * Segment of a message of the key exchange that the network starts when a unit's data link starts, as in CDPD.  The
 * type of the message follows the protocol octet of its first segment.  The keys that have been observed are zeros,
 * which suggests that the data isn't encrypted.  A confirmation, with the result of the exchange, hasn't been observed
 * in recordings.
 */
public class SecurityMessage extends LinkMessage
{
    static final int PROTOCOL_ID = 1;
    private static final int MORE_SEGMENTS = 0;
    private static final IntField PROTOCOL = IntField.length4(4);
    private static final IntField TYPE = IntField.length8(8);
    private static final int CONFIRMATION = 4;
    private static final IntField RESULT = IntField.length8(16);
    //A successful confirmation has one more parameter, after the result
    private static final IntField PARAMETER = IntField.length8(24);
    private static final int AUTHENTICATION = 0x7B;
    private static final IntField PARAMETER_LENGTH = IntField.length8(32);
    private static final int AUTHENTICATION_OCTETS = 16;
    private static final int FAILURE_OCTETS = 3;
    private static final int SUCCESS_OCTETS = 5 + AUTHENTICATION_OCTETS;
    //After the protocol octet, and the three octets that start the first segment
    private static final int FIRST_CONTENT = 32;
    private static final int LAST_CONTENT = 8;

    SecurityMessage(CorrectedBinaryMessage message)
    {
        super(message);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        //Bit 1 is set in both segments, and clear in registration messages
        return getOctets(message) > 1 && message.get(1) && message.getInt(PROTOCOL) == PROTOCOL_ID;
    }

    /**
     * Indicates that another segment follows
     */
    public boolean hasMoreSegments()
    {
        return getMessage().get(MORE_SEGMENTS);
    }

    /**
     * Indicates that the content is zeros
     */
    public boolean isEmpty()
    {
        return getMessage().nextSetBit(hasMoreSegments() ? FIRST_CONTENT : LAST_CONTENT) < 0;
    }

    /**
     * Indicates that this is a complete confirmation.  A last segment doesn't show that it continues another segment,
     * so the length and the parameter are checked too.
     */
    private boolean isConfirmation()
    {
        if(hasMoreSegments() || getOctets(getMessage()) < FAILURE_OCTETS || getMessage().getInt(TYPE) != CONFIRMATION)
        {
            return false;
        }

        if(getMessage().getInt(RESULT) != SecurityResult.AUTHENTIC.getCode())
        {
            return getOctets(getMessage()) == FAILURE_OCTETS;
        }

        return getOctets(getMessage()) == SUCCESS_OCTETS && getMessage().getInt(PARAMETER) == AUTHENTICATION &&
            getMessage().getInt(PARAMETER_LENGTH) == AUTHENTICATION_OCTETS;
    }

    /**
     * Raw result of the key exchange, or -1 when this isn't a confirmation
     */
    public int getResultCode()
    {
        return isConfirmation() ? getMessage().getInt(RESULT) : -1;
    }

    /**
     * Candidate meaning of the result, or empty when this isn't a confirmation
     */
    public Optional<SecurityResult> getResult()
    {
        return isConfirmation() ? Optional.of(SecurityResult.fromValue(getResultCode())) : Optional.empty();
    }

    @Override
    public String toString()
    {
        Optional<SecurityResult> result = getResult();

        if(result.isPresent())
        {
            return "SECURITY KEY EXCHANGE RESULT:" + (result.get() == SecurityResult.UNKNOWN ?
                "UNKNOWN(" + getResultCode() + ")" : result.get());
        }

        return "SECURITY " + (hasMoreSegments() ? "FIRST" : "LAST") + " SEGMENT" +
            (isEmpty() ? " NO KEYS" : " HAS CONTENT");
    }
}
