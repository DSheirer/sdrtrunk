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

package io.github.dsheirer.module.decode.tetra;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.tetra.audio.TetraAudioModule;
import io.github.dsheirer.module.decode.tetra.coding.TetraScrambler;
import io.github.dsheirer.module.decode.tetra.message.mac.MacTraffic;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Function;
import jmbe.frame.CorrectedACELPFrame;
import jmbe.frame.CorrectedAMRFrame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Speech traffic channel (TCH/S) slots through the modulator, demodulator and message framer, channel decoded with
 * the JMBE api from the traffic soft bits as the TETRA audio module does.
 *
 * The time slots were produced by the ETSI EN 300 395-2 reference channel encoder (from the JMBE channel decoder
 * tests), so every speech frame passes its CRC check when the slot is received correctly.
 */
public class TetraSpeechChannelTest
{
    private static final int SCRAMBLING = TetraScrambler.extendedColourCode(302, 168, 26);
    private static final int COMMON_CONTROL = 0x0249;
    //Access assignment header 1: downlink usage marker 10 (traffic)
    private static final int TRAFFIC = (1 << 12) | (10 << 6);

    /**
     * Six ACELP time slots (432 type-4 bits each)
     */
    private static final String ACELP_SLOTS = "5B0E5BB25AEFEF7EC2CA4300694415BE171A61A92A46AAFED1EBE3EF11672DECF1A73" +
        "D2A9E7C4FCED71F78FE3AF912B68D5386B33E9EE93A7BA0910C2B46B2200BA0EECA6B740E1A7A71BF5B40C3D5637884A9C8B13B70FD8FDD37" +
        "A0691FD7C7D2C93C004DFCD7CC120FE0164728C88E1E40FC3B405D13E6A01D8CD4546B6A0A62B0E34E7339A16D72A66444C93F2BE424296B1" +
        "EC8C6A29C94F8CD16D7BE2F7CFDEBE9C21AE8ACC0A0AD02A09A7B573B03D273F7DF38CB7111499003CC9065F96240153F8718CCF805578C61" +
        "BAE134F8A6FC6C5E289D0CE88E7491A62F965E6F3F6727A1E75F676BE8C26E245E9A9D6A9C3AFEB846E4C30EEF18B1DF7260A8BB2407CACB3" +
        "2081A7A3A5EB52C5665954D96FDD2E8291B1C77A4662A0F8D8BBF7ACF3DF81726FD9EB7ED8026D61BAEAB34D13FABF89660E86F7D3B7ACC24" +
        "BA8788D1C12213";

    /**
     * Block 2 of the third ACELP time slot when its block 1 is stolen
     */
    private static final String ACELP_STOLEN_BLOCK2 = "427A9513E7B3A8C37CB3AFFDA557E6FCED78804AD6E42B4CFB541A";

    /**
     * Six AMR 4.75 kbps time slots (432 type-4 bits each)
     */
    private static final String AMR_SLOTS = "F8D560EEEFA0CD852A2A62949DBC530E748EB425CA6A1BDE6AA484262445C40ED2F6868F" +
        "438E1BDBCD8BBA14C1283F9D211BD87E88C2754ACA19F00BB41C9BCE8CB5FF9F73D57BDF86B7B13B79EADE9DA19D0A44E572B9E198FB39C504" +
        "420DF0A902CD6A4EA5E25FBC08EC924FA37CBAF99789DF155D16BCE35D12D6641B74B8328A60DD1B42CA717EDDE777BDC63CE776FB7AD7CD57" +
        "50D0BB08D515843A87464909C2F72B60522DD9AC30AFB760A71C30ECF8071959B5C0513C0057F3EB6B64A50448A69796843440D9767D227E83" +
        "A5918B13D90F294D99C175DA7B7AE9503C3C67707DFE7D3D5D016B0EBAA4D864FBD9319C91883BF3398BCD9DFF843EB839201B0BABB97D3239" +
        "DAEE891E3BC5568A270BD71FE985B2A12B10C6466A1047D669997A4AB989E30C989A78BFCCA2962DDEC9718FCDBFC4AA1C48AC2A0AE0426A71" +
        "F04BAF";

