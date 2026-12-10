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
package io.github.dsheirer.source.tuner.rtl;

import io.github.dsheirer.source.tuner.rtl.r8x.R8xTunerConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests that the embedded tuner's hardware frequency range is kept separately from the user configured limits, so
 * that the limits can be widened again after being narrowed.
 */
public class RTL2832TunerLimitsTest
{
    @Test
    public void hardwareRangeSurvivesNarrowedUserLimits()
    {
        RTL2832TunerController controller = new RTL2832TunerController(0, "1", null);
        controller.configureTunerLimits(R8xTunerConfiguration.MINIMUM_TUNABLE_FREQUENCY_HZ,
                R8xTunerConfiguration.MAXIMUM_TUNABLE_FREQUENCY_HZ, R8xTunerConfiguration.DC_SPIKE_AVOID_BUFFER,
                R8xTunerConfiguration.USABLE_BANDWIDTH_PERCENT);

        //Same calls that TunerController.apply() makes for a configuration with user limits
        controller.setMinimumFrequency(800_000_000L);
        controller.setMaximumFrequency(900_000_000L);

        assertEquals(800_000_000L, controller.getMinimumFrequency());
        assertEquals(R8xTunerConfiguration.MINIMUM_TUNABLE_FREQUENCY_HZ, controller.getTunerMinimumFrequency());
        assertEquals(R8xTunerConfiguration.MAXIMUM_TUNABLE_FREQUENCY_HZ, controller.getTunerMaximumFrequency());
    }
}
