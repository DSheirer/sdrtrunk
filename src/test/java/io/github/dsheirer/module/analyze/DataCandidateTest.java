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
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.module.analyze.DataCandidate.Mode;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Random;
import org.junit.jupiter.api.Test;

class DataCandidateTest
{
    //Fixed vectors include precalculated FCS/BCS values, independent of the detector's CRC implementation.
    private static final String AX25 = "82a0a4a64040609c60868298986103f0706c61696e207061636b6574fabe";
    private static final String APRS = "82a0a4a64040609c60868298986103f021343330302e30304e2f30373730302e3030573e7e61";
    private static final String AIS = "0412345678000000000000000000000000000000ffe9c8";
    private static final String ACARS = "16160132aece3132b334b5a151b031025445d35483ffee";
    private static final String DSC = "10111110011111011001101111100101110110101011111001101101101010111110010011011011" +
        "10111110011101011010101111100101010110110001111011100101101100011110110001011100";

    @Test
    void bell202RequiresValidAddressAndFcs()
    {
        check(Mode.AX25, packet(AX25), "AX.25");
        check(Mode.AX25, packet(APRS), "APRS (AX.25)");
        reject(Mode.AX25, packet(AX25.substring(0, AX25.length() - 2) + "00"));
        reject(Mode.AX25, packet(AIS));
    }

    @Test
    void aisChecksStuffingAndFcs()
    {
        check(Mode.AIS, packet(AIS), "AIS");
        assertEquals(1, receive(Mode.AIS, packet(AIS), 25000).validMessages());
        reject(Mode.AIS, packet(AIS.substring(0, AIS.length() - 2) + "c9"));
    }

    @Test
    void dgpsValidatesBothChecksumsAndAssemblesStationPosition()
    {
        //Four consecutive pages across the four-bit sequence rollover (13, 14, 15, 0).
        String first = dgps("888ea0a6404060a48a8c404040e1133d0200940a0d000e01060610bcff0293037177");
        String second = dgps("888ea0a6404060a48a8c404040e1133e0200940a0d010e150d6e771d408caa034ddb");
        String third = dgps("888ea0a6404060a48a8c404040e1133f0200940a0d020ebcb3c0c34000412e03c692");
        String fourth = dgps("888ea0a6404060a48a8c404040e113300200940a0d030e88c58a8000e203f8038441");

        for(int rate: new int[]{25000, 50000})
        {
            CandidateResult result = receive(Mode.DGPS, first + second + third + fourth, rate);
            assertEquals("DGPS", result.name());
            assertEquals(4, result.validMessages());
            assertEquals("43.872469, -78.713043", result.detailValues().get("Source Location"));
        }

        CandidateResult partial = receive(Mode.DGPS, first + third + fourth);
        assertEquals(3, partial.validMessages());
        assertFalse(partial.detailValues().containsKey("Source Location"));
        //Bad FCS, bad CMR sum with good FCS, and wrong destination with both checksums valid.
        reject(Mode.DGPS, dgps("888ea0a6404060a48a8c404040e113010200940a0d000e01060610bcff02930316af"));
        reject(Mode.DGPS, dgps("888ea0a6404060a48a8c404040e113010200940a0d000e01060610bcff020003239d"));
        reject(Mode.DGPS, dgps("828ea0a6404060a48a8c404040e113010200940a0d000e01060610bcff029303f1e3"));
        reject(Mode.AIS, first);
    }

    private static String dgps(String hex)
    {
        String data = "01111110".repeat(4) + bits(hex).replace("11111", "111110") + "01111110";
        StringBuilder levels = new StringBuilder("00");
        for(char bit: data.toCharArray())
        {
            int previous = levels.charAt(levels.length() - 2) - '0';
            levels.append(bit == '0' ? 1 - previous : previous);
        }
        return levels.toString();
    }

    @Test
    void amAcarsRequiresParityAndBlockCheck()
    {
        check(Mode.ACARS, differential(bits(ACARS)), "ACARS");
        reject(Mode.ACARS, differential(bits(ACARS.replace("ffee", "ffef"))));
        reject(Mode.ACARS, differential(bits(ACARS.replace("32ae", "b2ae"))));
    }

    @Test
    void marineDscRequiresPhasingAndRepeatedFormat()
    {
        check(Mode.DSC, DSC, "Marine DSC");
        reject(Mode.DSC, DSC.substring(0, 140) + "1" + DSC.substring(141));
        reject(Mode.DSC, "01".repeat(200));
    }

