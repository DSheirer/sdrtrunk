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

package io.github.dsheirer.module.decode.ip.workorder;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import java.time.Instant;

/**
 * Base class for the packets that control a session
 */
public abstract class WorkOrderSessionPacket extends WorkOrderPacket
{
    private static final int SESSION = 16;

    protected WorkOrderSessionPacket(WorkOrderHeader header, CorrectedBinaryMessage message, int offset)
    {
        super(header, message, offset);
    }

    /** Session identifier, that is the time when the session started */
    public Instant getSession()
    {
        return Instant.ofEpochSecond(Integer.toUnsignedLong(getData().getInt(SESSION, 4)));
    }
}