    /**
     * Block 2 of the third AMR time slot when its block 1 is stolen
     */
    private static final String AMR_STOLEN_BLOCK2 = "22E480EAC3786F57534D11BC8791C3FFEC37E87D7F8E1AE6EF231A";

    private static byte[] slot(String slots, int index)
    {
        return HexFormat.of().parseHex(slots.substring(index * 108, (index + 1) * 108));
    }

    private static boolean[] bits(byte[] bytes)
    {
        boolean[] bits = new boolean[bytes.length * 8];

        for(int x = 0; x < bits.length; x++)
        {
            bits[x] = ((bytes[x / 8] >> (7 - (x % 8))) & 1) == 1;
        }

        return bits;
    }

    private static String sync(int frame)
    {
        return new TetraBits().add(2, 4).add(26, 6).add(0, 2).add(frame, 5).add(1, 6).add(0, 8)
            .add(302, 10).add(168, 14).add(0, 5).toString();
    }

    private static String sysinfo()
    {
        return new TetraBits().add(2, 2).add(0, 2).add(466, 12).add(4, 4).add(3, 2).pad(124);
    }

    /**
     * Twelve frames where timeslot 2 carries the six full traffic slots twice and timeslot 3 carries the stolen
     * traffic slot (block 1 signalling, block 2 traffic)
     * @return traffic messages from the decoder
     */
    private static List<MacTraffic> receive(String slots, String stolenBlock2, double esNo, long seed)
    {
        TetraModulator modulator = new TetraModulator();

        for(int frame = 1; frame <= 12; frame++)
        {
            modulator.synchronizationBurst(sync(frame), sysinfo(), COMMON_CONTROL, SCRAMBLING);
            modulator.trafficBurst(bits(slot(slots, (frame - 1) % 6)), TRAFFIC, SCRAMBLING);
            modulator.stolenTrafficBurst(sysinfo(), bits(HexFormat.of().parseHex(stolenBlock2)), TRAFFIC,
                SCRAMBLING);
            modulator.normalBurst(sysinfo(), sysinfo(), COMMON_CONTROL, SCRAMBLING);
        }

        List<MacTraffic> traffic = new ArrayList<>();
        TetraDecoder decoder = new TetraDecoder(new DecodeConfigTetra());
        decoder.setSampleRate(50_000);
        decoder.setMessageListener((IMessage message) ->
        {
            if(message instanceof MacTraffic macTraffic)
            {
                traffic.add(macTraffic);
            }
        });
        decoder.start();
        modulator.modulate(700, esNo, seed).forEach(decoder::receive);
        return traffic;
    }

    /**
     * Decoder traffic with the soft bits removed, so that the channel decoder uses hard decisions
     */
    private static MacTraffic hard(MacTraffic traffic)
    {
        return new MacTraffic(traffic.getMessage(), traffic.getContext(), traffic.isHalfSlot(), null);
    }

    @Test
    void acelpSlotsAreChannelDecodedFromTheTrafficSoftBits()
    {
        List<MacTraffic> traffic = receive(ACELP_SLOTS, ACELP_STOLEN_BLOCK2, 100, 1);
        List<MacTraffic> full = traffic.stream().filter(t -> !t.isHalfSlot()).toList();
        List<MacTraffic> stolen = traffic.stream().filter(MacTraffic::isHalfSlot).toList();
        assertTrue(full.size() >= 11, "full slots " + full.size());
        assertTrue(stolen.size() >= 11, "stolen slots " + stolen.size());

        for(MacTraffic slot: full)
        {
            assertEquals(2, slot.getTimeslot());
            CorrectedACELPFrame[] expected = CorrectedACELPFrame.correct(slot(ACELP_SLOTS, (slot.getContext().frame() - 1) % 6));
            CorrectedACELPFrame[] actual = CorrectedACELPFrame.correct(TetraAudioModule.toSoftBits(slot));
            assertEquals(2, actual.length);

            for(int x = 0; x < actual.length; x++)
            {
                assertFalse(actual[x].isBadFrame(), "frame " + slot.getContext().frame());
                assertArrayEquals(expected[x].getSpeechBits(), actual[x].getSpeechBits());
            }
        }

        CorrectedACELPFrame[] expected = CorrectedACELPFrame.correctStolen(HexFormat.of().parseHex(ACELP_STOLEN_BLOCK2));

        for(MacTraffic slot: stolen)
        {
            assertEquals(3, slot.getTimeslot());
            CorrectedACELPFrame[] actual = CorrectedACELPFrame.correctStolen(TetraAudioModule.toSoftBits(slot));
            //The first frame was stolen and is concealed by the codec
            assertTrue(actual[0].isBadFrame());
            assertFalse(actual[1].isBadFrame());
            assertArrayEquals(expected[1].getSpeechBits(), actual[1].getSpeechBits());
        }
    }

