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
 * Receives demodulated TETRA bursts from the symbol processor
 */
public interface ITetraBurstListener
{
    /**
     * Processes a burst
     * @param burst to decode
     * @return true if at least one block of the burst passed its error detection check, which the symbol processor uses
     * to confirm (or abandon) synchronization
     */
    boolean receive(TetraBurst burst);

    /**
     * Notification that the symbol processor lost synchronization
     * @param bitsProcessed since the last good burst
     */
    void syncLost(int bitsProcessed);
}
