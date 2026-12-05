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
package io.github.dsheirer.dsp.detect;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * When a P25 signal counts as undecoded.  The probe was also run with the C4FM decoder over recordings (a simulcast
 * LSM system: reported 0.75 s after the signal is recognised; a C4FM system: never).
 */
public class P25ModulationProbeTest
{
    private static final double RATE = 25_000;

    private static long samples(double seconds)
    {
        return Math.round(seconds * RATE);
    }

    @Test
    public void reportsAfterTheSignalHasBeenThereForTheUndecodedTime()
    {
        P25ModulationProbe probe = new P25ModulationProbe(RATE, () -> { });
        assertFalse(probe.update(false, samples(0.25), RATE));
        assertFalse(probe.update(true, samples(10.0), RATE), "just recognised");
        assertFalse(probe.update(true, samples(10.25), RATE));
        assertFalse(probe.update(true, samples(10.5), RATE));
        assertTrue(probe.update(true, samples(10.75), RATE));
    }

    @Test
    public void aGapInTheSignalStartsTheWaitAgain()
    {
        P25ModulationProbe probe = new P25ModulationProbe(RATE, () -> { });
        assertFalse(probe.update(true, samples(10.0), RATE));
        assertFalse(probe.update(true, samples(10.5), RATE));
        //The transmission ended; another starts two seconds later
        assertFalse(probe.update(false, samples(11.75), RATE));
        assertFalse(probe.update(true, samples(12.5), RATE), "a new transmission, not 2.5 s of the first");
        assertFalse(probe.update(true, samples(13.0), RATE));
        assertTrue(probe.update(true, samples(13.25), RATE));
    }

    @Test
    public void aShortKeyUpIsNotEnough()
    {
        P25ModulationProbe probe = new P25ModulationProbe(RATE, () -> { });
        assertFalse(probe.update(true, samples(5.0), RATE));
        assertFalse(probe.update(true, samples(5.5), RATE));
        assertFalse(probe.update(false, samples(5.75), RATE));
        assertFalse(probe.update(false, samples(9.0), RATE));
    }
}
