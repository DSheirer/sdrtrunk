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
import io.github.dsheirer.bits.IntField;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Base class for layer 3 PDUs that follow the CMCE, MM, SNDCP and MLE encoding rules (EN 300 392-2 annex E):
 * mandatory (type 1) elements, then an O-bit, a presence bit and element for each optional type 2 element, and then
 * (except for MLE) type 3/4 elements, each preceded by an M-bit.
 */
public abstract class TetraLayer3Message extends TetraMessage
{
    private static final IntField TYPE_34_IDENTIFIER = IntField.length4(0);
    private static final IntField TYPE_34_LENGTH = IntField.length11(4);
    private boolean mOptionalParsed;
    private int[] mType2Offsets;
    private List<TetraElement> mElements;
    private int mEndOfElements;

    protected TetraLayer3Message(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    /**
     * Bit index of the O-bit: the end of the mandatory and conditional type 1 elements, or -1 when the PDU does not
     * contain an O-bit.
     */
    protected int getOptionalStart()
    {
        return -1;
    }

    /**
     * Type 2 elements defined for the PDU, in transmission order, each described relative to its start position
     */
    protected IntField[] getType2Fields()
    {
        return new IntField[0];
    }

    /**
     * Width of a type 2 element.  Override for elements that have conditional sub elements.
     * @param index of the element in the type 2 field array
     * @param offset of the start of the element
     */
    protected int getType2Width(int index, int offset)
    {
        return getType2Fields()[index].width();
    }

    /**
     * Indicates if the PDU can contain type 3 and type 4 elements (all layer 3 PDUs other than MLE)
     */
    protected boolean hasType34Elements()
    {
        return true;
    }

    private void parseOptional()
    {
        if(mOptionalParsed)
        {
            return;
        }

        mOptionalParsed = true;
        IntField[] fields = getType2Fields();
        mType2Offsets = new int[fields.length];
        Arrays.fill(mType2Offsets, -1);
        mElements = new ArrayList<>();
        int pointer = getOptionalStart();
        mEndOfElements = Math.max(pointer, 0);

        if(pointer < 0 || pointer >= length())
        {
            return;
        }

        boolean optional = getMessage().get(pointer++);
        mEndOfElements = pointer;

        if(!optional)
        {
            return;
        }

        for(int x = 0; x < fields.length && pointer < length(); x++)
        {
            if(getMessage().get(pointer++))
            {
                mType2Offsets[x] = pointer;
                pointer += getType2Width(x, pointer);
            }
        }

        if(hasType34Elements())
        {
            while(pointer < length() && getMessage().get(pointer))
            {
                pointer++;

                if(pointer + 15 > length())
                {
                    break;
                }

                int identifier = getInt(TYPE_34_IDENTIFIER, pointer);
                int elementLength = getInt(TYPE_34_LENGTH, pointer);
                pointer += 15;
                mElements.add(new TetraElement(identifier, pointer, Math.min(elementLength, length() - pointer)));
                pointer += elementLength;
            }

            pointer++; //Final M-bit
        }

        mEndOfElements = Math.min(pointer, length());
    }

    private int indexOf(IntField field)
    {
        IntField[] fields = getType2Fields();

        for(int x = 0; x < fields.length; x++)
        {
            //Identity comparison: each type 2 field is a distinct static instance
            if(fields[x] == field)
            {
                return x;
            }
        }

        throw new IllegalArgumentException("Not a type 2 field of " + getClass().getSimpleName());
    }

    /**
     * Indicates if the type 2 element is present
     */
    protected boolean has(IntField type2Field)
    {
        parseOptional();
        return mType2Offsets[indexOf(type2Field)] >= 0;
    }

    /**
     * Bit index of the start of the type 2 element, or -1 if not present
     */
    protected int offset(IntField type2Field)
    {
        parseOptional();
        return mType2Offsets[indexOf(type2Field)];
    }

    /**
     * Value of the type 2 element, or -1 if not present
     */
    protected int optional(IntField type2Field)
    {
        int offset = offset(type2Field);
        return offset >= 0 ? getInt(type2Field, offset) : -1;
    }

    /**
     * Type 3 or type 4 elements of the PDU
     */
    public List<TetraElement> getElements()
    {
        parseOptional();
        return mElements;
    }

    /**
     * First type 3/4 element with the identifier, or null
     */
    protected TetraElement getElement(int identifier)
    {
        for(TetraElement element: getElements())
        {
            if(element.identifier() == identifier)
            {
                return element;
            }
        }

        return null;
    }

    /**
     * Bit index following the last O-bit, element or M-bit.  For MLE PDUs this is the start of the optional SDU.
     */
    protected int getEndOfElements()
    {
        parseOptional();
        return mEndOfElements;
    }

    /**
     * Name of a type 3/4 element identifier, for display
     */
    protected String getElementName(int identifier)
    {
        return "ELEMENT " + identifier;
    }

    /**
     * Appends the type 3/4 elements to the text representation
     */
    protected void describeElements(StringBuilder sb)
    {
        for(TetraElement element: getElements())
        {
            sb.append(' ').append(getElementName(element.identifier())).append(':')
                .append(toHex(element.start(), element.length()));
        }
    }
}
