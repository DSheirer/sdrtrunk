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

package io.github.dsheirer.module.decode.tetra.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.message.Message;
import io.github.dsheirer.module.decode.tetra.identifier.TetraRadioIdentifier;
import io.github.dsheirer.protocol.Protocol;
import java.util.ArrayList;
import java.util.List;

/**
 * Base class for all TETRA messages.  The binary message starts at the first bit of the PDU and subclasses describe
 * their fields as static IntField (or FragmentedIntField) values.
 */
public abstract class TetraMessage extends Message
{
    private final CorrectedBinaryMessage mMessage;
    private final TetraContext mContext;
    private boolean mValid = true;
    private List<Identifier> mIdentifiers;

    protected TetraMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(context.timestamp());
        mMessage = message;
        mContext = context;
    }

    public CorrectedBinaryMessage getMessage()
    {
        return mMessage;
    }

    public TetraContext getContext()
    {
        return mContext;
    }

    @Override
    public int getTimeslot()
    {
        return mContext.timeslot();
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.TETRA;
    }

    @Override
    public boolean isValid()
    {
        return mValid;
    }

    protected void setValid(boolean valid)
    {
        mValid = valid;
    }

    /**
     * Number of bits in this PDU
     */
    public int length()
    {
        return mMessage.size();
    }

    /**
     * Integer value of the field
     */
    protected int getInt(IntField field)
    {
        return mMessage.getInt(field);
    }

    /**
     * Integer value of a field whose position is relative to the offset
     */
    protected int getInt(IntField field, int offset)
    {
        return mMessage.getInt(field, offset);
    }

    protected int getInt(FragmentedIntField field)
    {
        return mMessage.getInt(field);
    }

    /**
     * Sub message from the start index (inclusive) to the end of this PDU
     */
    protected CorrectedBinaryMessage getRemainder(int start)
    {
        int begin = Math.min(start, length());
        return mMessage.getSubMessage(begin, length());
    }

    /**
     * Hexadecimal representation of the bits in the range
     */
    protected String toHex(int start, int length)
    {
        StringBuilder sb = new StringBuilder();

        for(int x = start; x < start + length && x < length(); x += 4)
        {
            int nibble = 0;

            for(int y = 0; y < 4; y++)
            {
                nibble = (nibble << 1) | (x + y < start + length && mMessage.get(x + y) ? 1 : 0);
            }

            sb.append(Integer.toHexString(nibble).toUpperCase());
        }

        return sb.toString();
    }

    /**
     * Adds the identifiers from this message.  The default adds the MAC layer address as the TO radio; subclasses
     * override to provide identifiers with their actual type and role.
     */
    protected void addIdentifiers(List<Identifier> identifiers)
    {
        TetraAddress address = mContext.address();

        if(address.hasSsi())
        {
            identifiers.add(new TetraRadioIdentifier(address.ssi(), 0, 0, Role.TO));
        }
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            List<Identifier> identifiers = new ArrayList<>();
            addIdentifiers(identifiers);
            mIdentifiers = identifiers;
        }

        return mIdentifiers;
    }

    /**
     * Name of the PDU
     */
    public abstract String getPduName();

    /**
     * Appends the content of the PDU to the text representation
     */
    protected void describe(StringBuilder sb)
    {
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();
        sb.append("TS").append(getTimeslot()).append(" FN").append(mContext.frame()).append(' ');

        if(!isValid())
        {
            sb.append("[INVALID] ");
        }

        sb.append(getPduName());

        if(mContext.address().type() != TetraAddress.AddressType.NONE)
        {
            sb.append(' ').append(mContext.address());
        }

        if(mContext.isEncrypted())
        {
            sb.append(" ENCRYPTED");
        }

        try
        {
            describe(sb);
        }
        catch(Exception e)
        {
            sb.append(" [PARSE ERROR ").append(e.getClass().getSimpleName()).append(']');
        }

        return sb.toString();
    }
}
