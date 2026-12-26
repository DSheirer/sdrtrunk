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
package io.github.dsheirer.module.decode.nxdn.layer1;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.nxdn.NXDNMessage;
import io.github.dsheirer.module.decode.nxdn.layer2.LICH;
import io.github.dsheirer.module.decode.nxdn.layer2.LICHTracker;
import io.github.dsheirer.module.decode.nxdn.layer2.SACCHAssembler;
import io.github.dsheirer.module.decode.nxdn.layer2.SACCHFragment;
import io.github.dsheirer.module.decode.nxdn.layer2.Scrambler;
import io.github.dsheirer.module.decode.nxdn.layer3.NXDNLayer3Message;
import io.github.dsheirer.module.decode.nxdn.layer3.NXDNMessageType;
import io.github.dsheirer.module.decode.nxdn.layer3.coding.Convolution;
import io.github.dsheirer.module.decode.nxdn.layer3.coding.NXDNCRC;
import io.github.dsheirer.module.decode.nxdn.layer3.coding.PunctureProvider;
import io.github.dsheirer.module.decode.nxdn.layer3.coding.PunctureProviderFACCH1_UDCH2_FACCH3;
import io.github.dsheirer.module.decode.nxdn.layer3.coding.PunctureProviderNone;
import io.github.dsheirer.module.decode.nxdn.layer3.coding.PunctureProviderSACCHAndSCCH;
import io.github.dsheirer.module.decode.nxdn.layer3.call.VoiceCall;
import io.github.dsheirer.module.decode.nxdn.layer3.type.Structure;
import io.github.dsheirer.module.decode.nxdn.layer3.type.TransmissionMode;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Frame decoding of constructed frames: each frame is built by encoding a known payload the way a transmitter does
 * (CRC, tail, convolutional encoding, puncturing, interleaving and scrambling) and is then decoded by Frame.
 */
public class FrameTest
{
    private static final int FRAME_LENGTH = 364;

    /**
     * Places the LICH value (7 bits on the even bit positions and the parity bit at bit 14) into the frame.
     */
    private static void setLICH(CorrectedBinaryMessage frame, int lich)
    {
        for(int x = 0; x < 7; x++)
        {
            boolean bit = (lich & (1 << (6 - x))) != 0;
            frame.set(x * 2, bit);
            frame.set(x * 2 + 1, !bit);
        }

        int parityOnes = Integer.bitCount((lich >> 3) & 0xF);
        frame.set(14, parityOnes % 2 == 1);
        frame.set(15, parityOnes % 2 == 0);
    }

    /**
     * Encodes the decoded payload (information, CRC and tail bits), punctures it and interleaves it into the frame at
     * the offset, as the inverse of the Interleaver(width, depth) deinterleave used by Frame.
     */
    private static void place(CorrectedBinaryMessage frame, int offset, CorrectedBinaryMessage decoded, int width,
                              int depth, PunctureProvider provider)
    {
        CorrectedBinaryMessage encoded = Convolution.encode(decoded);
        CorrectedBinaryMessage punctured = new CorrectedBinaryMessage(width * depth);
        int pointer = 0;

        for(int x = 0; x < encoded.size(); x++)
        {
            if(provider.isPreserved(x))
            {
                punctured.set(pointer++, encoded.get(x));
            }
        }

        assertEquals(width * depth, pointer, "Punctured length");

        int index = 0;

        for(int column = 0; column < width; column++)
        {
            for(int row = 0; row < depth; row++)
            {
                frame.set(offset + index++, punctured.get(row * width + column));
            }
        }
    }

    /**
     * Creates a FACCH3 half: 80 information bits, CRC-12 and 4 tail bits.
     */
    private static CorrectedBinaryMessage facch3Half(CorrectedBinaryMessage information)
    {
        CorrectedBinaryMessage half = new CorrectedBinaryMessage(96);
        half.load(0, information);
        half.load(80, 12, NXDNCRC.getChecksum(half, 80, 0xFFF, 0x800, 0x80F));
        return half;
    }

