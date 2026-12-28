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

package io.github.dsheirer.module.decode.tetrapol.message.tsdu;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolMessage;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolMessageType;
import java.util.Collections;
import java.util.List;

/**
 * Transport service data unit (TSDU) application message (PAS 0001-3-2).  The binary message contains the TSDU octets
 * (in field order) starting with the CODOP operation code octet.  Fields are parsed on demand.
 */
public abstract class Tsdu extends TetrapolMessage
{
    private static final IntField CODOP = IntField.length8(0);
    private final int mLinkAddress;
    private final TetrapolLogicalChannel mChannel;

    /**
     * Constructs an instance
     * @param message containing the TSDU octets in field order
     * @param timestamp of the message
     * @param linkAddress (16 bits: Z, Y, X) from the HDLC frame that carried the TSDU
     * @param channel logical channel that carried the TSDU
     */
    protected Tsdu(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
    {
        super(message, timestamp, true);
        mLinkAddress = linkAddress;
        mChannel = channel;
    }

    /**
     * Operation code
     */
    public int getCodop()
    {
        return getMessage().getInt(CODOP);
    }

    /**
     * TSDU type
     */
    public TsduType getTsduType()
    {
        return TsduType.fromCodop(getCodop());
    }

    /**
     * Link layer address of the HDLC frame that carried the TSDU.
     */
    public int getLinkAddress()
    {
        return mLinkAddress;
    }

    /**
     * Logical channel that carried the TSDU.
     */
    public TetrapolLogicalChannel getChannel()
    {
        return mChannel;
    }

    /**
     * Length of the TSDU in octets.
     */
    public int getLength()
    {
        return getOctetCount();
    }

    /**
     * Indicates if the TSDU contains at least the specified number of octets.
     */
    protected boolean hasOctets(int count)
    {
        return getOctetCount() >= count;
    }

    /**
     * Value of a field when the message is long enough, otherwise 0.
     */
    protected int getIntSafe(IntField field)
    {
        return field.end() < getMessage().size() ? getMessage().getInt(field) : 0;
    }

    @Override
    public TetrapolMessageType getMessageType()
    {
        return getTsduType().getMessageType();
    }

    /**
     * Creates a string builder with the TSDU type
     */
    protected StringBuilder getTsduBuilder()
    {
        StringBuilder sb = getMessageBuilder();
        TsduType type = getTsduType();

        if(type == TsduType.UNKNOWN)
        {
            sb.append("CODOP ").append(String.format("%02X", getCodop()));
        }
        else
        {
            sb.append(type.getLabel());
        }

        return sb;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }
}
