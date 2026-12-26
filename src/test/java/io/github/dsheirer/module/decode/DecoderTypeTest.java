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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.module.decode.config.AuxDecodeConfiguration;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class DecoderTypeTest
{
    @Test
    void sortedPrimaryDecodersAreCompleteAndAlphabetical()
    {
        List<DecoderType> sorted = DecoderType.getSortedPrimaryDecoders();
        assertEquals(DecoderType.PRIMARY_DECODERS, EnumSet.copyOf(sorted));
        assertEquals(DecoderType.PRIMARY_DECODERS.size(), sorted.size());

        for(int x = 1; x < sorted.size(); x++)
        {
            assertTrue(sorted.get(x - 1).getDisplayString().compareToIgnoreCase(sorted.get(x).getDisplayString()) < 0);
        }
    }

    @Test
    void dgpsIsOnlyAPrimaryDecoder()
    {
        assertTrue(DecoderType.PRIMARY_DECODERS.contains(DecoderType.DGPS));
        assertFalse(DecoderType.AUX_DECODERS.contains(DecoderType.DGPS));

        //A channel saved with the DGPS auxiliary decoder still starts, with its other auxiliary decoders
        AuxDecodeConfiguration saved = new AuxDecodeConfiguration();
        saved.addAuxDecoder(DecoderType.DGPS);
        assertTrue(DecoderFactory.getAuxiliaryDecoders(saved).isEmpty());
        saved.addAuxDecoder(DecoderType.MDC1200);
        assertEquals(2, DecoderFactory.getAuxiliaryDecoders(saved).size());
    }
}