    @Test
    void typeDFacch3PayloadIsBothHalves()
    {
        //Type-D outbound VOICE CALL (type 1) layer 3 message with distinct content in both halves
        CorrectedBinaryMessage layer3 = new CorrectedBinaryMessage(160);
        layer3.load(2, 6, 1);
        layer3.load(16, 16, 0xA5C3);
        layer3.load(56, 24, 0x123456);
        layer3.load(80, 32, 0x89ABCDEFL);
        layer3.load(136, 24, 0xF00F5A);

        CorrectedBinaryMessage frame = new CorrectedBinaryMessage(FRAME_LENGTH);
        setLICH(frame, LICH.RTCH_2_OUTBOUND_SINGLE_FACCH3.getValue());
        place(frame, 76, facch3Half(layer3.getSubMessage(0, 80)), 16, 9, new PunctureProviderFACCH1_UDCH2_FACCH3());
        place(frame, 220, facch3Half(layer3.getSubMessage(80, 160)), 16, 9, new PunctureProviderFACCH1_UDCH2_FACCH3());
        frame.xor(Scrambler.generate(FRAME_LENGTH));

        Frame decoded = new Frame(frame, 1000L, new LICHTracker(TransmissionMode.TYPE_D));
        assertEquals(LICH.RTCH_2_OUTBOUND_SINGLE_FACCH3, decoded.getLICH());

        List<NXDNMessage> messages = decoded.getMessages();
        assertEquals(2, messages.size()); //SCCH and FACCH3
        NXDNLayer3Message facch3 = (NXDNLayer3Message)messages.get(1);
        assertEquals(NXDNMessageType.TYPE_D_OUT_01_CC_VOICE_CALL, facch3.getMessageType());
        assertTrue(facch3.isValid());
        assertEquals(1000L, facch3.getTimestamp());
        assertEquals(0, facch3.getRAN());
        assertEquals(LICH.RTCH_2_OUTBOUND_SINGLE_FACCH3, facch3.getLICH());
        assertEquals(0, facch3.getMessage().getCorrectedBitCount());
        assertEquals(layer3.toHexString(), facch3.getMessage().getSubMessage(0, 160).toHexString());
    }

    @Test
    void inboundShortCAC()
    {
        //Short CAC: 106 bits (RAN octet and layer 3 message), CRC-16 and 4 tail bits, 252 bits unpunctured.
        CorrectedBinaryMessage payload = new CorrectedBinaryMessage(126);
        payload.load(2, 6, 37);       //RAN
        payload.load(10, 6, 1);       //Layer 3 message type: VOICE CALL REQUEST
        payload.load(32, 32, 0x5A5AC3C3L);
        payload.load(80, 24, 0x0F1E2D);
        payload.load(106, 16, NXDNCRC.getChecksum(payload, 106, 0xFFFF, 0x8000, 0x1021));

        CorrectedBinaryMessage frame = new CorrectedBinaryMessage(FRAME_LENGTH);
        setLICH(frame, LICH.RCCH_INBOUND_SINGLE_CAC_SHORT.getValue());
        place(frame, 16, payload, 12, 21, new PunctureProviderNone());
        frame.xor(Scrambler.generate(268));

        Frame decoded = new Frame(frame, 2000L, new LICHTracker(TransmissionMode.M4800));
        assertEquals(LICH.RCCH_INBOUND_SINGLE_CAC_SHORT, decoded.getLICH());

        List<NXDNMessage> messages = decoded.getMessages();
        assertEquals(1, messages.size());
        NXDNLayer3Message cac = (NXDNLayer3Message)messages.getFirst();
        assertEquals(NXDNMessageType.CONTROL_IN_01_CC_VOICE_CALL_REQUEST, cac.getMessageType());
        assertTrue(cac.isValid());
        assertEquals(2000L, cac.getTimestamp());
        assertEquals(37, cac.getRAN());
        assertEquals(LICH.RCCH_INBOUND_SINGLE_CAC_SHORT, cac.getLICH());
        assertEquals(0, cac.getMessage().getCorrectedBitCount());
        assertEquals(payload.getSubMessage(8, 104).toHexString(), cac.getMessage().toHexString());

        //A short CAC with one information bit in error fails the CRC
        CorrectedBinaryMessage corrupted = payload.getSubMessage(0, 126);
        corrupted.flip(60);
        CorrectedBinaryMessage frame2 = new CorrectedBinaryMessage(FRAME_LENGTH);
        setLICH(frame2, LICH.RCCH_INBOUND_SINGLE_CAC_SHORT.getValue());
        place(frame2, 16, corrupted, 12, 21, new PunctureProviderNone());
        frame2.xor(Scrambler.generate(268));
        Frame decoded2 = new Frame(frame2, 2000L, new LICHTracker(TransmissionMode.M4800));
        assertFalse(decoded2.getMessages().getFirst().isValid());
    }

