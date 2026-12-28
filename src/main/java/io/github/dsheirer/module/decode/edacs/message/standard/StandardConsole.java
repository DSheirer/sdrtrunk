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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSRadio;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import java.util.List;

/**
 * Console unkey or drop of a working channel (TSB 69.3 6.2.4.10).
 */
public class StandardConsole extends EDACSStandardMessage
{
    private static final int DROP_FLAG = 8;
    private static final IntField CONSOLE_LCN = IntField.length5(9);

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public StandardConsole(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.CONSOLE_UNKEY_DROP;
    }

    /**
     * Indicates if the console dropped the channel, or unkeyed.
     */
    public boolean isDrop()
    {
        return getMessage().get(DROP_FLAG);
    }

    /**
     * Logical channel number (LCN) of the working channel
     */
    public int getLcn()
    {
        return getMessage().getInt(CONSOLE_LCN);
    }

    /**
     * Logical ID
     */
    public EDACSRadio getRadio()
    {
        return radio(LOGICAL_ID, Role.FROM);
    }

    @Override
    protected List<Identifier> createIdentifiers()
    {
        return List.of(getRadio());
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(isDrop() ? " DROP" : " UNKEY");
        sb.append(" FM:").append(getRadio());
        appendLcn(sb, getLcn());
        return sb.toString();
    }
}
