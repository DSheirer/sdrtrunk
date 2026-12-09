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


package io.github.dsheirer.module.decode.tetra.message.sds;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import java.util.List;

/**
 * Message with user data header (EN 300 392-2 clause 29.5.9, protocol identifier 0x8A): an SDS-TRANSFER whose user
 * data is the time stamp used flag, text coding scheme, optional time stamp, user data header length (octets), the
 * user data header information elements and the text.  A concatenated text message header element (clause 29.5.10,
 * element 0 with an 8-bit reference or element 8 with a 16-bit reference) makes the message one part of a longer text.
 */
public class UdhTransfer extends SdsTransfer implements ConcatenatedSdsPart
{
    private static final int CONCATENATED_8_BIT_REFERENCE = 0;
    private static final int CONCATENATED_16_BIT_REFERENCE = 8;
    private static final IntField CODING_SCHEME = IntField.range(1, 7);
    private static final IntField EIGHT = IntField.range(0, 7);
    private static final IntField SIXTEEN = IntField.range(0, 15);
    private int mTextStart = -1;
    private int mReference = -1;
    private int mPartCount;
    private int mPartNumber;

    public UdhTransfer(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        parse();
    }

    private void parse()
    {
        int start = getUserDataStart();

        if(start + 8 > length())
        {
            return;
        }

        int headerStart = start + 8 + (getMessage().get(start) ? 24 : 0);

        if(headerStart + 8 > length())
        {
            return;
        }

        int headerEnd = headerStart + 8 + getInt(EIGHT, headerStart) * 8;

        if(headerEnd > length())
        {
            return;
        }

        mTextStart = headerEnd;
        int pointer = headerStart + 8;

        while(pointer + 16 <= headerEnd)
        {
            int identifier = getInt(EIGHT, pointer);
            int elementLength = getInt(EIGHT, pointer + 8);
            int data = pointer + 16;

            if(data + elementLength * 8 > headerEnd)
            {
                return;
            }

            if(identifier == CONCATENATED_8_BIT_REFERENCE && elementLength == 3)
            {
                concatenation(getInt(EIGHT, data), getInt(EIGHT, data + 8), getInt(EIGHT, data + 16));
            }
            else if(identifier == CONCATENATED_16_BIT_REFERENCE && elementLength == 4)
            {
                concatenation(getInt(SIXTEEN, data), getInt(EIGHT, data + 16), getInt(EIGHT, data + 24));
            }

            pointer = data + elementLength * 8;
        }
    }

    /**
     * Records the concatenated text message element.  A maximum of zero or an invalid sequence number means the
     * element is ignored (clauses 29.5.11.8 and 29.5.11.9).
     */
    private void concatenation(int reference, int maximum, int sequence)
    {
        if(maximum > 0 && sequence > 0 && sequence <= maximum)
        {
            mReference = reference;
            mPartCount = maximum;
            mPartNumber = sequence;
        }
    }

    public int getTextCodingScheme()
    {
        return getInt(CODING_SCHEME, getUserDataStart());
    }

    /**
     * Text of this message (or of this part of a concatenated text)
     */
    @Override
    public String getText()
    {
        return mTextStart >= 0 && mTextStart < length() ?
            SdsTextDecoder.decodeReadable(getMessage(), mTextStart, getTextCodingScheme()) : null;
    }

    @Override
    public boolean isConcatenationPart()
    {
        return mReference >= 0;
    }

    @Override
    public String getConcatenationKey()
    {
        return "UDH:" + mReference + ":" + mPartCount;
    }

    @Override
    public int getPartCount()
    {
        return mPartCount;
    }

    @Override
    public int getPartNumber()
    {
        return mPartNumber;
    }

    @Override
    public CorrectedBinaryMessage getPartData()
    {
        return getRemainder(mTextStart);
    }

    /**
     * Assembles a text message SDU: time stamp not used, the text coding scheme and the joined text segments
     */
    @Override
    public SdsMessage assemble(List<ConcatenatedSdsPart> parts, TetraContext context)
    {
        CorrectedBinaryMessage text = ConcatenatedSdsPart.join(parts);
        CorrectedBinaryMessage payload = new CorrectedBinaryMessage(8 + text.size());
        int scheme = getTextCodingScheme();

        for(int x = 0; x < 7; x++)
        {
            if(((scheme >> (6 - x)) & 1) == 1)
            {
                payload.set(1 + x);
            }
        }

        for(int x = text.nextSetBit(0); x >= 0 && x < text.size(); x = text.nextSetBit(x + 1))
        {
            payload.set(8 + x);
        }

        return ConcatenatedSdsPart.create(SdsProtocolIdentifier.TEXT_MESSAGING.getValue(), payload, context);
    }

    @Override
    public String getPduName()
    {
        return "SDS-TRANSFER USER DATA HEADER";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" REFERENCE:").append(getMessageReference());

        if(isConcatenationPart())
        {
            sb.append(" TEXT PART ").append(mPartNumber).append('/').append(mPartCount).append(" CONCATENATION REFERENCE:")
                .append(mReference);
        }

        String text = getText();

        if(text != null)
        {
            sb.append(" TEXT:").append(text);
        }
        else if(mTextStart >= 0 && mTextStart < length())
        {
            sb.append(" DATA:").append(toHex(mTextStart, length() - mTextStart));
        }
    }
}
