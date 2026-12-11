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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.dsheirer.module.decode.p25.phase1.P25P1DecoderLSM;
import io.github.dsheirer.source.SourceException;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import io.github.dsheirer.source.tuner.channel.TunerChannel;
import io.github.dsheirer.source.tuner.test.TestTunerController;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * While the gain optimizer holds a tuner's frequency, the channel source managers only source channels that fit at
 * the current center frequency, and the tuner refuses frequency changes.
 */
public class FrequencyHoldTest
{
    private static final ChannelSpecification SPECIFICATION = new ChannelSpecification(24000.0, 12500, 5750.0, 6500.0,
        P25P1DecoderLSM.getChannelFilter());

    private static void assertHeld(Function<TestTunerController,ChannelSourceManager> factory)
    {
        TestTunerController controller = new TestTunerController();
        ChannelSourceManager manager = factory.apply(controller);
        long center = controller.getFrequency();
        assertNotNull(manager.getSource(new TunerChannel(center + 100000, 12500), SPECIFICATION, "test"));

        controller.setFrequencyHeld(true);
        assertNotNull(manager.getSource(new TunerChannel(center - 200000, 12500), SPECIFICATION, "test"),
            "a channel that fits at the current center is sourced");
        assertNull(manager.getSource(new TunerChannel(center + 1900000, 12500), SPECIFICATION, "test"),
            "a channel that needs a retune is refused");
        assertEquals(center, controller.getFrequency(), "center frequency unchanged");
        assertThrows(SourceException.class, () -> controller.setFrequency(center + 500000));

        controller.setFrequencyHeld(false);
        assertNotNull(manager.getSource(new TunerChannel(center + 1900000, 12500), SPECIFICATION, "test"),
            "released: the channel retunes the tuner");
        assertNotEquals(center, controller.getFrequency());
    }

    @Test
    void polyphase()
    {
        assertHeld(PolyphaseChannelSourceManager::new);
    }

    @Test
    void heterodyne()
    {
        assertHeld(HeterodyneChannelSourceManager::new);
    }

    @Test
    void overlapSave()
    {
        assertHeld(OverlapSaveChannelSourceManager::new);
    }
}