    @Test
    void sameRequiresPreambleAndMarker()
    {
        String preamble = "ab".repeat(16);
        check(Mode.SAME, bits(preamble + "5a435a432d"), "NOAA SAME");
        check(Mode.SAME, bits(preamble + "4e4e4e4e"), "NOAA SAME");
        reject(Mode.SAME, bits(preamble + "5a435a432e"));
        reject(Mode.SAME, bits("5a435a432d"));
    }

    private static void check(Mode mode, String symbols, String name)
    {
        CandidateResult result = receive(mode, symbols);
        assertEquals(1, result.validMessages(), result.toString());
        assertTrue(result.score() >= 0.8);
        assertEquals(name, result.name());
        assertTrue(CandidateFactory.createDecodeConfiguration(name) != null);
    }

    private static void reject(Mode mode, String symbols)
    {
        assertEquals(0, receive(mode, symbols).validMessages());
    }

    private static String bits(String hex)
    {
        StringBuilder result = new StringBuilder();
        for(byte value: HexFormat.of().parseHex(hex))
        {
            for(int x = 0; x < 8; x++)
            {
                result.append((value >> x) & 1);
            }
        }
        return result.toString();
    }

    private static String packet(String hex)
    {
        String data = "01111110" + bits(hex).replace("11111", "111110") + "01111110";
        StringBuilder levels = new StringBuilder("0"); //Initial NRZI level before the opening flag
        int level = 0;
        for(char bit: data.toCharArray())
        {
            if(bit == '0')
            {
                level ^= 1;
            }
            levels.append(level);
        }
        return levels.toString();
    }

    private static String differential(String data)
    {
        StringBuilder result = new StringBuilder();
        char last = '0';
        for(char bit: data.toCharArray())
        {
            result.append(bit == last ? '0' : '1');
            last = bit;
        }
        return result.toString();
    }

    /**
     * Fractional symbol timing, DC offset, additive noise and deliberately misaligned buffer boundaries.
     * AIS, DGPS and ACARS take I/Q. The other modes use the analyzer's 8 kHz FM discriminator output.
     */
    private static CandidateResult receive(Mode mode, String symbols)
    {
        return receive(mode, symbols, 50000);
    }

    private static CandidateResult receive(Mode mode, String symbols, int sampleRate)
    {
        DataCandidate candidate = new DataCandidate(mode);
        candidate.start(sampleRate);
        int rate = candidate.isBaseband() ? sampleRate : 8000;
        String data = "01".repeat(24) + symbols + "01010101";
        float[] i = new float[(int)(data.length() * rate / mode.baud)];
        float[] q = new float[i.length];
        Random noise = new Random(17);
        double phase = 0.45;
        double carrier = 0;

        for(int x = 0; x < i.length; x++)
        {
            int index = (int)((x + 0.37) * mode.baud / rate);
            boolean mark = data.charAt(index) == '1';
            phase += 2 * Math.PI * (mark ? mode.mark : mode.space) / rate;
            double audio = Math.sin(phase);
            if(mode == Mode.AIS)
            {
                //Gaussian frequency pulse, BT=0.4, h=0.5 and a 250 Hz residual carrier offset.
                double frequency = 0;
                double weight = 0;
                for(int k = -6; k <= 6; k++)
                {
                    double sigma = Math.sqrt(Math.log(2)) * rate / (2 * Math.PI * 0.4 * 9600);
                    double g = Math.exp(-0.5 * k * k / (sigma * sigma));
                    int bit = Math.clamp((int)((x + k) * 9600.0 / rate), 0, data.length() - 1);
                    frequency += g * (data.charAt(bit) == '1' ? 2400 : -2400);
                    weight += g;
                }
                carrier += 2 * Math.PI * (250 + frequency / weight) / rate;
            }
            else if(mode == Mode.DGPS)
            {
                carrier += 2 * Math.PI * (615 + (mark ? 3000 : -3000)) / rate;
            }
            else if(mode == Mode.ACARS)
            {
                carrier += 2 * Math.PI * 350 / rate;
            }

            double amplitude = mode == Mode.AIS ? 0.6 : 0.45 + 0.35 * audio;
            i[x] = (float)(amplitude * Math.cos(carrier) + 0.003 * noise.nextGaussian());
            q[x] = (float)(amplitude * Math.sin(carrier) + 0.003 * noise.nextGaussian());
        }

        for(int start = 0; start < i.length; start += 137)
        {
            int end = Math.min(start + 137, i.length);
            float[] buffer = Arrays.copyOfRange(i, start, end);
            if(candidate.isBaseband())
            {
                candidate.receive(new ComplexSamples(buffer, Arrays.copyOfRange(q, start, end), 0));
            }
            else
            {
                candidate.receiveAudio(buffer);
            }
        }
        assertTrue(candidate.isRunning(), candidate.getResult().toString());
        return candidate.getResult();
    }
}
