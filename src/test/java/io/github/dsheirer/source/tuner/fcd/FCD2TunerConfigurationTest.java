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
package io.github.dsheirer.source.tuner.fcd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;
import io.github.dsheirer.source.tuner.fcd.proplusV2.FCD2TunerConfiguration;
import org.junit.jupiter.api.Test;

/**
 * FUNcube Dongle Pro Plus IF gain setting
 */
class FCD2TunerConfigurationTest
{
    private static TunerConfiguration roundTrip(TunerConfiguration configuration) throws Exception
    {
        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        return mapper.readValue(mapper.writeValueAsString(configuration), TunerConfiguration.class);
    }

    @Test
    void ifGainIsSavedAndRestored() throws Exception
    {
        FCD2TunerConfiguration configuration = new FCD2TunerConfiguration("test");
        configuration.setGainIF(8);
        FCD2TunerConfiguration restored = assertInstanceOf(FCD2TunerConfiguration.class, roundTrip(configuration));
        assertTrue(restored.hasGainIF());
        assertEquals(8, restored.getGainIF());
    }

    /**
     * A configuration saved before the IF gain was added leaves the device's IF gain alone.
     */
    @Test
    void configurationWithoutIfGainLeavesItUnset() throws Exception
    {
        FCD2TunerConfiguration restored = assertInstanceOf(FCD2TunerConfiguration.class,
            roundTrip(new FCD2TunerConfiguration("test")));
        assertFalse(restored.hasGainIF());
        assertNull(restored.getGainIF());
    }
}
