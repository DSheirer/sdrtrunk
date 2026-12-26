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

package io.github.dsheirer.controller.channel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.controller.channel.ChannelProcessingManager.ChannelHealthReport;
import io.github.dsheirer.controller.channel.map.ChannelMapModel;
import io.github.dsheirer.settings.Settings;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

public class ChannelHealthReportTest
{
    @Test
    void channelThatIsNotProcessingReportsNoHealth()
    {
        ChannelProcessingManager manager = new ChannelProcessingManager(new ChannelMapModel(), null, null,
            new AliasModel(), new Settings());
        Channel channel = new Channel("Dispatch");

        ChannelHealthReport report = manager.getChannelHealthReport(channel);
        assertFalse(report.processing());
        assertFalse(report.overflow());
        assertTrue(report.states().isEmpty());

        ChannelHealthReport missing = manager.getChannelHealthReport(null);
        assertFalse(missing.processing());
        assertTrue(missing.states().isEmpty());
        assertNull(manager.getChannelSource(channel));
        assertNull(manager.getRunningProcessingChain(channel));
    }

    @Test
    void reportKeepsTheStatesItWasGiven()
    {
        List<State> states = new ArrayList<>();
        states.add(State.CONTROL);
        ChannelHealthReport report = new ChannelHealthReport(true, true, states);
        states.add(State.CALL);

        assertTrue(report.processing());
        assertTrue(report.overflow());
        assertEquals(List.of(State.CONTROL), report.states());
    }
}
