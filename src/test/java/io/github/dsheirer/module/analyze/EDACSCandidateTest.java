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

package io.github.dsheirer.module.analyze;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.edacs.DecodeConfigEDACS;
import io.github.dsheirer.module.decode.edacs.EDACSTestFrames;
import io.github.dsheirer.module.decode.edacs.message.EDACSMessageFactory;
import io.github.dsheirer.module.decode.edacs.type.Addressing;
import io.github.dsheirer.module.decode.edacs.type.SignalRate;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests that the signal analyzer identifies the flavor of an EDACS control channel.  The Extended Addressing words that
 * are noted as captured are from a live system.  The others are made by this test.
 */
class EDACSCandidateTest
{
    private static final long SYNC = 0x555557125555L;
    private static final int MT_D = 0x3F << 22;

    /** Captured: site ID, system information, regroup plan and a group call update */
    private static final int[][] EXTENDED_IDLE = {{0xFD60121, 0xFD60121}, {0xFC00000, 0x600C1CB}, {0xFD8FFFF, 0xFD9FFFF}};
    private static final int[] EXTENDED_CALL = {0x18B0214, 0x1A02C31};

    /** Site 19 with the control channel on LCN 11 */
    private static final int STANDARD_SITE = MT_D | (0x08 << 17) | (11 << 12) | 19;
    private static final int STANDARD_OPTIONS = MT_D | (0x02 << 17) | (1 << 13) | 0x123;
    private static final int ADJACENT_SITE = MT_D | (0x01 << 17) | (7 << 12) | (2 << 9) | (21 << 4);

    private static int[] standardCall(int type, int group, int source)
    {
        return new int[]{(type << 25) | ((source >> 7) << 18) | (5 << 12) | group, (source & 0x7F) << 17};
    }

    private static CandidateResult identify(boolean esk, int repeat, int[]... words)
    {
        int mask = esk ? EDACSTestFrames.ESK_MASK : 0;
        EDACSCandidate candidate = new EDACSCandidate(SignalRate.WIDEBAND);

        for(int x = 0; x < repeat; x++)
        {
            for(int[] pair : words)
            {
                candidate.receiveMessage(EDACSMessageFactory.create(EDACSTestFrames.control(pair[0] ^ mask,
                    pair[1] ^ mask), false, 0));
            }
        }

        return candidate.getResult();
    }

    private static int[] twice(int word)
    {
        return new int[]{word, word};
    }

    @Test
    void identifiesExtendedAddressing()
    {
        for(boolean esk : new boolean[]{false, true})
        {
            String name = esk ? "EDACS EA ESK" : "EDACS EA";
            CandidateResult result = identify(esk, 20, EXTENDED_IDLE);
            assertEquals(name, result.name(), "idle");
            assertEquals("1", result.detailValues().get("Site"));
            assertEquals("9", result.detailValues().get("Area"));
            assertEquals("Control", result.detailValues().get(ProtocolDetails.CHANNEL_TYPE));
            assertEquals(60, result.validMessages());
            assertEquals(0, result.invalidMessages());
            assertTrue(result.score() > 0.99);
            assertEquals(name, identify(esk, 20, EXTENDED_IDLE[0], EXTENDED_IDLE[1], EXTENDED_CALL).name(), "calls");
        }
    }

    @Test
    void identifiesStandard()
    {
        for(boolean esk : new boolean[]{false, true})
        {
            String name = esk ? "EDACS Standard ESK" : "EDACS Standard";
            CandidateResult result = identify(esk, 20, twice(STANDARD_SITE), twice(STANDARD_OPTIONS));
            assertEquals(name, result.name(), "idle");
            assertEquals("19", result.detailValues().get("Site"));
            assertNull(result.detailValues().get("Area"));

            //Analog and digital calls, with radio IDs across the range
            for(int type : new int[]{0, 2})
            {
                for(int source : new int[]{100, 5000, 9000, 13000, 15000, 16000})
                {
                    assertEquals(name, identify(esk, 20, twice(STANDARD_SITE), standardCall(type, 457, source),
                        standardCall(type, 1203, source)).name(), "type " + type + " radio " + source);
                }
            }
        }
    }

    @Test
    void oneCallThatReadsAsASiteIdDoesNotChangeTheFlavor()
    {
        //Without ESK a digital call from radio 15000 on this ESK site reads as a site ID, and the site ID as a call
        List<int[]> words = new ArrayList<>();

        for(int x = 0; x < 30; x++)
        {
            words.add(twice(STANDARD_SITE));
        }

        //An unknown message type, so that the correct reading isn't perfect
        words.add(twice(MT_D | (0x1E << 17)));
        words.add(standardCall(2, 457, 15000));
        assertEquals("EDACS Standard ESK", identify(true, 1, words.toArray(int[][]::new)).name());
    }

    @Test
    void identifiesNetworked()
    {
        assertEquals("EDACS Networked", identify(false, 10, twice(STANDARD_SITE), twice(ADJACENT_SITE)).name());
        assertEquals("EDACS Networked ESK", identify(true, 10, twice(STANDARD_SITE), twice(ADJACENT_SITE)).name());
    }

