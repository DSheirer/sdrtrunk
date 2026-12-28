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

package io.github.dsheirer.source.tuner.frequency;

import static org.junit.jupiter.api.Assertions.assertFalse;

import io.github.dsheirer.source.ISourceEventProcessor;
import io.github.dsheirer.source.SourceEvent;
import java.util.concurrent.locks.ReentrantLock;
import org.junit.jupiter.api.Test;

public class FrequencyControllerTest
{
    /**
     * A tuner can be stopped, which disposes the frequency controller, while another thread, such as a spectral
     * display, is using it.  The lock has to be released anyway: the two receive ports of a PlutoSDR share it.
     */
    @Test
    void lockIsReleasedWhenDisposedInTheMeantime() throws Exception
    {
        ReentrantLock lock = new ReentrantLock();
        FrequencyController controller = new FrequencyController(new TestTunable(lock));
        ISourceEventProcessor processor = event -> controller.dispose();
        controller.addSourceEventProcessor(processor);
        assertFalse(lock.isLocked());

        controller.broadcast(SourceEvent.lockedSampleRateState());

        assertFalse(lock.isLocked());
    }

    private record TestTunable(ReentrantLock lock) implements FrequencyController.Tunable
    {
        @Override
        public ReentrantLock getLock()
        {
            return lock;
        }

        @Override
        public long getTunedFrequency()
        {
            return 0;
        }

        @Override
        public void setTunedFrequency(long frequency)
        {
        }

        @Override
        public double getCurrentSampleRate()
        {
            return 0;
        }

        @Override
        public boolean canTune(long frequency)
        {
            return true;
        }
    }
}
