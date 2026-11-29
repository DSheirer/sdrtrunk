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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.FrameMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.EndOfTransmission;
import io.github.dsheirer.module.decode.edacs.message.provoice.SignallingMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.VoiceMessage;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import jmbe.frame.CorrectedProVoiceFrame;
import org.junit.jupiter.api.Test;

/**
 * Tests the ProVoice traffic channel decoder against a synthesized demodulated signal: 9600 baud two-level data at
 * 5 samples per symbol, one 768-bit ProVoice frame every 80 milliseconds.
 */
class EDACSProVoiceDecoderTest
{
    private static final String SYNC = "13131333111311311133113311331133";
    private static final int FRAME_PERIOD_BITS = 768;
    private static final int MARKER_OFFSET = 464;
    private static final int IV_OFFSET = 64;
    private static final int VOICE_MARKER = 0x2175;
    private static final int SIGNALLING_MARKER = 0xAA55;
    private static final int SAMPLES_PER_SYMBOL = EDACSTestFrames.SAMPLES_PER_SYMBOL;

    /**
     * The 4 voice frames that the first frame of frames() deinterleaves to.  These were produced by the frame by
     * frame deinterleave that the VoiceMessage lookup table replaced.
     */
    private static final String[] FIRST_FRAME_VOICE_FRAMES = {"C63E80F61A3975A77A8B56DE479000381C009A0CCE",
        "5D3B409CC37A0509CE63A9A4768C00996000B2BE0A", "3B60C0AE47571A5E161260BAD5F200ADFE004E502A",
        "BD56207D8EE6D441284E4AC8A32800772200BA434E"};
    private static final int FRAMES = 10;

    /**
     * Creates the bits for a number of consecutive frames with random payloads and the specified marker.
     */
    private static boolean[] frames(int count, int marker)
    {
        Random random = new Random(1);
        boolean[] bits = new boolean[count * FRAME_PERIOD_BITS + 16];

        for(int frame = 0; frame < count; frame++)
        {
            int start = frame * FRAME_PERIOD_BITS;

            for(int x = 0; x < FRAME_PERIOD_BITS; x++)
            {
                bits[start + x] = random.nextBoolean();
            }

            for(int x = 0; x < SYNC.length(); x++)
            {
                bits[start + x] = SYNC.charAt(x) == '3';
            }

            for(int x = 0; x < 16; x++)
            {
                bits[start + MARKER_OFFSET + x] = ((marker >> (15 - x)) & 1) == 1;
            }
        }

        return bits;
    }

    /**
     * Converts bits to demodulated samples, a positive deviation for a one bit, preceded by a number of samples so
     * that the symbols can start on any of the 5 sample phases.
     */
    private static float[] samples(boolean[] bits, int leadingSamples)
    {
        return EDACSTestFrames.samples(bits, leadingSamples, true, 0);
    }

    private static String hex(byte[] bytes)
    {
        StringBuilder sb = new StringBuilder();

        for(byte b : bytes)
        {
            sb.append(String.format("%02X", b & 0xFF));
        }

        return sb.toString();
    }

    private static void assertFirstFrameVoiceFrames(List<IMessage> messages)
    {
        VoiceMessage voice = assertInstanceOf(VoiceMessage.class, messages.getFirst());

        for(int x = 0; x < FIRST_FRAME_VOICE_FRAMES.length; x++)
        {
            assertEquals(FIRST_FRAME_VOICE_FRAMES[x], hex(voice.getIMBEFrames().get(x)), "voice frame " + (x + 1));
        }
    }

    private static List<IMessage> decode(float[] samples)
    {
        return decode(VOICE_MARKER, samples);
    }

    private static List<IMessage> decode(int voiceMarker, float[] samples)
    {
        List<IMessage> messages = new ArrayList<>();
        EDACSProVoiceDecoder decoder = new EDACSProVoiceDecoder(voiceMarker);
        decoder.setMessageListener(messages::add);
        decoder.process(samples);
        return messages;
    }

    /**
     * Creates frames that carry the IV field value.
     */
    private static boolean[] frames(int count, int marker, long iv)
    {
        boolean[] bits = frames(count, marker);

        for(int frame = 0; frame < count; frame++)
        {
            for(int x = 0; x < 64; x++)
            {
                bits[frame * FRAME_PERIOD_BITS + IV_OFFSET + x] = ((iv >>> (63 - x)) & 1) == 1;
            }
        }

        return bits;
    }

    private static long voiceFrames(List<IMessage> messages)
    {
        return messages.stream().filter(m -> m instanceof VoiceMessage).count();
    }

    @Test
    void deinterleavesTheVoiceFrames()
    {
        assertFirstFrameVoiceFrames(decode(samples(frames(FRAMES, VOICE_MARKER), 0)));
    }

    @Test
    void decodesEitherPolarity()
    {
        //A negative deviation as a one bit inverts every symbol, which the inverted sync pattern identifies
        List<IMessage> messages = decode(EDACSTestFrames.samples(frames(FRAMES, VOICE_MARKER), 0, false, 0));
        assertEquals(FRAMES, voiceFrames(messages));
        assertFirstFrameVoiceFrames(messages);
    }

    @Test
    void reportsSyncLossWhenFramesStop()
    {
        //Voice frames followed by 5 frame periods without a frame or dotting
        boolean[] voice = frames(FRAMES, VOICE_MARKER);
        boolean[] bits = new boolean[voice.length + 6 * FRAME_PERIOD_BITS];
        System.arraycopy(voice, 0, bits, 0, voice.length);
        List<IMessage> messages = decode(samples(bits, 0));
        assertEquals(FRAMES, voiceFrames(messages));
        assertEquals(1, messages.stream().filter(m -> m instanceof SyncLossMessage).count());
        assertInstanceOf(SyncLossMessage.class, messages.getLast());
    }

