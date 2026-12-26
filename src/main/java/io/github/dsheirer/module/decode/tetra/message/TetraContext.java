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

import io.github.dsheirer.module.decode.tetra.phy.TetraBlock;
import io.github.dsheirer.module.decode.tetra.phy.TetraLogicalChannel;

/**
 * Reception context of a TETRA message
 * @param timestamp of the burst, milliseconds
 * @param timeslot 1 - 4
 * @param frame TDMA frame 1 - 18
 * @param multiframe 1 - 60
 * @param channel logical channel that carried the message
 * @param address MAC layer address that the message (or its containing MAC PDU) was sent with
 * @param encryptionMode air interface encryption mode from the MAC header, where zero is clear
 */
public record TetraContext(long timestamp, int timeslot, int frame, int multiframe, TetraLogicalChannel channel,
                           TetraAddress address, int encryptionMode)
{
    public static TetraContext from(TetraBlock block)
    {
        return new TetraContext(block.timestamp(), block.timeslot(), block.frame(), block.multiframe(),
            block.channel(), TetraAddress.NONE, 0);
    }

    public TetraContext withAddress(TetraAddress address, int encryptionMode)
    {
        return new TetraContext(timestamp, timeslot, frame, multiframe, channel, address, encryptionMode);
    }

    public TetraContext withTimeslot(int timeslot)
    {
        return new TetraContext(timestamp, timeslot, frame, multiframe, channel, address, encryptionMode);
    }

    public boolean isEncrypted()
    {
        return encryptionMode != 0;
    }

    public boolean isDirectMode()
    {
        return channel.isDirectMode();
    }
}
