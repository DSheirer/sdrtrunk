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

package io.github.dsheirer.module.decode.tetrapol.audio;

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.audio.AudioSegment;
import io.github.dsheirer.audio.squelch.SquelchState;
import io.github.dsheirer.audio.squelch.SquelchStateEvent;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.tetrapol.message.VoiceFrame;
import io.github.dsheirer.module.decode.tetrapol.message.link.HdlcFrame;
import io.github.dsheirer.module.decode.tetrapol.message.link.VoiceChannelSignalling;
import io.github.dsheirer.protocol.Protocol;
import java.util.ArrayList;
import java.util.List;
import jmbe.frame.CorrectedTetrapolFrame;
import jmbe.frame.ICorrectedFrame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests that the TETRAPOL audio module passes the voice frames of each call to the codec.
 */
public class TetrapolAudioModuleTest
{
    private static VoiceFrame voice(int missedFrames, boolean valid, int... payloadBits)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(122);

        for(int bit : payloadBits)
        {
            message.set(bit);
        }

        return new VoiceFrame(message, 1000, valid, -1, missedFrames);
    }

    private static VoiceFrame voice(int missedFrames)
    {
        return voice(missedFrames, true);
    }

    private static VoiceChannelSignalling startSpeech()
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(64);
        message.setInt(3, IntField.length8(HdlcFrame.INFORMATION_OFFSET));
        return new VoiceChannelSignalling(message, 1000, true);
    }

    private static TestModule unsquelched()
    {
        TestModule module = new TestModule();
        module.squelch(SquelchState.UNSQUELCH);
        return module;
    }

    /**
     * The payload is v0 - v19, the two signalling bits and v20 - v119: the codec gets v0 - v119 without the signalling.
     */
    @Test
    void passesVoiceBitsWithoutSignallingBits()
    {
        TestModule module = unsquelched();
        module.receive(voice(0, true, 0, 19, 20, 21, 22, 121));
        int[] bits = module.mFrames.getFirst().getSpeechBits();
        assertEquals(120, bits.length);

        for(int x = 0; x < bits.length; x++)
        {
            assertEquals(x == 0 || x == 19 || x == 20 || x == 119 ? 1 : 0, bits[x], "Bit v" + x);
        }

        assertFalse(module.mFrames.getFirst().isBadFrame());
    }

    /**
     * An encrypted call doesn't open the squelch.
     */
    @Test
    void squelchedChannelHasNoAudio()
    {
        TestModule module = new TestModule();
        module.receive(voice(0));
        assertTrue(module.mFrames.isEmpty());
        assertTrue(module.mSegments.isEmpty());
    }

    @Test
    void invalidVoiceFrameHasNoAudio()
    {
        TestModule module = unsquelched();
        module.receive(voice(0, false));
        assertTrue(module.mFrames.isEmpty());
    }

    @Test
    void squelchClosesSegment()
    {
        TestModule module = unsquelched();
        module.receive(voice(0));
        assertFalse(module.mSegments.getFirst().completeProperty().get());
        module.squelch(SquelchState.SQUELCH);
        assertTrue(module.mSegments.getFirst().completeProperty().get());
        module.receive(voice(0));
        assertEquals(1, module.mFrames.size());
    }

    @Test
    void startSpeechAndSyncLossCloseSegment()
    {
        TestModule module = unsquelched();
        module.receive(voice(0));
        module.receive(startSpeech());
        module.receive(voice(0));
        assertEquals(2, module.mSegments.size());
        module.receive(new SyncLossMessage(1000, 0, Protocol.TETRAPOL));
        assertTrue(module.mSegments.getLast().completeProperty().get());
    }

    @Test
    void missedFramesAreBadFrames()
    {
        TestModule module = unsquelched();
        module.receive(voice(5));
        assertEquals(1, module.mFrames.size(), "A gap before the first voice frame isn't filled");
        module.receive(voice(2));
        assertEquals(List.of(false, true, true, false), module.mFrames.stream()
            .map(CorrectedTetrapolFrame::isBadFrame).toList());
        module.receive(voice(1000));
        assertEquals(15, module.mFrames.size(), "The fill is limited");
    }

    /**
     * Audio module with a stub codec that captures the frames.
     */
    private static class TestModule extends TetrapolAudioModule
    {
        private final List<CorrectedTetrapolFrame> mFrames = new ArrayList<>();
        private final List<AudioSegment> mSegments = new ArrayList<>();

        private TestModule()
        {
            super(null, new AliasList("test"));
            setAudioSegmentListener(mSegments::add);
        }

        private void squelch(SquelchState state)
        {
            getSquelchStateListener().receive(new SquelchStateEvent(state, 0));
        }

        @Override
        protected void loadConverter()
        {
            //No JMBE library for unit tests
        }

        @Override
        protected boolean hasAudioCodec()
        {
            return true;
        }

        @Override
        protected boolean isCorrectedFrameSupported()
        {
            return true;
        }

        @Override
        protected float[] getAudio(byte[] frame, ICorrectedFrame correctedFrame)
        {
            mFrames.add((CorrectedTetrapolFrame)correctedFrame);
            return new float[160];
        }
    }
}
