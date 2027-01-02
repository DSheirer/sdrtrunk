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

package io.github.dsheirer.module.decode.p25.phase2.message.filter;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.filter.Filter;
import io.github.dsheirer.filter.FilterElement;
import io.github.dsheirer.filter.IFilter;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.DataUnitID;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessageFactory;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacOpcode;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MacOpcodeMessageFilterSetTest
{
    @Test
    void everyOpcodeHasExactlyOneFilterElement()
    {
        Map<MacOpcode,Integer> counts = new EnumMap<>(MacOpcode.class);

        for(MacOpcode opcode : MacOpcode.values())
        {
            counts.put(opcode, 0);
        }

        for(IFilter<IMessage> child : new MacOpcodeMessageFilterSet().getFilters())
        {
            for(FilterElement<?> element : ((Filter<?,?>)child).getFilterElements())
            {
                counts.merge((MacOpcode)element.getElement(), 1, Integer::sum);
            }
        }

        for(MacOpcode opcode : MacOpcode.values())
        {
            assertEquals(1, counts.get(opcode), opcode.name());
        }
    }

    @Test
    void ungroupedOpcodeMessageIsProcessed()
    {
        CorrectedBinaryMessage bits = new CorrectedBinaryMessage(180);
        bits.setByte(0, (byte)0x91);
        bits.setByte(8, (byte)0x90);
        MacMessage message = new MacMessage(1, DataUnitID.UNSCRAMBLED_SACCH, bits, 0L,
                MacMessageFactory.createMacStructure(bits, 0));
        assertEquals(MacOpcode.MOTOROLA_91_TALKER_ALIAS_HEADER, message.getMacStructure().getOpcode());
        MacOpcodeMessageFilterSet filterSet = new MacOpcodeMessageFilterSet();

        assertTrue(filterSet.canProcess(message));
        assertTrue(filterSet.passes(message));
    }
}
