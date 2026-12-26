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

package io.github.dsheirer.module.decode.ysf.sync;

import io.github.dsheirer.vector.calibrate.CalibrationManager;
import io.github.dsheirer.vector.calibrate.CalibrationType;
import io.github.dsheirer.vector.calibrate.Implementation;

/**
 * Factory for creating the optimal soft sync detector for the current hardware.
 */
public class YSFSyncDetectorFactory
{
    /**
     * Creates the calibrated soft sync detector implementation.
     */
    public static YSFSoftSyncDetector getDetector()
    {
        return getDetector(CalibrationManager.getInstance().getImplementation(CalibrationType.YSF_SOFT_SYNC_DETECTOR));
    }

    /**
     * Creates the soft sync detector implementation.
     */
    public static YSFSoftSyncDetector getDetector(Implementation implementation)
    {
        return switch(implementation)
        {
            case SCALAR, UNCALIBRATED -> new YSFSoftSyncDetectorScalar();
            case VECTOR_SIMD_64 -> new YSFSoftSyncDetectorVector64();
            case VECTOR_SIMD_128 -> new YSFSoftSyncDetectorVector128();
            case VECTOR_SIMD_256 -> new YSFSoftSyncDetectorVector256();
            case VECTOR_SIMD_512 -> new YSFSoftSyncDetectorVector512();
            default -> throw new IllegalArgumentException("No YSF soft sync detector implementation for " +
                implementation);
        };
    }
}
