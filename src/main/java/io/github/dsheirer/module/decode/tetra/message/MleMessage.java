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

/**
 * Base class for Mobile Link Entity (MLE) protocol PDUs (EN 300 392-2 clause 18.4).  The binary message starts with
 * the PDU type that follows the protocol discriminator.  MLE PDUs have type 2 elements but no type 3/4 elements.
 */
public abstract class MleMessage extends TetraLayer3Message
{
    private static final IntField PDU_TYPE = IntField.range(0, 2);

    protected MleMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getPduType()
    {
        return getInt(PDU_TYPE);
    }

    @Override
    protected boolean hasType34Elements()
    {
        return false;
    }
}
