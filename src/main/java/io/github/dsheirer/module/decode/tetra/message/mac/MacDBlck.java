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

package io.github.dsheirer.module.decode.tetra.message.mac;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraAddress;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * Downlink MAC-D-BLCK supplementary PDU: short header signalling addressed by event label
 */
public class MacDBlck extends MacMessage
{
    private static final int FILL_BIT_INDICATION = 3;
    private static final IntField ENCRYPTION_MODE = IntField.range(4, 5);
    private static final IntField EVENT_LABEL = IntField.range(6, 15);
    private static final int SLOT_GRANTING_FLAG = 17;

    public MacDBlck(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context.withAddress(new TetraAddress(TetraAddress.AddressType.EVENT_LABEL, 0,
            message.getInt(EVENT_LABEL), -1), message.getInt(ENCRYPTION_MODE)));
    }

    @Override
    protected boolean hasFillBits()
    {
        return getMessage().get(FILL_BIT_INDICATION);
    }

    public int getEventLabel()
    {
        return getInt(EVENT_LABEL);
    }

    @Override
    public int getTmSduStart()
    {
        return getMessage().get(SLOT_GRANTING_FLAG) ? 26 : 18;
    }

    @Override
    public String getPduName()
    {
        return "MAC-D-BLCK";
    }
}
