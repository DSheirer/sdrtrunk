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

package io.github.dsheirer.module.decode.edacs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.module.decode.edacs.message.provoice.FrameMessage;
import io.github.dsheirer.module.decode.edacs.type.VoiceMode;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests the EDACS decode configuration's ProVoice voice marker and logical channel number (LCN) frequency list.
 */
class DecodeConfigEDACSTest
{
    @Test
    void voiceModeDefaultsToAuto()
    {
        //Auto follows the grant.  Analog as the default would play ProVoice calls through the analog decoder.
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        assertEquals(VoiceMode.AUTO, config.getVoiceMode());
        assertEquals(VoiceMode.PROVOICE, config.resolveVoiceMode(true));
        assertEquals(VoiceMode.ANALOG, config.resolveVoiceMode(false));

        config.setVoiceMode(null);
        assertEquals(VoiceMode.AUTO, config.getVoiceMode());
    }

    @Test
    void eskDefaultsToOff()
    {
        //A playlist saved before the setting existed has no esk attribute and must keep decoding as before
        assertEquals(false, new DecodeConfigEDACS().isEsk());
    }

    @Test
    void voiceMarkerDefaultsToTheKnownValue()
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        assertEquals("2175", config.getProVoiceVoiceMarker());
        assertEquals(0x2175, config.getProVoiceVoiceMarkerValue());
    }

    @Test
    void emptyVoiceMarkerDisablesTheCheck()
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setProVoiceVoiceMarker("");
        assertEquals("", config.getProVoiceVoiceMarker());
        assertEquals(FrameMessage.VOICE_MARKER_NONE, config.getProVoiceVoiceMarkerValue());
    }

    @Test
    void voiceMarkerIsNormalizedHexadecimal()
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setProVoiceVoiceMarker(" a5f ");
        assertEquals("A5F", config.getProVoiceVoiceMarker());
        assertEquals(0xA5F, config.getProVoiceVoiceMarkerValue());
    }

    @Test
    void invalidVoiceMarkerDisablesTheCheck()
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setProVoiceVoiceMarker("12345");
        assertEquals("", config.getProVoiceVoiceMarker());
        config.setProVoiceVoiceMarker("zz");
        assertEquals("", config.getProVoiceVoiceMarker());
    }

    @Test
    void nullVoiceMarkerKeepsTheDefault()
    {
        //A playlist saved before the setting existed has no value
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setProVoiceVoiceMarker(null);
        assertEquals("2175", config.getProVoiceVoiceMarker());
    }

    @Test
    void frequencyIsLookedUpByLogicalChannelNumber()
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setLcnFrequencies("851175000,851225000,,853900000");
        assertEquals(851175000L, config.getFrequency(1));
        assertEquals(851225000L, config.getFrequency(2));
        assertEquals(0L, config.getFrequency(3), "an LCN with no frequency");
        assertEquals(853900000L, config.getFrequency(4));
        assertEquals(0L, config.getFrequency(5), "an LCN beyond the list");
        assertEquals(0L, config.getFrequency(0), "LCNs start at 1");
    }

    @Test
    void malformedFrequenciesAreLcnsWithoutAFrequency()
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setLcnFrequencies(" 851175000 ,abc,,851225000,");
        assertEquals(851175000L, config.getFrequency(1), "spaces are ignored");
        assertEquals(0L, config.getFrequency(2), "not a number");
        assertEquals(0L, config.getFrequency(3), "empty");
        assertEquals(851225000L, config.getFrequency(4));
        assertEquals(0L, config.getFrequency(5));

        config.setLcnFrequencies(null);
        assertEquals("", config.getLcnFrequencies());
        assertEquals(0L, config.getFrequency(1));
    }

    @Test
    void frequencyIsHertzOrMegahertzWithADecimalPoint()
    {
        assertEquals(851175000L, DecodeConfigEDACS.parseFrequency("851175000"));
        assertEquals(851175000L, DecodeConfigEDACS.parseFrequency(" 851.175 "));
        assertEquals(851012500L, DecodeConfigEDACS.parseFrequency("851.0125"));
        assertEquals(866000000L, DecodeConfigEDACS.parseFrequency("866.0"));
        assertEquals(0L, DecodeConfigEDACS.parseFrequency(""));
        assertEquals(0L, DecodeConfigEDACS.parseFrequency(null));
        assertEquals(0L, DecodeConfigEDACS.parseFrequency("0"));

        //Megahertz without a decimal point, kilohertz, and anything else are not a frequency, and are never taken for
        //a small number of Hertz
        for(String entry : List.of("851", "851175", "851.175 MHz", "851,175", "851.1750001", "-851175000", "abc",
            "0x32BC0558", "99999999999"))
        {
            assertEquals(DecodeConfigEDACS.NOT_A_FREQUENCY, DecodeConfigEDACS.parseFrequency(entry), entry);
        }

        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setLcnFrequencies("851.175,851225000");
        assertEquals(851175000L, config.getFrequency(1));
        assertEquals(851225000L, config.getFrequency(2));
    }

    @Test
    void typedLinesAreStoredAsACommaSeparatedList()
    {
        assertEquals("851175000,,851.225,851.2375",
            DecodeConfigEDACS.lcnFrequenciesFromLines("851175000\n\n 851.225 \r\n851,2375\n\n"));
        assertEquals("851175000", DecodeConfigEDACS.lcnFrequenciesFromLines("851 175 000"));

        //A stored list that is pasted on one line keeps its entries
        assertEquals("851175000,851225000", DecodeConfigEDACS.lcnFrequenciesFromLines("851175000, 851225000"));
        assertEquals("851.175,851.225,851.2375", DecodeConfigEDACS.lcnFrequenciesFromLines("851.175,851.225,851.2375"));
        assertEquals("", DecodeConfigEDACS.lcnFrequenciesFromLines(null));
    }

    @Test
    void entriesThatCanNotBeUsedAreReported()
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setLcnFrequencies("851175000,,851.225");
        assertTrue(config.getLcnFrequencyProblems().isEmpty(), "an empty entry is an LCN that is not used");
        assertTrue(new DecodeConfigEDACS().getLcnFrequencyProblems().isEmpty());

        config.setLcnFrequencies("851175000, 851 ,,abc");
        assertEquals(List.of("LCN 2: [851] is not a frequency", "LCN 4: [abc] is not a frequency"),
            config.getLcnFrequencyProblems());
        assertEquals(0L, config.getFrequency(2));

        //An EDACS site has at most 25 LCNs
        config.setLcnFrequencies("851175000,".repeat(26));
        assertEquals(List.of("26 entries: only LCN 1 to 25 are used"), config.getLcnFrequencyProblems());
    }
}