    /**
     * Idle state superframe (USC = SACCH superframe/Idle): the frame carries a SACCH and no FACCH1.  The SACCH
     * superframe still assembles across four idle frames.
     */
    @Test
    void idleSuperframeCarriesSACCHOnly()
    {
        //Superframe VOICE CALL layer 3 message (72 bits)
        CorrectedBinaryMessage layer3 = new CorrectedBinaryMessage(72);
        layer3.load(2, 6, 1);
        layer3.load(24, 16, 1001);
        layer3.load(40, 16, 2002);

        SACCHAssembler assembler = new SACCHAssembler();
        LICHTracker tracker = new LICHTracker(TransmissionMode.M4800);
        NXDNLayer3Message assembled = null;

        for(int x = 0; x < 4; x++)
        {
            //SACCH: structure (3 = 1 of 4 ... 0 = 4 of 4), RAN, 18-bit fragment, CRC-6 and 4 tail bits
            CorrectedBinaryMessage sacch = new CorrectedBinaryMessage(36);
            sacch.load(0, 2, 3 - x);
            sacch.load(2, 6, 9);
            sacch.load(8, layer3.getSubMessage(x * 18, x * 18 + 18));
            sacch.load(26, 6, NXDNCRC.getChecksum(sacch, 26, 0x3F, 0x20, 0x27));

            CorrectedBinaryMessage frame = new CorrectedBinaryMessage(FRAME_LENGTH);
            setLICH(frame, LICH.RTCH_OUTBOUND_SUPER_IDLE.getValue());
            place(frame, 16, sacch, 12, 5, new PunctureProviderSACCHAndSCCH());
            frame.xor(Scrambler.generate(FRAME_LENGTH));

            Frame decoded = new Frame(frame, 3000L + x * 80, tracker);
            assertEquals(LICH.RTCH_OUTBOUND_SUPER_IDLE, decoded.getLICH());

            List<NXDNMessage> messages = decoded.getMessages();
            assertEquals(1, messages.size(), "Frame " + x);
            SACCHFragment fragment = assertInstanceOf(SACCHFragment.class, messages.getFirst());
            assertTrue(fragment.isValid());
            assertEquals(9, fragment.getRAN());
            assertEquals(3000L + x * 80, fragment.getTimestamp());
            assertEquals(Structure.fromTrafficValue(3 - x), fragment.getStructure());
            assertEquals(layer3.getSubMessage(x * 18, x * 18 + 18).toHexString(), fragment.getFragment().toHexString());

            assembled = assembler.process(fragment);

            if(x < 3)
            {
                assertNull(assembled);
            }
        }

        VoiceCall voiceCall = assertInstanceOf(VoiceCall.class, assembled);
        assertEquals(NXDNMessageType.TRAFFIC_OUT_01_CC_VOICE_CALL, voiceCall.getMessageType());
        assertEquals(1001, voiceCall.getSource().getValue());
        assertEquals(2002, voiceCall.getDestination().getValue());
        assertEquals(layer3.toHexString(), voiceCall.getMessage().toHexString());
    }
}
