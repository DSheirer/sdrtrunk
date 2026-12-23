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

package io.github.dsheirer.module.decode.edacs.message.standard;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;

/**
 * Site ID (TSB 69.3 6.2.4.18), with the logical channel number of the control channel.
 */
public class StandardSiteId extends EDACSStandardMessage
{
    private static final IntField PRIORITY = IntField.length3(16);
    private static final int SCAT_FLAG = 20;
    private static final int FAILSOFT_FLAG = 21;
    private static final int AUXILIARY_FLAG = 22;
    private static final IntField SITE = IntField.length5(23);

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public StandardSiteId(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.SITE_ID;
    }

    /**
     * Site ID
     */
    public int getSite()
    {
        return getMessage().getInt(SITE);
    }

    /**
     * Logical channel number (LCN) of the control channel
     */
    public int getControlChannelLcn()
    {
        return getMessage().getInt(LCN_D);
    }

    /**
     * Priority
     */
    public int getPriority()
    {
        return getMessage().getInt(PRIORITY);
    }

    /**
     * Indicates if this is a single channel autonomous trunking (SCAT) site, whose one channel is both the control
     * and the working channel.
     */
    public boolean isScat()
    {
        return getMessage().get(SCAT_FLAG);
    }

    /**
     * Indicates if the site is in failsoft.
     */
    public boolean isFailsoft()
    {
        return getMessage().get(FAILSOFT_FLAG);
    }

    /**
     * Indicates if this is an auxiliary control channel.
     */
    public boolean isAuxiliary()
    {
        return getMessage().get(AUXILIARY_FLAG);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" SITE:").append(getSite());
        sb.append(" CONTROL CHANNEL LCN:").append(getControlChannelLcn());
        sb.append(" PRIORITY:").append(getPriority());
        sb.append(isScat() ? " SCAT" : "");
        sb.append(isFailsoft() ? " FAILSOFT" : "");
        sb.append(isAuxiliary() ? " AUXILIARY" : "");
        return sb.toString();
    }
}
