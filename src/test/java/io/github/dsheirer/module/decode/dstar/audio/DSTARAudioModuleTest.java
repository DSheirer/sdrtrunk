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

package io.github.dsheirer.module.decode.dstar.audio;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.audio.AudioSegment;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.DecoderFactory;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.dstar.DSTARTestSignal;
import io.github.dsheirer.module.decode.dstar.DecodeConfigDSTAR;
import io.github.dsheirer.module.decode.dstar.message.EndOfTransmission;
import io.github.dsheirer.module.decode.dstar.message.HeaderMessage;
import io.github.dsheirer.module.decode.dstar.message.VoiceFrame;
import java.util.ArrayList;
import java.util.List;
import jmbe.frame.CorrectedDStarFrame;
import jmbe.frame.ICorrectedFrame;
import org.junit.jupiter.api.Test;

/**
 * Tests that the D-STAR audio module passes the voice frames of each transmission to the codec.
 */
public class DSTARAudioModuleTest
{
    private static final int FLAG_DATA = 0x80;

    private static VoiceFrame voice(byte[] audio)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(VoiceFrame.FRAME_LENGTH);

        for(int x = 0; x < audio.length * 8; x++)
        {
            message.set(x, ((audio[x / 8] >> (x % 8)) & 1) == 1);
        }

        return new VoiceFrame(message, 1, 0);
    }

    private static HeaderMessage header(boolean data, boolean slowData)
    {
        byte[] header = DSTARTestSignal.header();

        if(data)
        {
            header[0] |= (byte)FLAG_DATA;
        }

        return new HeaderMessage(header, 0, 0, true, slowData);
    }

    @Test
    void passesVocoderFramesToCodec()
    {
        TestModule module = new TestModule();
        module.receive(header(false, false));
        byte[] audio = DSTARTestSignal.audioFrame(5);
        module.receive(voice(audio));
        assertEquals(1, module.mFrames.size());
        assertArrayEquals(audio, module.mFrames.getFirst());
        assertTrue(module.mCorrectedFrames.getFirst() instanceof CorrectedDStarFrame);
    }

    /**
     * The JMBE silence frame that D-STAR gateways send is a valid codeword only when the bits are in the expected order.
     */
    @Test
    void silenceFrameHasNoErrors()
    {
        TestModule module = new TestModule();
        module.receive(voice(new byte[]{(byte)0x9E, (byte)0x8D, 0x32, (byte)0x88, 0x26, 0x1A, 0x3F, 0x61, (byte)0xE8}));
        assertEquals(0, module.mCorrectedFrames.getFirst().getErrorCountTotal());
    }

    @Test
    void endPatternClosesSegment()
    {
        TestModule module = new TestModule();
        module.receive(voice(DSTARTestSignal.audioFrame(1)));
        AudioSegment segment = module.mSegments.getFirst();
        assertFalse(segment.completeProperty().get());
        module.receive(new EndOfTransmission(new CorrectedBinaryMessage(48), 0));
        assertTrue(segment.completeProperty().get());
    }

    @Test
    void headerStartsNewSegmentButSlowDataHeaderDoesNot()
    {
        TestModule module = new TestModule();
        module.receive(voice(DSTARTestSignal.audioFrame(1)));
        module.receive(header(false, true));
        module.receive(voice(DSTARTestSignal.audioFrame(2)));
        assertEquals(1, module.mSegments.size());
        module.receive(header(false, false));
        assertTrue(module.mSegments.getFirst().completeProperty().get());
        module.receive(voice(DSTARTestSignal.audioFrame(3)));
        assertEquals(2, module.mSegments.size());
        assertNotSame(module.mSegments.getFirst(), module.mSegments.getLast());
    }

    @Test
    void dataTransmissionIsMutedUntilItEnds()
    {
        TestModule module = new TestModule();
        module.receive(header(true, false));
        module.receive(voice(DSTARTestSignal.audioFrame(1)));
        assertTrue(module.mFrames.isEmpty());
        module.receive(new EndOfTransmission(new CorrectedBinaryMessage(48), 0));
        module.receive(voice(DSTARTestSignal.audioFrame(2)));
        assertEquals(1, module.mFrames.size());
    }

    @Test
    void configurationCopyKeepsAudioSettings()
    {
        DecodeConfigDSTAR config = new DecodeConfigDSTAR();
        config.setAGC(false);
        config.setToneGain(0.25f);
        config.setComfortNoiseGain(0.5f);
        config.setLegacyToneLevels(true);
        DecodeConfigDSTAR copy = (DecodeConfigDSTAR)DecoderFactory.copy(config);
        assertFalse(copy.isAGC());
        assertEquals(0.25f, copy.getToneGain());
        assertEquals(0.5f, copy.getComfortNoiseGain());
        assertTrue(copy.isLegacyToneLevels());
        assertTrue(DecoderType.DSTAR.providesMBEAudioFrames());
    }

    /**
     * Audio module with a stub codec that captures the frames.
     */
    private static class TestModule extends DSTARAudioModule
    {
        private final List<byte[]> mFrames = new ArrayList<>();
        private final List<ICorrectedFrame> mCorrectedFrames = new ArrayList<>();
        private final List<AudioSegment> mSegments = new ArrayList<>();

        private TestModule()
        {
            super(null, new AliasList("test"));
            setAudioSegmentListener(mSegments::add);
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
            mFrames.add(frame);
            mCorrectedFrames.add(correctedFrame);
            return new float[160];
        }
    }
}