    @Test
    void amrSlotsAreChannelDecodedFromTheTrafficSoftBits()
    {
        List<MacTraffic> traffic = receive(AMR_SLOTS, AMR_STOLEN_BLOCK2, 100, 2);
        List<MacTraffic> full = traffic.stream().filter(t -> !t.isHalfSlot()).toList();
        List<MacTraffic> stolen = traffic.stream().filter(MacTraffic::isHalfSlot).toList();
        assertTrue(full.size() >= 11, "full slots " + full.size());
        assertTrue(stolen.size() >= 11, "stolen slots " + stolen.size());

        for(MacTraffic slot: full)
        {
            CorrectedAMRFrame[] expected = CorrectedAMRFrame.correct(slot(AMR_SLOTS, (slot.getContext().frame() - 1) % 6));
            CorrectedAMRFrame[] actual = CorrectedAMRFrame.correct(TetraAudioModule.toSoftBits(slot));
            assertEquals(3, actual.length);

            for(int x = 0; x < actual.length; x++)
            {
                assertFalse(actual[x].isBadFrame(), "frame " + slot.getContext().frame());
                assertArrayEquals(expected[x].getSpeechBits(), actual[x].getSpeechBits());
            }
        }

        CorrectedAMRFrame[] expected = CorrectedAMRFrame.correctStolen(HexFormat.of().parseHex(AMR_STOLEN_BLOCK2));

        for(MacTraffic slot: stolen)
        {
            CorrectedAMRFrame[] actual = CorrectedAMRFrame.correctStolen(TetraAudioModule.toSoftBits(slot));
            assertFalse(actual[0].isBadFrame());
            assertArrayEquals(expected[0].getSpeechBits(), actual[0].getSpeechBits());
            //The third frame's bits were in the stolen block 1
            assertTrue(actual[2].isBadFrame());
        }
    }

    /**
     * Counts the full slot speech frames that pass the CRC check, so that the codec doesn't conceal them.  The class 0
     * speech bits aren't protected, so they can still have bit errors.
     */
    private static int goodFrames(List<MacTraffic> traffic, Function<MacTraffic,int[]> softBits)
    {
        int good = 0;

        for(MacTraffic slot: traffic.stream().filter(t -> !t.isHalfSlot()).toList())
        {
            for(CorrectedACELPFrame frame: CorrectedACELPFrame.correct(softBits.apply(slot)))
            {
                if(!frame.isBadFrame())
                {
                    good++;
                }
            }
        }

        return good;
    }

    @Test
    void softDecisionsImproveSpeechFramesInNoise()
    {
        int soft = 0;
        int hard = 0;

        for(long seed = 10; seed < 16; seed++)
        {
            List<MacTraffic> traffic = receive(ACELP_SLOTS, ACELP_STOLEN_BLOCK2, 6, seed);
            soft += goodFrames(traffic, TetraAudioModule::toSoftBits);
            hard += goodFrames(traffic, slot -> TetraAudioModule.toSoftBits(hard(slot)));
        }

        assertTrue(soft > hard, "soft " + soft + " hard " + hard);
    }
}
