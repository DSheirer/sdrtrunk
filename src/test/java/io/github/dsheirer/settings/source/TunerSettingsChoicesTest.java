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
package io.github.dsheirer.settings.source;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.dsheirer.source.tuner.rtl.r8x.R8xTunerConfiguration;
import org.junit.jupiter.api.Test;

class TunerSettingsChoicesTest
{
    @Test
    void defaultsKeepTheCurrentBehaviour()
    {
        assertEquals(TunerStrategy.COVERAGE_OPTIMIZATION, TunerSettings.DEFAULT_TUNER_STRATEGY);
        assertEquals(R8xUsableBandwidth.WIDE, TunerSettings.DEFAULT_R8X_USABLE_BANDWIDTH);
        assertEquals(R8xTunerConfiguration.USABLE_BANDWIDTH_PERCENT, R8xUsableBandwidth.WIDE.getPercent());
        assertEquals(0.98, R8xUsableBandwidth.WIDE.getPercent());
        assertEquals(0.85, R8xUsableBandwidth.CLEAN.getPercent());
    }

    @Test
    void storedNamesRoundTripAndUnknownNamesUseTheDefault()
    {
        for(TunerStrategy strategy: TunerStrategy.values())
        {
            assertEquals(strategy, TunerStrategy.fromName(strategy.name(), null));
        }

        for(R8xUsableBandwidth value: R8xUsableBandwidth.values())
        {
            assertEquals(value, R8xUsableBandwidth.fromName(value.name(), null));
        }

        assertEquals(TunerStrategy.COVERAGE_OPTIMIZATION, TunerStrategy.fromName("bogus", TunerStrategy.COVERAGE_OPTIMIZATION));
        assertEquals(R8xUsableBandwidth.WIDE, R8xUsableBandwidth.fromName(null, R8xUsableBandwidth.WIDE));
    }
}
