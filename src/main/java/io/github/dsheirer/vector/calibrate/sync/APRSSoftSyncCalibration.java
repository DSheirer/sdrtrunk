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

package io.github.dsheirer.vector.calibrate.sync;

import io.github.dsheirer.module.decode.aprs.sync.APRSSoftSyncDetector;
import io.github.dsheirer.module.decode.aprs.sync.APRSSoftSyncDetectorFactory;
import io.github.dsheirer.vector.calibrate.Calibration;
import io.github.dsheirer.vector.calibrate.CalibrationType;
import io.github.dsheirer.vector.calibrate.Implementation;
import java.util.List;
import java.util.stream.Stream;

/**
 * APRS (HDLC flag) soft sync detector calibration
 */
public class APRSSoftSyncCalibration extends Calibration
{
    private static final int BUFFER_SIZE = 2048;
    private final float[] mSymbols;

    /**
     * Constructs an instance
     */
    public APRSSoftSyncCalibration()
    {
        super(CalibrationType.APRS_SOFT_SYNC_DETECTOR);
        mSymbols = getFloatSamples(BUFFER_SIZE);
    }

    @Override
    protected List<Candidate> getCandidates()
    {
        return Stream.of(Implementation.SCALAR, Implementation.VECTOR_SIMD_64, Implementation.VECTOR_SIMD_128,
            Implementation.VECTOR_SIMD_256, Implementation.VECTOR_SIMD_512).map(this::getCandidate).toList();
    }

    /**
     * Candidate that processes the test symbols with the implementation.
     */
    private Candidate getCandidate(Implementation implementation)
    {
        return candidate(implementation, () -> {
            APRSSoftSyncDetector detector = APRSSoftSyncDetectorFactory.getDetector(implementation);
            float[] scores = new float[mSymbols.length];
            return () -> {
                for(int x = 0; x < mSymbols.length; x++)
                {
                    scores[x] = detector.process(mSymbols[x]);
                }
                return scores;
            };
        });
    }
}
