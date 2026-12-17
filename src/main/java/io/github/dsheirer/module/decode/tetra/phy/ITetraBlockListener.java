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

package io.github.dsheirer.module.decode.tetra.phy;

/**
 * Receives channel decoded blocks from the message framer
 */
public interface ITetraBlockListener
{
    /**
     * Processes a block that passed its error detection check
     */
    void receive(TetraBlock block);

    /**
     * Notification of a downlink SCH/F or SCH/HD block that failed its error detection check
     * @param channel logical channel of the block
     * @param timeslot of the block
     * @param timestamp of the burst
     */
    default void blockFailed(TetraLogicalChannel channel, int timeslot, long timestamp)
    {
    }

    /**
     * Notification of loss of synchronization
     */
    void syncLost(int bitsProcessed, long timestamp);
}
