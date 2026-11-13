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
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import io.github.dsheirer.module.decode.dmr.DecodeConfigDMR;
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25Phase1;
import io.github.dsheirer.source.config.SourceConfigTuner;
import io.github.dsheirer.source.config.SourceConfigTunerMultipleFrequency;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChannelTunerOwnerTest
{
    private static Channel channel(String name, long frequency, boolean p25)
    {
        Channel channel = new Channel(name);
        channel.setDecodeConfiguration(p25 ? new DecodeConfigP25Phase1() : new DecodeConfigDMR());
        SourceConfigTuner source = new SourceConfigTuner();
        source.setFrequency(frequency);
        channel.setSourceConfiguration(source);
        return channel;
    }

    @Test
    void theSameChannelHasTheSameOwnerEachSession()
    {
        assertEquals(ChannelProcessingManager.getTunerOwner(channel("Control", 851_000_000, true)),
            ChannelProcessingManager.getTunerOwner(channel("Control", 851_000_000, true)));
    }

    @Test
    void channelsThatShareANameAndBlankSystemAndSiteStayApart()
    {
        String first = ChannelProcessingManager.getTunerOwner(channel("Control", 851_000_000, true));
        assertNotEquals(first, ChannelProcessingManager.getTunerOwner(channel("Control", 852_000_000, true)));
        assertNotEquals(first, ChannelProcessingManager.getTunerOwner(channel("Control", 851_000_000, false)));
    }

    @Test
    void multipleFrequencyOwnerDoesNotDependOnFrequencyOrder()
    {
        Channel first = new Channel("Control");
        first.setDecodeConfiguration(new DecodeConfigP25Phase1());
        SourceConfigTunerMultipleFrequency a = new SourceConfigTunerMultipleFrequency();
        a.setFrequencies(List.of(852_000_000L, 851_000_000L));
        first.setSourceConfiguration(a);

        Channel second = new Channel("Control");
        second.setDecodeConfiguration(new DecodeConfigP25Phase1());
        SourceConfigTunerMultipleFrequency b = new SourceConfigTunerMultipleFrequency();
        b.setFrequencies(List.of(851_000_000L, 852_000_000L));
        second.setSourceConfiguration(b);

        assertEquals(ChannelProcessingManager.getTunerOwner(first), ChannelProcessingManager.getTunerOwner(second));
    }
}
