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

package io.github.dsheirer.source.tuner;

import io.github.dsheirer.buffer.FloatNativeBuffer;
import io.github.dsheirer.buffer.INativeBuffer;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.source.SourceException;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that the tuner controller resets its sample drop monitor when the sample stream starts again, for every
 * tuner type.
 */
public class TunerControllerSampleDropTest
{
    /**
     * Minimal tuner controller that uses the base class buffer listener management.
     */
    private static class StubTunerController extends TunerController
    {
        StubTunerController()
        {
            super(new LoggingTunerErrorListener());
        }

        void deliver()
        {
            receive(new FloatNativeBuffer(new float[4096], System.currentTimeMillis(), 0.0f));
        }

        @Override
        public void start() throws SourceException {}

        @Override
        public void stop() {}

        @Override
        public TunerType getTunerType()
        {
            return TunerType.UNKNOWN;
        }

        @Override
        public int getBufferSampleCount()
        {
            return 2048;
        }

        @Override
        public void apply(TunerConfiguration config) throws SourceException {}

        @Override
        public long getTunedFrequency() throws SourceException
        {
            return 0;
        }

        @Override
        public void setTunedFrequency(long frequency) throws SourceException {}

        @Override
        public double getCurrentSampleRate() throws SourceException
        {
            return 2_400_000.0;
        }
    }

    @Test
    void firstListenerResetsMonitor()
    {
        StubTunerController controller = new StubTunerController();
        SampleDropMonitor monitor = controller.getSampleDropMonitor();
        assertNotNull(monitor);

        Listener<INativeBuffer> first = buffer -> {};
        Listener<INativeBuffer> second = buffer -> {};

        controller.addBufferListener(first);
        assertTrue(monitor.isResetRequested(), "First listener (stream start) requests a reset");
        controller.deliver();
        assertFalse(monitor.isResetRequested(), "Next buffer applies the reset");

        controller.addBufferListener(second);
        assertFalse(monitor.isResetRequested(), "Additional listeners don't reset an active stream");

        controller.removeBufferListener(first);
        controller.removeBufferListener(second);
        assertFalse(monitor.isResetRequested());

        controller.addBufferListener(first);
        assertTrue(monitor.isResetRequested(), "Stream restart after the last listener was removed requests a reset");
    }
}
