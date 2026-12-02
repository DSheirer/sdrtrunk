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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.alias.id.radio.RadioFormat;
import io.github.dsheirer.alias.id.radio.RadioFormatter;
import io.github.dsheirer.alias.id.talkgroup.TalkgroupFormat;
import io.github.dsheirer.alias.id.talkgroup.TalkgroupFormatter;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.module.Module;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSRadio;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSTalkgroup;
import io.github.dsheirer.module.decode.edacs.type.VoiceMode;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.record.RecorderFactory;
import io.github.dsheirer.record.RecorderType;
import io.github.dsheirer.record.config.RecordConfiguration;
import io.github.dsheirer.settings.identifier.IntegerFormat;
import io.github.dsheirer.settings.identifier.talkgroup.EDACSTalkgroupFormatter;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.text.ParseException;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests the places where the EDACS decoder is registered with the rest of the application: the JMBE library prompt,
 * the alias identifiers and their formats, and the recorders of a traffic channel.
 */
class EDACSRegistrationTest
{
    @Test
    void edacsUsesTheJmbeAudioCodec()
    {
        //ProVoice audio needs the JMBE library, so the channel start asks for it as it does for the other protocols
        assertTrue(DecoderType.EDACS.providesMBEAudioFrames());
    }

    @Test
    void edacsTalkgroupsAndRadiosCanBeAliased()
    {
        assertTrue(Protocol.TALKGROUP_PROTOCOLS.contains(Protocol.EDACS));
        assertTrue(Protocol.RADIO_ID_PROTOCOLS.contains(Protocol.EDACS));

        //Extended Addressing has 16-bit talkgroups and 20-bit radio IDs
        TalkgroupFormat talkgroup = TalkgroupFormat.get(Protocol.EDACS);
        assertEquals(TalkgroupFormat.EDACS, talkgroup);
        assertTrue(talkgroup.isValid(0));
        assertTrue(talkgroup.isValid(0xFFFF));
        assertFalse(talkgroup.isValid(0x10000));

        RadioFormat radio = RadioFormat.get(Protocol.EDACS);
        assertEquals(RadioFormat.EDACS, radio);
        assertFalse(radio.isValid(0));
        assertTrue(radio.isValid(1));
        assertTrue(radio.isValid(0xFFFFF));
        assertFalse(radio.isValid(0x100000));
    }

    @Test
    void edacsIdentifiersAreFormattedAndParsed() throws ParseException
    {
        assertEquals("530", TalkgroupFormatter.format(Protocol.EDACS, 530));
        assertEquals(530, TalkgroupFormatter.parse(Protocol.EDACS, "530"));
        assertEquals("1048575", RadioFormatter.format(Protocol.EDACS, 0xFFFFF));
        assertEquals(1048575, RadioFormatter.parse(Protocol.EDACS, "1048575"));

        //A protocol without a formatter of its own is formatted as decimal whatever the format
        assertEquals("212", TalkgroupFormatter.format(Protocol.EDACS, 530, IntegerFormat.HEXADECIMAL));
        assertEquals("E0F", RadioFormatter.format(Protocol.EDACS, 3599, IntegerFormat.HEXADECIMAL));

        EDACSTalkgroup talkgroup = new EDACSTalkgroup(530);
        assertEquals("530", EDACSTalkgroupFormatter.format(talkgroup, IntegerFormat.DECIMAL, false));
        assertEquals("00530", EDACSTalkgroupFormatter.format(talkgroup, IntegerFormat.DECIMAL, true));
        assertEquals("0212", EDACSTalkgroupFormatter.format(talkgroup, IntegerFormat.HEXADECIMAL, true));

        EDACSRadio radio = new EDACSRadio(3599, Role.FROM);
        assertEquals("3599", EDACSTalkgroupFormatter.format(radio, IntegerFormat.DECIMAL, false));
        assertEquals("0003599", EDACSTalkgroupFormatter.format(radio, IntegerFormat.DECIMAL, true));
        assertEquals("00E0F", EDACSTalkgroupFormatter.format(radio, IntegerFormat.HEXADECIMAL, true));
    }

    private static Channel trafficChannel(VoiceMode voiceMode)
    {
        Channel channel = new Channel("EDACS-T", Channel.ChannelType.TRAFFIC);
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setVoiceMode(voiceMode);
        channel.setDecodeConfiguration(config);
        SourceConfigTuner source = new SourceConfigTuner();
        source.setFrequency(851175000L);
        channel.setSourceConfiguration(source);
        RecordConfiguration record = new RecordConfiguration();
        record.addRecorder(RecorderType.TRAFFIC_MBE_CALL_SEQUENCE);
        channel.setRecordConfiguration(record);
        return channel;
    }

    @Test
    void onlyAProVoiceTrafficChannelRecordsVoiceFrames()
    {
        List<Module> proVoice = RecorderFactory.getRecorders(null, trafficChannel(VoiceMode.PROVOICE));
        assertEquals(1, proVoice.size());
        assertTrue(proVoice.getFirst() instanceof EDACSProVoiceCallSequenceRecorder);

        //An analog call has no voice frames, and its recorder would have nothing to write
        assertTrue(RecorderFactory.getRecorders(null, trafficChannel(VoiceMode.ANALOG)).isEmpty());
    }
}
