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

package io.github.dsheirer.module.analyze;

import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Protocol details collected from messages
 */
class ProtocolDetailsTest
{
    @Test
    void reportsTheMostFrequentValueUnlessOneIsDecisive()
    {
        ProtocolDetails details = new ProtocolDetails(null);

        for(int x = 0; x < 20; x++)
        {
            details.add(ProtocolDetails.CHANNEL_TYPE, "Voice");
        }

        details.add(ProtocolDetails.CHANNEL_TYPE, "Control");
        assertEquals("Voice", details.getDetailValues().get(ProtocolDetails.CHANNEL_TYPE));

        //One Capacity Plus data revert message decides the channel type
        details.addDecisive(ProtocolDetails.CHANNEL_TYPE, CandidateFactory.ENHANCED_DATA_REVERT);
        details.add(ProtocolDetails.CHANNEL_TYPE, "Voice");
        assertEquals(CandidateFactory.ENHANCED_DATA_REVERT, details.getDetailValues().get(ProtocolDetails.CHANNEL_TYPE));

        details.clear();
        assertEquals(Map.of(), details.getDetailValues());
    }
}
