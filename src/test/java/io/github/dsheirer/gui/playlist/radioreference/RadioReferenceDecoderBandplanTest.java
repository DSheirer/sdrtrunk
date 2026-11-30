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

package io.github.dsheirer.gui.playlist.radioreference;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.dsheirer.module.decode.moto.type.BandplanType;
import io.github.dsheirer.rrapi.type.Site;
import io.github.dsheirer.rrapi.type.SiteFrequency;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests the Motorola Type II band plan that a radio reference site is imported with.
 */
class RadioReferenceDecoderBandplanTest
{
    private static Site site(double... megahertz)
    {
        Site site = new Site();
        site.setSiteFrequencies(java.util.Arrays.stream(megahertz).mapToObj(value -> {
            SiteFrequency frequency = new SiteFrequency();
            frequency.setFrequency(value);
            return frequency;
        }).toList());
        return site;
    }

    @Test
    void nineHundredMegahertzSiteGetsTheNineHundredPlan()
    {
        assertEquals(BandplanType.NINE_HUNDRED, RadioReferenceDecoder.getMotorolaTypeIIBandplanType(
            site(935.0125, 936.5, 938.9875)));
    }

    @Test
    void eightHundredMegahertzSiteGetsTheRebandedPlan()
    {
        assertEquals(BandplanType.EIGHT_HUNDRED_REBANDED, RadioReferenceDecoder.getMotorolaTypeIIBandplanType(
            site(854.5625, 856.7125)));
        assertEquals(BandplanType.EIGHT_HUNDRED_REBANDED, RadioReferenceDecoder.getMotorolaTypeIIBandplanType(
            new Site()));
    }
}
