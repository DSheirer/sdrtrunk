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

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.audio.squelch.SquelchState;
import io.github.dsheirer.audio.squelch.SquelchStateEvent;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.EndOfTransmission;
import io.github.dsheirer.module.decode.edacs.message.provoice.VoiceMessage;
import io.github.dsheirer.protocol.Protocol;
import jmbe.frame.ICorrectedFrame;
import org.junit.jupiter.api.Test;

/**
 * Tests that the ProVoice audio module mutes an encrypted transmission, and only that transmission.
 */
class EDACSProVoiceAudioModuleTest
{
    private static final long CLEAR_IV = 0x6969696969696969L;
    private static final long[] ENCRYPTED_IV = {0xE76830C9CBE8892CL, 0xAB4EC8EBCB157529L, 0x3C22D9F7ED84F6EDL};

    /** Each ProVoice voice message has 4 voice frames */
    private static final int FRAMES_PER_MESSAGE = 4;

    private static VoiceMessage voice(long initializationVector)
    {
        return new VoiceMessage(EDACSTestFrames.proVoice(0x2175, initializationVector), 0);
    }

    /**
     * Creates a module that has received an encrypted transmission, and a clear frame that is muted with it.
     */
    private static TestAudioModule moduleAfterEncryptedVoice()
    {
        TestAudioModule module = new TestAudioModule();
        module.setAudioSegmentListener(audioSegment -> {});

        for(long iv : ENCRYPTED_IV)
        {
            module.receive(voice(iv));
        }

        module.receive(voice(CLEAR_IV));
        assertEquals(0, module.mFramesProduced, "voice is muted once the transmission is found encrypted");
        return module;
    }

    @Test
    void clearVoiceIsPlayed()
    {
        TestAudioModule module = new TestAudioModule();
        module.setAudioSegmentListener(audioSegment -> {});
        module.receive(voice(CLEAR_IV));
        assertEquals(FRAMES_PER_MESSAGE, module.mFramesProduced);
    }

    @Test
    void clearTransmissionAfterAnEncryptedOneIsPlayed()
    {
        //The channel is squelched for the encrypted transmission, so no squelch event comes between the two.  The end
        //of the transmission is a loss of sync, or the dotting that the site sends when it drops the channel.
        for(IMessage end : new IMessage[]{new SyncLossMessage(0, 96, Protocol.EDACS),
            new EndOfTransmission(new CorrectedBinaryMessage(EndOfTransmission.DOTTING_LENGTH), 0)})
        {
            TestAudioModule module = moduleAfterEncryptedVoice();
            module.receive(end);
            module.receive(voice(CLEAR_IV));
            assertEquals(FRAMES_PER_MESSAGE, module.mFramesProduced, end.toString());
        }
    }

    @Test
    void eachTransmissionHasItsOwnAudioSegment()
    {
        TestAudioModule module = new TestAudioModule();
        int[] segments = {0};
        module.setAudioSegmentListener(audioSegment -> segments[0]++);
        module.receive(voice(CLEAR_IV));
        module.receive(voice(CLEAR_IV));
        assertEquals(1, segments[0]);

        //With the channel state held in ENCRYPTED by an earlier transmission, no squelch event ends this one
        module.receive(new SyncLossMessage(0, 96, Protocol.EDACS));
        module.receive(voice(CLEAR_IV));
        assertEquals(2, segments[0]);
    }

    @Test
    void squelchEndsTheEncryptedTransmission()
    {
        TestAudioModule module = moduleAfterEncryptedVoice();
        module.getSquelchStateListener().receive(SquelchStateEvent.create(SquelchState.SQUELCH, 0));
        module.receive(voice(CLEAR_IV));
        assertEquals(FRAMES_PER_MESSAGE, module.mFramesProduced);
    }

    @Test
    void encryptedFramesAreNotPlayedBeforeTheTransmissionIsFoundEncrypted()
    {
        TestAudioModule module = new TestAudioModule();
        module.setAudioSegmentListener(audioSegment -> {});
        module.receive(voice(ENCRYPTED_IV[0]));
        module.receive(voice(ENCRYPTED_IV[1]));
        assertEquals(0, module.mFramesProduced);
    }

    /**
     * ProVoice audio module with a stub audio codec that counts the synthesized voice frames.
     */
    private static class TestAudioModule extends EDACSProVoiceAudioModule
    {
        private int mFramesProduced;

        TestAudioModule()
        {
            super(null, new AliasList("test"));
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
            return false;
        }

        @Override
        protected float[] getAudio(byte[] frame, ICorrectedFrame correctedFrame)
        {
            mFramesProduced++;
            return new float[160];
        }
    }
}
