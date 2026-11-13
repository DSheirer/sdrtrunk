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
package io.github.dsheirer.module.decode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.dsheirer.module.Module;
import org.junit.jupiter.api.Test;

class DecodeQualityTest
{
    @Test
    void countsExistOnlyWhileTheChannelRuns()
    {
        String owner = "System | Site | Control | P25_PHASE1 | 851000000";
        int before = DecodeQuality.size();
        Module monitor = DecodeQuality.monitor(owner);
        assertNull(DecodeQuality.get(owner));

        monitor.start();
        assertNotNull(DecodeQuality.get(owner));
        assertEquals(before + 1, DecodeQuality.size());

        monitor.stop();
        assertNull(DecodeQuality.get(owner));
        assertEquals(before, DecodeQuality.size());
    }

    @Test
    void aRestartedChannelDoesNotLoseItsNewCounts()
    {
        String owner = "System | Site | Restarted | DMR | 451000000";
        Module first = DecodeQuality.monitor(owner);
        Module second = DecodeQuality.monitor(owner);

        first.start();
        second.start();
        first.stop();
        assertNotNull(DecodeQuality.get(owner));

        second.stop();
        assertNull(DecodeQuality.get(owner));
    }
}
