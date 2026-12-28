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

import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import io.github.dsheirer.module.decode.DecoderFactory;
import io.github.dsheirer.module.decode.edacs.message.provoice.FrameMessage;
import io.github.dsheirer.module.decode.edacs.type.Addressing;
import io.github.dsheirer.module.decode.edacs.type.SignalRate;
import io.github.dsheirer.module.decode.edacs.type.VoiceMode;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests the EDACS decode configuration's ProVoice voice marker and logical channel number (LCN) frequency list.
 */
class DecodeConfigEDACSTest
{
    @Test
    void defaults()
    {
        //A playlist that was saved before a setting existed has no value for it
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        assertEquals(VoiceMode.AUTO, config.getVoiceMode());
        assertEquals(VoiceMode.PROVOICE, config.resolveVoiceMode(true));
        assertEquals(VoiceMode.ANALOG, config.resolveVoiceMode(false));
        assertEquals(false, config.isEsk());
        assertEquals(0x2175, config.getProVoiceVoiceMarkerValue());

        assertEquals(Addressing.EXTENDED, config.getAddressing());
        assertEquals(SignalRate.WIDEBAND, config.getSignalRate());
        assertEquals(9600, config.getBitRate());

        config.setAddressing(null);
        assertEquals(Addressing.EXTENDED, config.getAddressing());
        config.setSignalRate(null);
        assertEquals(SignalRate.WIDEBAND, config.getSignalRate());
        config.setVoiceMode(null);
        assertEquals(VoiceMode.AUTO, config.getVoiceMode());
        config.setProVoiceVoiceMarker(null);
        assertEquals("2175", config.getProVoiceVoiceMarker());
    }

    @Test
    void voiceMarkerIsNormalizedHexadecimal()
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setProVoiceVoiceMarker(" a5f ");
        assertEquals("A5F", config.getProVoiceVoiceMarker());
        assertEquals(0xA5F, config.getProVoiceVoiceMarkerValue());

        //An empty marker, or one that is not a marker, disables the check
        for(String marker : List.of("", "12345", "zz"))
        {
            config.setProVoiceVoiceMarker(marker);
            assertEquals("", config.getProVoiceVoiceMarker());
            assertEquals(FrameMessage.VOICE_MARKER_NONE, config.getProVoiceVoiceMarkerValue());
        }
    }

    @Test
    void frequencyIsLookedUpByLogicalChannelNumber()
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setLcnFrequencies(" 851175000 ,851.225,,abc,853900000");
        assertEquals(851175000L, config.getFrequency(1));
        assertEquals(851225000L, config.getFrequency(2), "megahertz with a decimal point");
        assertEquals(0L, config.getFrequency(3), "an LCN with no frequency");
        assertEquals(0L, config.getFrequency(4), "not a frequency");
        assertEquals(853900000L, config.getFrequency(5));
        assertEquals(0L, config.getFrequency(6), "an LCN beyond the list");
        assertEquals(0L, config.getFrequency(0), "LCNs start at 1");

        config.setLcnFrequencies(null);
        assertEquals("", config.getLcnFrequencies());
        assertEquals(0L, config.getFrequency(1));
    }

    @Test
    void entriesThatAreNotAFrequencyAreReported()
    {
        assertTrue(DecodeConfigEDACS.getLcnFrequencyProblems("851175000,,851.225,866.0").isEmpty());
        assertTrue(DecodeConfigEDACS.getLcnFrequencyProblems(null).isEmpty());

        //Megahertz without a decimal point, kilohertz, two values in one entry, and anything else
        List<String> problems = DecodeConfigEDACS.getLcnFrequencyProblems(
            "851175000,851,851175,851175000851225000,851.175 MHz,abc");
        assertEquals(5, problems.size());
        assertTrue(problems.getFirst().contains("LCN 2"), problems.getFirst());
    }

    @Test
    void addressingAndSignalRateAreSavedAndCopied() throws Exception
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setAddressing(Addressing.STANDARD);
        config.setSignalRate(SignalRate.NARROWBAND);
        assertEquals(4800, config.getBitRate());

        XmlMapper mapper = new XmlMapper();
        String xml = mapper.writeValueAsString(config);
        DecodeConfigEDACS read = mapper.readValue(xml, DecodeConfigEDACS.class);
        assertEquals(Addressing.STANDARD, read.getAddressing(), xml);
        assertEquals(SignalRate.NARROWBAND, read.getSignalRate(), xml);

        DecodeConfigEDACS copy = (DecodeConfigEDACS)DecoderFactory.copy(config);
        assertEquals(Addressing.STANDARD, copy.getAddressing());
        assertEquals(SignalRate.NARROWBAND, copy.getSignalRate());

        //A playlist from before the settings existed
        String old = xml.replaceAll(" (addressing|signal_rate)=\"[^\"]*\"", "");
        assertTrue(!old.equals(xml), xml);
        read = mapper.readValue(old, DecodeConfigEDACS.class);
        assertEquals(Addressing.EXTENDED, read.getAddressing());
        assertEquals(SignalRate.WIDEBAND, read.getSignalRate());
    }
}
