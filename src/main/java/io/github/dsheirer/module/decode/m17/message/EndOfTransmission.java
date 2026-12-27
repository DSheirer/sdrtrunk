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

package io.github.dsheirer.module.decode.m17.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.m17.sync.M17SyncPattern;

/**
 * End of transmission marker, reported when it wasn't already indicated by the final stream or packet frame.
 */
public class EndOfTransmission extends M17Message
{
    /**
     * Constructs an instance
     * @param timestamp of the marker
     */
    public EndOfTransmission(long timestamp)
    {
        super(new CorrectedBinaryMessage(16), timestamp, true);
        getMessage().load(0, 16, M17SyncPattern.END_OF_TRANSMISSION);
    }

    @Override
    public M17MessageType getMessageType()
    {
        return M17MessageType.END_OF_TRANSMISSION;
    }

    @Override
    public String toString()
    {
        return "END OF TRANSMISSION";
    }
}