    @Test
    void doesNotGuessTheAddressing()
    {
        //A site ID that is plausible with both addressings: with the control channel on LCN 3 it's an EA site as well
        CandidateResult result = identify(false, 50, twice(MT_D | (0x08 << 17) | (3 << 12) | 19));
        assertEquals("EDACS", result.name());
        assertTrue(result.score() > 0.99, "it's still an EDACS signal");
        assertNull(result.detailValues().get("Site"), "the site depends on the addressing");
        assertEquals("Control", result.detailValues().get(ProtocolDetails.CHANNEL_TYPE));
        assertEquals("EDACS ESK", identify(true, 50, twice(MT_D | (0x08 << 17) | (3 << 12) | 19)).name());

        assertEquals("EDACS", identify(false, 1, EXTENDED_IDLE).name(), "too few messages");
        assertEquals("EDACS", new EDACSCandidate(SignalRate.WIDEBAND).getResult().name());
        assertEquals(0, new EDACSCandidate(SignalRate.WIDEBAND).getResult().score());
    }

    @Test
    void namesAreConfigurations()
    {
        for(SignalRate rate : SignalRate.values())
        {
            for(boolean esk : new boolean[]{false, true})
            {
                for(Addressing addressing : new Addressing[]{null, Addressing.EXTENDED, Addressing.STANDARD})
                {
                    EDACSFlavor flavor = new EDACSFlavor(rate, addressing, addressing == Addressing.STANDARD, esk);
                    assertEquals(flavor, EDACSFlavor.parse(flavor.getName()), flavor.getName());
                    DecodeConfigEDACS config =
                        (DecodeConfigEDACS)CandidateFactory.createDecodeConfiguration(flavor.getName());
                    assertEquals(rate, config.getSignalRate());
                    assertEquals(esk, config.isEsk());
                    assertEquals(addressing != null ? addressing : Addressing.EXTENDED, config.getAddressing());
                }
            }
        }

        assertEquals("EDACS Narrowband EA ESK", new EDACSFlavor(SignalRate.NARROWBAND, Addressing.EXTENDED, false,
            true).getName());
        assertNull(EDACSFlavor.parse("DMR"));
        assertNull(EDACSFlavor.parse(null));
        assertTrue(EDACSFlavor.isMoreSpecific("EDACS Standard", "EDACS"));
        assertFalse(EDACSFlavor.isMoreSpecific("EDACS", "EDACS Standard"));
        assertFalse(EDACSFlavor.isMoreSpecific("EDACS Narrowband EA", "EDACS"));
        assertFalse(EDACSFlavor.isMoreSpecific(null, "EDACS"));
    }

    /**
     * FM modulates 6 seconds of the frames at 50 kHz and analyzes the signal with every candidate.
     */
    private static CandidateResult analyze(SignalRate rate, int[]... words)
    {
        List<Boolean> bits = new ArrayList<>();

        for(int[] pair : words)
        {
            CorrectedBinaryMessage frame = EDACSTestFrames.control(pair[0], pair[1]);

            for(int x = 47; x >= 0; x--)
            {
                bits.add(((SYNC >> x) & 1) == 1);
            }

            for(int x = 0; x < 240; x++)
            {
                bits.add(frame.get(x));
            }
        }

        double sampleRate = 50000;
        SignalAnalyzer analyzer = new SignalAnalyzer(sampleRate, 40000);
        java.util.Random random = new java.util.Random(1);
        double phase = 0;
        long index = 0;

        for(int block = 0; block < (int)(6 * sampleRate / 2048); block++)
        {
            float[] i = new float[2048];
            float[] q = new float[2048];

            for(int x = 0; x < 2048; x++)
            {
                boolean bit = bits.get((int)((long)(index++ * rate.getSymbolRate() / sampleRate) % bits.size()));
                phase += 2 * Math.PI * (bit ? -1 : 1) * rate.getNominalDeviation() / sampleRate;
                i[x] = (float)(Math.cos(phase) + 0.05 * random.nextGaussian());
                q[x] = (float)(Math.sin(phase) + 0.05 * random.nextGaussian());
            }

            analyzer.receive(new ComplexSamples(i, q, 0));
        }

        analyzer.complete();
        return analyzer.getSnapshot().getBestProtocol();
    }

    @Test
    void analyzerReportsTheFlavorOfASignal()
    {
        CandidateResult result = analyze(SignalRate.WIDEBAND, EXTENDED_IDLE);
        assertEquals("EDACS EA", result.name());
        assertTrue(result.score() > 0.95, "score " + result.score());

        result = analyze(SignalRate.WIDEBAND, twice(STANDARD_SITE), twice(ADJACENT_SITE));
        assertEquals("EDACS Networked", result.name());

        result = analyze(SignalRate.NARROWBAND, twice(STANDARD_SITE), twice(STANDARD_OPTIONS));
        assertEquals("EDACS Narrowband Standard", result.name());
        assertTrue(result.score() > 0.95, "score " + result.score());
    }
}
