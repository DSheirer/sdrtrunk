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

package io.github.dsheirer.module.decode.aprs.sync;

import io.github.dsheirer.vector.calibrate.CalibrationManager;
import io.github.dsheirer.vector.calibrate.CalibrationType;
import io.github.dsheirer.vector.calibrate.Implementation;

/**
 * Factory for creating the optimal APRS (HDLC flag) soft sync detector for the current hardware.
 */
public class APRSSoftSyncDetectorFactory
{
    /**
     * Creates the calibrated soft sync detector implementation.
     */
    public static APRSSoftSyncDetector getDetector()
    {
        return getDetector(CalibrationManager.getInstance().getImplementation(CalibrationType.APRS_SOFT_SYNC_DETECTOR));
    }

    /**
     * Creates the soft sync detector implementation.
     */
    public static APRSSoftSyncDetector getDetector(Implementation implementation)
    {
        return switch(implementation)
        {
            case SCALAR, UNCALIBRATED -> new APRSSoftSyncDetectorScalar();
            case VECTOR_SIMD_64 -> new APRSSoftSyncDetectorVector64();
            case VECTOR_SIMD_128 -> new APRSSoftSyncDetectorVector128();
            case VECTOR_SIMD_256 -> new APRSSoftSyncDetectorVector256();
            case VECTOR_SIMD_512 -> new APRSSoftSyncDetectorVector512();
            default -> throw new IllegalArgumentException("No APRS soft sync detector implementation for " +
                implementation);
        };
    }
}
