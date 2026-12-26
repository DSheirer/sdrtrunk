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
package io.github.dsheirer.module.decode.moto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.module.decode.moto.channel.MotorolaTypeIIChannel;
import io.github.dsheirer.module.decode.moto.message.AnalogGroupGrant;
import io.github.dsheirer.module.decode.moto.message.AutomaticMultipleSiteSelect;
import io.github.dsheirer.module.decode.moto.message.ChannelGrant;
import io.github.dsheirer.module.decode.moto.message.SystemInformation;
import io.github.dsheirer.module.decode.moto.message.Words;
import io.github.dsheirer.source.config.SourceConfigTuner;
import org.junit.jupiter.api.Test;

/**
 * Tests the site setting of a Motorola Type II channel: when a site is set and the control channel announces another
 * site, its calls are not followed.
 */
class MotorolaTypeIIDecoderStateSiteTest
{
    /**
     * Decoder state with a traffic channel manager that counts the grants it is given.
     */
    private static class Fixture
    {
        private final MotorolaTypeIIDecoderState mState;
        private int mGrants;

        Fixture(int site)
        {
            DecodeConfigMotorolaTypeII config = new DecodeConfigMotorolaTypeII();
            config.setSite(site);
            Channel parent = new Channel("control");
            parent.setDecodeConfiguration(config);
            SourceConfigTuner sourceConfig = new SourceConfigTuner();
            sourceConfig.setFrequency(854_562_500);
            parent.setSourceConfiguration(sourceConfig);
            MotorolaTypeIITrafficChannelManager manager = new MotorolaTypeIITrafficChannelManager(parent, config)
            {
                @Override
                public void processChannelGrant(ChannelGrant channelGrant, IdentifierCollection identifiers,
                                                MotorolaTypeIIChannel channel)
                {
                    mGrants++;
                }
            };
            mState = new MotorolaTypeIIDecoderState(config, manager);
        }

        /**
         * System information for this site, with the site sent counting from 0.
         */
        void announce(int site)
        {
            mState.receive(new SystemInformation(0L, Words.word(0x0D14, true, 0x308),
                Words.word(((site - 1) << 10) | (5 << 7) | 0x1C, true, 0x320), Words.word(0x6000 | 202, false, 0x30B)));
        }

        int grant()
        {
            mState.receive(new AnalogGroupGrant(0L, Words.word(0x1234, true, 0x308), Words.word(0x4D20, true, 100)));
            return mGrants;
        }
    }

    @Test
    void callsOfAnySiteAreFollowedWhenNoSiteIsSet()
    {
        Fixture fixture = new Fixture(DecodeConfigMotorolaTypeII.SITE_ANY);
        assertEquals(1, fixture.grant());
        fixture.announce(7);
        assertFalse(fixture.mState.isOtherSite());
        assertEquals(2, fixture.grant());
    }

    @Test
    void callsAreFollowedUntilASiteIsAnnouncedAndWhenItIsTheSiteThatIsSet()
    {
        Fixture fixture = new Fixture(5);
        assertEquals(1, fixture.grant(), "No site announced yet");
        fixture.announce(5);
        assertEquals(5, fixture.mState.getSite());
        assertFalse(fixture.mState.isOtherSite());
        assertEquals(2, fixture.grant());
    }

    @Test
    void callsOfAnotherSiteAreNotFollowed()
    {
        Fixture fixture = new Fixture(5);
        fixture.announce(7);
        assertTrue(fixture.mState.isOtherSite());
        assertEquals(0, fixture.grant());
        assertTrue(fixture.mState.getActivitySummary().contains("Calls Not Followed"));
    }

    @Test
    void aDifferentSiteHasToBeAnnouncedTwiceInARow()
    {
        Fixture fixture = new Fixture(5);
        fixture.announce(5);
        fixture.announce(7);
        assertFalse(fixture.mState.isOtherSite(), "One announcement can be a misread word");
        assertEquals(1, fixture.grant());
        fixture.announce(5);
        fixture.announce(7);
        assertFalse(fixture.mState.isOtherSite(), "Not twice in a row");
        fixture.announce(7);
        assertTrue(fixture.mState.isOtherSite());
        assertEquals(1, fixture.grant());
        fixture.announce(5);
        fixture.announce(5);
        assertFalse(fixture.mState.isOtherSite());
        assertEquals(2, fixture.grant());
    }

    @Test
    void theSiteOfAutomaticMultipleSiteSelectCounts()
    {
        Fixture fixture = new Fixture(5);
        fixture.mState.receive(new AutomaticMultipleSiteSelect(0L,
            Words.word(0x0D14, true, AutomaticMultipleSiteSelect.COMMAND_MINIMUM + 6)));
        assertEquals(7, fixture.mState.getSite());
        assertTrue(fixture.mState.isOtherSite());
    }

    @Test
    void siteIsKeptWhenAChannelIsCopied()
    {
        DecodeConfigMotorolaTypeII config = new DecodeConfigMotorolaTypeII();
        config.setSite(14);
        DecodeConfigMotorolaTypeII copy =
            (DecodeConfigMotorolaTypeII)io.github.dsheirer.module.decode.DecoderFactory.copy(config);
        assertEquals(14, copy.getSite());
    }
}
