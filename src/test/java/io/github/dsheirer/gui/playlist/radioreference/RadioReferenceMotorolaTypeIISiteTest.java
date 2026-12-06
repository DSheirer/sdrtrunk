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

import io.github.dsheirer.module.decode.moto.DecodeConfigMotorolaTypeII;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.rrapi.type.Site;
import org.junit.jupiter.api.Test;

/**
 * Tests the option to set the site number of a Motorola Type II channel from the radio reference site.
 */
class RadioReferenceMotorolaTypeIISiteTest
{
    private static Site site(int number)
    {
        Site site = new Site();
        site.setSiteNumber(number);
        return site;
    }

    @Test
    void theSiteNumberIsSetWhenTheOptionIsSelected()
    {
        DecodeConfigMotorolaTypeII config = new DecodeConfigMotorolaTypeII();
        RadioReferenceDecoder.setMotorolaTypeIISite(config, site(22), true);
        assertEquals(22, config.getSite());
    }

    @Test
    void theSiteStaysAtAnyWhenTheOptionIsNotSelected()
    {
        DecodeConfigMotorolaTypeII config = new DecodeConfigMotorolaTypeII();
        RadioReferenceDecoder.setMotorolaTypeIISite(config, site(22), false);
        assertEquals(DecodeConfigMotorolaTypeII.SITE_ANY, config.getSite());
    }

    @Test
    void otherConfigurationsAndAMissingSiteAreLeftAlone()
    {
        RadioReferenceDecoder.setMotorolaTypeIISite(new DecodeConfigNBFM(), site(22), true);
        DecodeConfigMotorolaTypeII config = new DecodeConfigMotorolaTypeII();
        RadioReferenceDecoder.setMotorolaTypeIISite(config, null, true);
        assertEquals(DecodeConfigMotorolaTypeII.SITE_ANY, config.getSite());
    }
}
