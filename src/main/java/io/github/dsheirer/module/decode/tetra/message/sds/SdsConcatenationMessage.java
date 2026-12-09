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
 * Concatenation part without SDS-TL data transfer service (EN 300 392-2 table 29.62, protocol identifier 0x0C):
 * protocol identifier, concatenation control, the payload protocol identifier in part 1, and user data.
 */
public class SdsConcatenationMessage extends SdsMessage implements ConcatenatedSdsPart
{
    private static final int CONTROL_START = 8;
    private static final IntField EIGHT = IntField.range(0, 7);
    private final SdsConcatenationControl mControl;

    public SdsConcatenationMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        mControl = SdsConcatenationControl.parse(message, CONTROL_START);
    }

    @Override
    public boolean isConcatenationPart()
    {
        return mControl != null && getDataStart() <= length();
    }

    private int getDataStart()
    {
        return CONTROL_START + mControl.length() + (mControl.partNumber() == 1 ? 8 : 0);
    }

    /**
     * Protocol identifier of the payload, in part 1 only, otherwise -1
     */
    public int getPayloadProtocol()
    {
        return isConcatenationPart() && mControl.partNumber() == 1 ?
            getInt(EIGHT, CONTROL_START + mControl.length()) : -1;
    }

    @Override
    public String getConcatenationKey()
    {
        return "TL:" + mControl.reference() + ":" + mControl.partCount();
    }

    @Override
    public int getPartCount()
    {
        return mControl.partCount();
    }

    @Override
    public int getPartNumber()
    {
        return mControl.partNumber();
    }

    @Override
    public CorrectedBinaryMessage getPartData()
    {
        return getRemainder(getDataStart());
    }

    @Override
    public SdsMessage assemble(List<ConcatenatedSdsPart> parts, TetraContext context)
    {
        return ConcatenatedSdsPart.create(getPayloadProtocol(), ConcatenatedSdsPart.join(parts), context);
    }

    @Override
    public String getPduName()
    {
        return "SDS CONCATENATION PART";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        if(!isConcatenationPart())
        {
            sb.append(" INVALID DATA:").append(toHex(8, length() - 8));
            return;
        }

        sb.append(' ').append(getPartNumber()).append('/').append(getPartCount()).append(" REFERENCE:")
            .append(mControl.reference());

        if(getPayloadProtocol() >= 0)
        {
            sb.append(" PAYLOAD:").append(SdsProtocolIdentifier.fromValue(getPayloadProtocol()));
        }
    }
}