    @Test
    void decodesEveryFrameOnAnySamplePhase()
    {
        for(int phase = 0; phase < SAMPLES_PER_SYMBOL; phase++)
        {
            List<IMessage> messages = decode(samples(frames(FRAMES, VOICE_MARKER), phase));
            assertEquals(FRAMES, voiceFrames(messages), "voice frames with the symbols starting on sample phase " + phase);
            assertEquals(FRAMES, messages.size(),
                "each frame should be sent once, not once per phase that decodes it");
        }
    }

    @Test
    void toleratesTwoSyncBitErrorsButNotThree()
    {
        boolean[] twoErrors = frames(FRAMES, VOICE_MARKER);
        int thirdFrame = 3 * FRAME_PERIOD_BITS;
        twoErrors[thirdFrame + 5] = !twoErrors[thirdFrame + 5];
        twoErrors[thirdFrame + 20] = !twoErrors[thirdFrame + 20];
        assertEquals(FRAMES, voiceFrames(decode(samples(twoErrors, 0))));

        boolean[] threeErrors = twoErrors.clone();
        threeErrors[thirdFrame + 29] = !threeErrors[thirdFrame + 29];
        assertEquals(FRAMES - 1, voiceFrames(decode(samples(threeErrors, 0))));
    }

    @Test
    void framesWithoutTheVoiceMarkerAreNotVoice()
    {
        List<IMessage> messages = decode(samples(frames(FRAMES, SIGNALLING_MARKER), 0));
        assertEquals(FRAMES, messages.stream().filter(m -> m instanceof SignallingMessage).count(),
            "frames without the marker are reported as signalling");
        assertEquals(0, voiceFrames(messages));
    }

    @Test
    void voiceMarkerIsConfigurable()
    {
        float[] samples = samples(frames(FRAMES, 0x1234), 0);
        assertEquals(0, voiceFrames(decode(samples)), "another marker");
        assertEquals(FRAMES, voiceFrames(decode(0x1234, samples)), "configured marker");
        assertEquals(FRAMES, voiceFrames(decode(FrameMessage.VOICE_MARKER_NONE, samples)),
            "no marker configured treats every frame as voice");
    }

    @Test
    void markerToleratesThreeBitErrors()
    {
        //0x2175 with 3 bits changed, and with 4 bits changed
        assertEquals(FRAMES, voiceFrames(decode(samples(frames(FRAMES, 0x2175 ^ 0x0111), 0))));
        assertEquals(0, voiceFrames(decode(samples(frames(FRAMES, 0x2175 ^ 0x1111), 0))));
    }

    @Test
    void reportsEndOfTransmissionOnDottingAfterVoice()
    {
        boolean[] voice = frames(FRAMES, VOICE_MARKER);
        boolean[] bits = new boolean[voice.length + 400];
        System.arraycopy(voice, 0, bits, 0, voice.length);

        for(int x = voice.length; x < bits.length; x++)
        {
            bits[x] = (x & 1) == 0;
        }

        List<IMessage> messages = decode(samples(bits, 0));
        assertEquals(FRAMES, voiceFrames(messages));
        assertEquals(1, messages.stream().filter(m -> m instanceof EndOfTransmission).count());
        assertEquals(EndOfTransmission.class, messages.getLast().getClass(),
            "the end of transmission follows the last voice frame");
    }

    @Test
    void providesCorrectedVoiceFrames()
    {
        List<IMessage> messages = decode(samples(frames(FRAMES, VOICE_MARKER), 0));
        int checked = 0;

        for(IMessage message : messages)
        {
            if(message instanceof VoiceMessage voice)
            {
                List<CorrectedProVoiceFrame> corrected = voice.getCorrectedIMBEFrames();
                assertEquals(4, voice.getIMBEFrames().size());
                assertEquals(21, voice.getIMBEFrames().getFirst().length);
                assertEquals(4, corrected.size(), "one corrected frame for each voice frame");
                assertSame(corrected, voice.getCorrectedIMBEFrames(), "the corrected frames are cached");
                checked++;
            }
        }

        assertEquals(FRAMES, checked);
    }

    @Test
    void readsTheEncryptionIvField()
    {
        List<IMessage> clear = decode(
            samples(frames(FRAMES, VOICE_MARKER, VoiceMessage.CLEAR_INITIALIZATION_VECTOR), 0));
        assertEquals(FRAMES, voiceFrames(clear));

        for(IMessage message : clear)
        {
            if(message instanceof VoiceMessage voice)
            {
                assertEquals(VoiceMessage.CLEAR_INITIALIZATION_VECTOR, voice.getInitializationVector());
                assertFalse(voice.isEncrypted());
            }
        }

        //Encrypted IV value from a recording of an encrypted call
        List<IMessage> encrypted = decode(
            samples(frames(FRAMES, VOICE_MARKER, 0x3C22D9F7ED84F6EDL), 0));
        assertEquals(FRAMES, encrypted.stream()
            .filter(m -> m instanceof VoiceMessage voice && voice.isEncrypted()).count());
    }

    @Test
    void dottingWithoutVoiceIsNotAnEndOfTransmission()
    {
        boolean[] bits = new boolean[2000];

        for(int x = 0; x < bits.length; x++)
        {
            bits[x] = (x & 1) == 0;
        }

        List<IMessage> messages = decode(samples(bits, 0));
        assertEquals(0, messages.stream().filter(m -> m instanceof EndOfTransmission).count());
    }
}
