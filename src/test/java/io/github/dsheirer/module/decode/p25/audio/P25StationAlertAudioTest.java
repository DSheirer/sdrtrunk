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
package io.github.dsheirer.module.decode.p25.audio;

import io.github.dsheirer.identifier.talkgroup.UnknownTalkgroupIdentifier;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25Phase1;
import io.github.dsheirer.module.decode.tonealert.StationAlertLog;
import io.github.dsheirer.module.decode.tonealert.StationAlertMessage;
import io.github.dsheirer.module.decode.tonealert.StationAlertToneSet;
import io.github.dsheirer.protocol.Protocol;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Station alert on decoded P25 call audio: mute other talkgroups, alert on the configured page, and keep the paged
 * talkgroup open for the following call.
 */
public class P25StationAlertAudioTest
{
    private static final int BUFFER = 160;

    @Test
    void pageAlertsAndHoldsTheSameTalkgroup()
    {
        DecodeConfigP25Phase1 config = config();
        AtomicLong clock = new AtomicLong(1_000_000);
        List<IMessage> messages = new ArrayList<>();
        P25StationAlertHold hold = new P25StationAlertHold();
        P25StationAlertAudio audio = new P25StationAlertAudio(config, "78 FD DISP", Protocol.APCO25, 0, hold,
            messages::add, clock::get, StationAlertLog::getDefault);
        audio.setTalkgroup(new UnknownTalkgroupIdentifier(2763));

        assertFalse(anyPlayed(audio, voice(400), clock), "voice before the page stays muted");
        assertTrue(anyPlayed(audio, page(435.8, 1103.1), clock), "the page opens the audio");
        assertTrue(messages.stream().anyMatch(StationAlertMessage.class::isInstance));
        audio.callEnded();

        P25StationAlertAudio followUp = new P25StationAlertAudio(config, "78 FD DISP", Protocol.APCO25, 0, hold,
            messages::add, clock::get, StationAlertLog::getDefault);
        followUp.setTalkgroup(new UnknownTalkgroupIdentifier(2763));
        assertTrue(anyPlayed(followUp, voice(400), clock), "the following call on the paged talkgroup plays");
        followUp.callEnded();

        P25StationAlertAudio other = new P25StationAlertAudio(config, "78 FD DISP", Protocol.APCO25, 0, hold,
            messages::add, clock::get, StationAlertLog::getDefault);
        other.setTalkgroup(new UnknownTalkgroupIdentifier(1001));
        assertFalse(anyPlayed(other, voice(400), clock), "another talkgroup stays muted");
        other.callEnded();
        audio.finish();
        followUp.finish();
        other.finish();
    }

    @Test
    void copyKeepsStationAlertSettings()
    {
        DecodeConfigP25Phase1 original = config();
        DecodeConfigP25Phase1 copy = new DecodeConfigP25Phase1();
        original.copyStationAlertTo(copy);
        assertTrue(copy.isToneAlertConfigured());
        assertTrue(copy.getToneAlertToneSets().getFirst().getToneA() == 435.8);
        copy.getToneAlertToneSets().getFirst().setToneA(1);
        assertTrue(original.getToneAlertToneSets().getFirst().getToneA() == 435.8);
    }

    private static DecodeConfigP25Phase1 config()
    {
        DecodeConfigP25Phase1 config = new DecodeConfigP25Phase1();
        config.setToneAlertEnabled(true);
        config.setToneAlertHoldSeconds(30);
        config.setToneAlertRecordTransmissions(false);
        StationAlertToneSet toneSet = new StationAlertToneSet();
        toneSet.setLabel("Champion Off Duty");
        toneSet.setToneA(435.8);
        toneSet.setToneB(1103.1);
        toneSet.setMinimumAMilliseconds(600);
        toneSet.setMinimumBMilliseconds(600);
        config.setToneAlertToneSets(List.of(toneSet));
        return config;
    }

    private static boolean anyPlayed(P25StationAlertAudio audio, float[] samples, AtomicLong clock)
    {
        boolean played = false;

        for(int offset = 0; offset + BUFFER <= samples.length; offset += BUFFER)
        {
            float[] buffer = new float[BUFFER];
            System.arraycopy(samples, offset, buffer, 0, BUFFER);
            clock.addAndGet(20);
            float[] play = audio.process(buffer);

            if(play != null)
            {
                played = true;
                assertNotNull(play);
            }
            else
            {
                assertNull(play);
            }
        }

        return played;
    }

    private static float[] page(double toneA, double toneB)
    {
        return concat(tone(toneA, 1000), tone(toneB, 3000));
    }

    private static float[] tone(double frequency, int milliseconds)
    {
        float[] audio = new float[milliseconds * 8];

        for(int x = 0; x < audio.length; x++)
        {
            audio[x] = (float)(0.4 * Math.sin(2 * Math.PI * frequency * x / 8000.0));
        }

        return audio;
    }

    private static float[] voice(int milliseconds)
    {
        float[] audio = new float[milliseconds * 8];
        double phase = 0;

        for(int x = 0; x < audio.length; x++)
        {
            phase += 2 * Math.PI * 180 / 8000.0;
            audio[x] = (float)(0.2 * Math.sin(phase) + 0.1 * Math.sin(phase * 2) + 0.05 * Math.sin(phase * 3));
        }

        return audio;
    }

    private static float[] concat(float[] first, float[] second)
    {
        float[] audio = new float[first.length + second.length];
        System.arraycopy(first, 0, audio, 0, first.length);
        System.arraycopy(second, 0, audio, first.length, second.length);
        return audio;
    }
}
