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

package io.github.dsheirer.module.decode.tetrapol.phy;

/**
 * Receives synchronized TETRAPOL soft symbol frames from the frame synchronizer.
 */
public interface IFrameListener
{
    /**
     * Processes a synchronized frame of 160 polarity-corrected soft symbols (discriminator domain, positive is a 1).
     * @param symbols of the frame.  The array is reused, so copy any values that must persist.
     * @param timestamp for the frame
     */
    void processFrame(float[] symbols, long timestamp);

    /**
     * Indicates that frame synchronization was lost.
     */
    void syncLost();
}
