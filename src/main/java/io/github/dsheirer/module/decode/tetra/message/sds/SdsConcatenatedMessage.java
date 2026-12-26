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
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.TetraMessage;

/**
 * Short data message reassembled from the parts of a concatenated SDS message.  The message bits are the assembled
 * SDS content and the context is that of the last part received.
 */
public class SdsConcatenatedMessage extends TetraMessage
{
    private final SdsMessage mSdsMessage;
    private final int mSource;
    private final int mDestination;
    private final int mPartCount;

    public SdsConcatenatedMessage(SdsMessage sdsMessage, TetraContext context, int source, int destination,
                                  int partCount)
    {
        super(sdsMessage.getMessage(), context);
        mSdsMessage = sdsMessage;
        mSource = source;
        mDestination = destination;
        mPartCount = partCount;
    }

    /**
     * Assembled SDS content
     */
    public SdsMessage getSdsMessage()
    {
        return mSdsMessage;
    }

    /**
     * SSI of the sender, or 0 if not known
     */
    public int getSource()
    {
        return mSource;
    }

    /**
     * SSI of the recipient, or 0 if not known
     */
    public int getDestination()
    {
        return mDestination;
    }

    public int getPartCount()
    {
        return mPartCount;
    }

    @Override
    public String getPduName()
    {
        return "SDS CONCATENATED MESSAGE";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        if(mSource > 0)
        {
            sb.append(" FROM:").append(mSource);
        }

        if(mDestination > 0)
        {
            sb.append(" TO:").append(mDestination);
        }

        sb.append(" PARTS:").append(mPartCount).append(' ').append(mSdsMessage.getDescription());
    }
}
