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

import io.github.dsheirer.bits.CorrectedBinaryMessage;

/**
 * A channel decoded MAC block
 * @param channel logical channel that carried the block
 * @param bits type-1 (information) bits, or the 432 descrambled type-4 bits for a traffic channel
 * @param blockNumber half slot (1 or 2) for half slot channels, otherwise 0
 * @param timeslot 1 - 4
 * @param frame TDMA frame number 1 - 18
 * @param multiframe number 1 - 60
 * @param timestamp of the burst
 * @param softBits descrambled type-4 soft bits (positive is a one, approximately unit magnitude) for a traffic channel,
 * or null for a signalling channel
 */
public record TetraBlock(TetraLogicalChannel channel, CorrectedBinaryMessage bits, int blockNumber, int timeslot,
                         int frame, int multiframe, long timestamp, float[] softBits)
{
}
