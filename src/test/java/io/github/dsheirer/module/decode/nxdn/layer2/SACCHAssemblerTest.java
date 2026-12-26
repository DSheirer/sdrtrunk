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
package io.github.dsheirer.module.decode.nxdn.layer2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.nxdn.layer3.NXDNLayer3Message;
import io.github.dsheirer.module.decode.nxdn.layer3.NXDNMessageType;
import io.github.dsheirer.module.decode.nxdn.layer3.call.VoiceCall;
import org.junit.jupiter.api.Test;

/**
 * SACCH superframe reassembly: only four valid fragments that arrive in order 1, 2, 3, 4 form a message.
 */
public class SACCHAssemblerTest
{
    private static final int RAN = 9;

    /**
     * Creates a superframe VOICE CALL layer 3 message (72 bits) with the source and destination IDs.
     */
    public static CorrectedBinaryMessage voiceCall(int source, int destination)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(72);
        message.load(2, 6, 1);
        message.load(24, 16, source);
        message.load(40, 16, destination);
        return message;
    }

    /**
     * Splits the layer 3 message into four valid superframe SACCH fragments, in order 1 of 4 to 4 of 4.
     */
    public static SACCHFragment[] fragments(CorrectedBinaryMessage layer3, long timestamp)
    {
        SACCHFragment[] fragments = new SACCHFragment[4];

        for(int x = 0; x < 4; x++)
        {
            CorrectedBinaryMessage sacch = new CorrectedBinaryMessage(36);
            sacch.load(0, 2, 3 - x); //Structure: 3=1 of 4, 2=2 of 4, 1=3 of 4, 0=4 of 4
            sacch.load(2, 6, RAN);
            sacch.load(8, layer3.getSubMessage(x * 18, x * 18 + 18));
            fragments[x] = new SACCHFragment(sacch, timestamp + x * 80, LICH.RTCH_OUTBOUND_SUPER_VOICE_VOICE);
        }

        return fragments;
    }

    private static SACCHFragment invalid(SACCHFragment fragment)
    {
        fragment.setValid(false);
        return fragment;
    }

    private static void assertVoiceCall(NXDNLayer3Message layer3, int source, int destination, long timestamp)
    {
        VoiceCall voiceCall = assertInstanceOf(VoiceCall.class, layer3);
        assertEquals(NXDNMessageType.TRAFFIC_OUT_01_CC_VOICE_CALL, voiceCall.getMessageType());
        assertEquals(source, voiceCall.getSource().getValue());
        assertEquals(destination, voiceCall.getDestination().getValue());
        assertEquals(RAN, voiceCall.getRAN());
        assertEquals(timestamp, voiceCall.getTimestamp());
        assertEquals(LICH.RTCH_OUTBOUND_SUPER_VOICE_VOICE, voiceCall.getLICH());
        assertEquals(voiceCall(source, destination).toHexString(), voiceCall.getMessage().toHexString());
    }

    @Test
    void failedFragmentDiscardsHeldFragments()
    {
        SACCHAssembler assembler = new SACCHAssembler();
        SACCHFragment[] a = fragments(voiceCall(1001, 2002), 0);
        SACCHFragment[] b = fragments(voiceCall(3003, 4004), 320);
        SACCHFragment[] c = fragments(voiceCall(5005, 6006), 640);

        assertNull(assembler.process(a[0]));
        assertNull(assembler.process(a[1]));
        assertNull(assembler.process(a[2]));
        assertNull(assembler.process(invalid(a[3])));
        assertNull(assembler.process(invalid(b[0])));
        assertNull(assembler.process(b[1]));
        assertNull(assembler.process(b[2]));
        //Fragment 1 of A must not join fragments 2-4 of B
        assertNull(assembler.process(b[3]));

        //The next complete superframe assembles
        assertNull(assembler.process(c[0]));
        assertNull(assembler.process(c[1]));
        assertNull(assembler.process(c[2]));
        assertVoiceCall(assembler.process(c[3]), 5005, 6006, 880);
    }

    @Test
    void outOfOrderFragmentDiscardsHeldFragments()
    {
        SACCHAssembler assembler = new SACCHAssembler();
        SACCHFragment[] a = fragments(voiceCall(1001, 2002), 0);
        SACCHFragment[] b = fragments(voiceCall(3003, 4004), 320);

        //Fragment 4 of A and fragment 1 of B are not received at all
        assertNull(assembler.process(a[0]));
        assertNull(assembler.process(a[1]));
        assertNull(assembler.process(a[2]));
        assertNull(assembler.process(b[1]));
        assertNull(assembler.process(b[2]));
        assertNull(assembler.process(b[3]));

        //A non-superframe SACCH (4 of 4) is a complete 18-bit message by itself
        CorrectedBinaryMessage sacch = new CorrectedBinaryMessage(36);
        sacch.load(2, 6, RAN);
        sacch.load(10, 6, 16); //IDLE
        NXDNLayer3Message layer3 = assembler.process(new SACCHFragment(sacch, 500, LICH.RTCH_OUTBOUND_SINGLE_FACCH1_FACCH1));
        assertEquals(NXDNMessageType.TRAFFIC_OUT_16_CC_IDLE, layer3.getMessageType());
        assertEquals(18, layer3.getMessage().size());
        assertEquals(RAN, layer3.getRAN());
        assertEquals(500, layer3.getTimestamp());
        assertEquals(LICH.RTCH_OUTBOUND_SINGLE_FACCH1_FACCH1, layer3.getLICH());
    }

    @Test
    void repeatedFragmentDiscardsHeldFragments()
    {
        SACCHAssembler assembler = new SACCHAssembler();
        SACCHFragment[] a = fragments(voiceCall(1001, 2002), 0);
        SACCHFragment[] b = fragments(voiceCall(3003, 4004), 320);

        assertNull(assembler.process(a[0]));
        assertNull(assembler.process(a[1]));
        assertNull(assembler.process(b[1]));
        assertNull(assembler.process(b[2]));
        assertNull(assembler.process(b[3]));
    }
}
