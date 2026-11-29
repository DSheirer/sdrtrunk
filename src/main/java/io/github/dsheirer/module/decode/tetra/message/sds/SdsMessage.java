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
 * Base class for the content of a short data service (SDS) message
 */
public abstract class SdsMessage extends TetraMessage
{
    protected SdsMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    /**
     * Text carried by the message, or null
     */
    public String getText()
    {
        return null;
    }

    /**
     * Description of the SDS content, without the reception context, for inclusion in the carrying PDU
     */
    public String getDescription()
    {
        StringBuilder sb = new StringBuilder(getPduName());
        describe(sb);
        return sb.toString();
    }
}
