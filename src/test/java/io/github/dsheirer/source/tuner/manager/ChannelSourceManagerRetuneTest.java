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
package io.github.dsheirer.source.tuner.manager;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.source.tuner.channel.TunerChannel;
import io.github.dsheirer.source.tuner.test.TestTunerController;
import org.junit.jupiter.api.Test;

class ChannelSourceManagerRetuneTest
{
    //The test tuner is centered at 460.6625 MHz with 2.4 MHz of usable bandwidth
    private static final long CENTER = 460_662_500L;

    @Test
    void heterodyneCoversFrequenciesInsideItsCurrentBand()
    {
        HeterodyneChannelSourceManager manager = new HeterodyneChannelSourceManager(new TestTunerController());

        assertTrue(manager.canSourceWithoutRetune(new TunerChannel(CENTER + 500_000, 12_500)));
        assertTrue(manager.canSourceWithoutRetune(new TunerChannel(CENTER - 900_000, 12_500)));
        assertFalse(manager.canSourceWithoutRetune(new TunerChannel(CENTER + 1_500_000, 12_500)));
        assertFalse(manager.canSourceWithoutRetune(new TunerChannel(CENTER - 10_000_000, 12_500)));
    }

    @Test
    void heterodyneCannotRecenter()
    {
        assertFalse(new HeterodyneChannelSourceManager(new TestTunerController()).canRecenter());
    }

    @Test
    void passThroughNeverRetunes()
    {
        PassThroughSourceManager manager = new PassThroughSourceManager(new TestTunerController());

        assertTrue(manager.canSourceWithoutRetune(new TunerChannel(CENTER, 12_500)));
        manager.stopAllChannels();
        assertFalse(manager.canSourceWithoutRetune(new TunerChannel(CENTER, 12_500)));
    }
}
