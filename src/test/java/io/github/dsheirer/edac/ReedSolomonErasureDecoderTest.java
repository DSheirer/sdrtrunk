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

package io.github.dsheirer.edac;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the Reed-Solomon errors-and-erasures decoder against the P25 RS(63,35,29) code.
 */
public class ReedSolomonErasureDecoderTest
{
    private static final int N = 63;
    private static final int K = 35;
    private static final int PARITY = N - K;
    private int[] randomCodeword(Random random)
    {
        int[] message = new int[K];

        for(int i = 0; i < K; i++)
        {
            message[i] = random.nextInt(64);
        }

        return ReedSolomonTestEncoder.encode(message);
    }

    /**
     * Corrupts the codeword with the specified number of errors and erasures at distinct random positions.
     * @return erasure positions
     */
    private int[] corrupt(int[] codeword, int errors, int erasures, Random random)
    {
        int[] positions = new int[N];

        for(int i = 0; i < N; i++)
        {
            positions[i] = i;
        }

        for(int i = N - 1; i > 0; i--)
        {
            int j = random.nextInt(i + 1);
            int t = positions[i];
            positions[i] = positions[j];
            positions[j] = t;
        }

        for(int i = 0; i < errors; i++)
        {
            codeword[positions[i]] ^= 1 + random.nextInt(63);
        }

        int[] erased = Arrays.copyOfRange(positions, errors, errors + erasures);

        for(int position : erased)
        {
            codeword[position] = random.nextInt(64);
        }

        return erased;
    }

    @Test
    public void encoderProducesValidCodewords()
    {
        Random random = new Random(1);
        BerlekempMassey reference = new ReedSolomon_63_35_29_P25();

        for(int trial = 0; trial < 100; trial++)
        {
            int[] codeword = randomCodeword(random);
            int[] output = new int[N];
            assertFalse(reference.decode(codeword, output));
            assertArrayEquals(codeword, output);
        }
    }

    @Test
    public void correctsErrorsAndErasuresWithinCapacity()
    {
        Random random = new Random(2);
        ReedSolomonErasureDecoder decoder = ReedSolomonErasureDecoder.p25_63_35_29();

        for(int erasures = 0; erasures <= PARITY; erasures++)
        {
            int maxErrors = (PARITY - erasures) / 2;

            for(int errors = 0; errors <= maxErrors; errors++)
            {
                for(int trial = 0; trial < 20; trial++)
                {
                    int[] codeword = randomCodeword(random);
                    int[] received = codeword.clone();
                    int[] erased = corrupt(received, errors, erasures, random);
                    int[] output = new int[N];
                    assertFalse(decoder.decode(received, output, erased, erased.length),
                            "Failed with errors [" + errors + "] erasures [" + erasures + "]");
                    assertArrayEquals(codeword, output, "Errors [" + errors + "] erasures [" + erasures + "]");
                }
            }
        }
    }

    @Test
    public void detectsMostDecodingFailuresBeyondCapacity()
    {
        Random random = new Random(3);
        ReedSolomonErasureDecoder decoder = ReedSolomonErasureDecoder.p25_63_35_29();
        int miscorrections = 0;
        int trials = 1000;

        for(int trial = 0; trial < trials; trial++)
        {
            int[] codeword = randomCodeword(random);
            int[] received = codeword.clone();
            int erasures = 6;
            int errors = (PARITY - erasures) / 2 + 3;
            int[] erased = corrupt(received, errors, erasures, random);
            int[] output = new int[N];

            if(!decoder.decode(received, output, erased, erased.length))
            {
                //A miscorrection must still produce a valid (but incorrect) codeword
                assertFalse(Arrays.equals(codeword, output));
                int[] check = new int[N];
                assertFalse(new ReedSolomon_63_35_29_P25().decode(output, check));
                miscorrections++;
            }
        }

        assertTrue(miscorrections < trials / 100, "Miscorrections: " + miscorrections);
    }

    @Test
    public void matchesErrorsOnlyDecoder()
    {
        Random random = new Random(4);
        ReedSolomonErasureDecoder decoder = ReedSolomonErasureDecoder.p25_63_35_29();
        BerlekempMassey reference = new ReedSolomon_63_35_29_P25();

        for(int trial = 0; trial < 500; trial++)
        {
            int[] received = randomCodeword(random);
            corrupt(received, random.nextInt(18), 0, random);
            int[] output = new int[N];
            int[] referenceOutput = new int[N];
            boolean failed = decoder.decode(received, output, new int[0], 0);
            boolean referenceFailed = reference.decode(received, referenceOutput);
            assertEquals(referenceFailed, failed);

            if(!failed)
            {
                assertArrayEquals(referenceOutput, output);
            }
        }
    }

    /**
     * Shortened P25 Phase 1 codes: RS(24,12,13), RS(24,16,9) and RS(36,20,17).
     */
    private static final int[][] SHORTENED_CODES = {{24, 12}, {24, 16}, {36, 20}};

    private static ReedSolomonErasureDecoder getShortenedDecoder(int n, int k)
    {
        switch(n * 100 + k)
        {
            case 2412:
                return ReedSolomonErasureDecoder.p25_24_12_13();
            case 2416:
                return ReedSolomonErasureDecoder.p25_24_16_9();
            case 3620:
                return ReedSolomonErasureDecoder.p25_36_20_17();
            default:
                throw new IllegalArgumentException("Unrecognized code " + n + "," + k);
        }
    }

    private static BerlekempMassey getShortenedReference(int n, int k)
    {
        switch(n * 100 + k)
        {
            case 2412:
                return new ReedSolomon_24_12_13_P25();
            case 2416:
                return new ReedSolomon_24_16_9_P25();
            case 3620:
                return new ReedSolomon_63_47_17_P25();
            default:
                throw new IllegalArgumentException("Unrecognized code " + n + "," + k);
        }
    }

    /**
     * Random codeword of the shortened code, as a 63 symbol array with zeros in the shortened symbols n - 62.
     */
    private static int[] randomShortenedCodeword(int n, int k, Random random)
    {
        int parity = n - k;
        int[] message = new int[63 - parity];

        for(int i = 0; i < k; i++)
        {
            message[i] = random.nextInt(64);
        }

        return ReedSolomonTestEncoder.encode(message, parity);
    }

    /**
     * Corrupts the codeword with the errors and erasures at distinct random positions in symbols 0 to n - 1.
     * @return erasure positions
     */
    private static int[] corruptShortened(int[] codeword, int n, int errors, int erasures, Random random)
    {
        int[] positions = new int[n];

        for(int i = 0; i < n; i++)
        {
            positions[i] = i;
        }

        for(int i = n - 1; i > 0; i--)
        {
            int j = random.nextInt(i + 1);
            int t = positions[i];
            positions[i] = positions[j];
            positions[j] = t;
        }

        for(int i = 0; i < errors; i++)
        {
            codeword[positions[i]] ^= 1 + random.nextInt(63);
        }

        int[] erased = Arrays.copyOfRange(positions, errors, errors + erasures);

        for(int position : erased)
        {
            codeword[position] = random.nextInt(64);
        }

        return erased;
    }

    @Test
    public void shortenedCodesCorrectErrorsAndErasuresWithinCapacity()
    {
        Random random = new Random(5);

        for(int[] code : SHORTENED_CODES)
        {
            int n = code[0];
            int k = code[1];
            int parity = n - k;
            ReedSolomonErasureDecoder decoder = getShortenedDecoder(n, k);
            assertEquals(parity, decoder.getParityCount());

            for(int erasures = 0; erasures <= parity; erasures++)
            {
                for(int errors = 0; errors <= (parity - erasures) / 2; errors++)
                {
                    for(int trial = 0; trial < 20; trial++)
                    {
                        int[] codeword = randomShortenedCodeword(n, k, random);
                        int[] received = Arrays.copyOf(codeword, n);
                        int[] erased = corruptShortened(received, n, errors, erasures, random);
                        int[] output = new int[n];
                        String label = "RS(" + n + "," + k + ") errors [" + errors + "] erasures [" + erasures + "]";
                        assertFalse(decoder.decode(received, output, erased, erased.length), label);
                        assertArrayEquals(Arrays.copyOf(codeword, n), output, label);
                    }
                }
            }
        }
    }

    /**
     * The shortened decoder agrees with the errors-only decoder of the full length code, except that it rejects a
     * decode that corrects a shortened symbol, which is known to be zero.
     */
    @Test
    public void shortenedCodesMatchErrorsOnlyDecoder()
    {
        Random random = new Random(6);
        int shortenedCorrections = 0;

        for(int[] code : SHORTENED_CODES)
        {
            int n = code[0];
            int k = code[1];
            ReedSolomonErasureDecoder decoder = getShortenedDecoder(n, k);
            BerlekempMassey reference = getShortenedReference(n, k);

            for(int trial = 0; trial < 20000; trial++)
            {
                int[] received = randomShortenedCodeword(n, k, random);
                corruptShortened(received, n, random.nextInt(n - k + 1), 0, random);
                int[] output = new int[n];
                int[] referenceOutput = new int[63];
                boolean failed = decoder.decode(received, output, new int[0], 0);
                boolean referenceFailed = reference.decode(received, referenceOutput);
                boolean shortenedCorrection = false;

                for(int x = n; x < 63; x++)
                {
                    shortenedCorrection |= referenceOutput[x] != 0;
                }

                if(!referenceFailed && shortenedCorrection)
                {
                    shortenedCorrections++;
                    assertTrue(failed, "RS(" + n + "," + k + ") trial " + trial);
                }
                else
                {
                    assertEquals(referenceFailed, failed, "RS(" + n + "," + k + ") trial " + trial);

                    if(!failed)
                    {
                        assertArrayEquals(Arrays.copyOf(referenceOutput, n), output);
                    }
                }
            }

        }

        assertTrue(shortenedCorrections > 0, "Shortened symbol corrections: " + shortenedCorrections);
    }

    /**
     * Errors-and-erasures decode with two parity symbols to spare: 2v + e <= n - k - 2.  Errors-only decode up to the
     * full capability, also when the erasures (which aren't needed) are listed.
     */
    @Test
    public void fallbackCorrectsWithinCapacity()
    {
        Random random = new Random(7);

        for(int[] code : SHORTENED_CODES)
        {
            int n = code[0];
            int k = code[1];
            int parity = n - k;
            ReedSolomonErasureDecoder decoder = getShortenedDecoder(n, k);

            for(int erasures = 0; erasures <= parity - 2; erasures++)
            {
                int maxErrors = Math.max(parity / 2 - erasures, (parity - 2 - erasures) / 2);

                for(int errors = 0; errors <= maxErrors; errors++)
                {
                    for(int trial = 0; trial < 20; trial++)
                    {
                        int[] codeword = randomShortenedCodeword(n, k, random);
                        int[] received = Arrays.copyOf(codeword, n);
                        int[] erased = corruptShortened(received, n, errors, erasures, random);
                        int[] output = new int[n];
                        String label = "RS(" + n + "," + k + ") errors [" + errors + "] erasures [" + erasures + "]";
                        assertFalse(decoder.decodeWithErasureFallback(received, output, erased, erased.length), label);
                        assertArrayEquals(Arrays.copyOf(codeword, n), output, label);
                    }
                }
            }
        }
    }

    /**
     * An errors-and-erasures decode that leaves fewer than two parity symbols unused is rejected and the output is the
     * received codeword.
     */
    @Test
    public void fallbackRejectsDecodeWithoutTwoSpareParitySymbols()
    {
        Random random = new Random(8);

        for(int[] code : SHORTENED_CODES)
        {
            int n = code[0];
            int k = code[1];
            int parity = n - k;
            ReedSolomonErasureDecoder decoder = getShortenedDecoder(n, k);

            //Erasures only, and one error with erasures, that use n - k - 1 or n - k parity symbols
            int[][] patterns = {{0, parity - 1}, {0, parity}, {1, parity - 3}, {1, parity - 2}};

            for(int[] pattern : patterns)
            {
                for(int trial = 0; trial < 20; trial++)
                {
                    int[] codeword = randomShortenedCodeword(n, k, random);
                    int[] received = Arrays.copyOf(codeword, n);
                    int[] erased = corruptShortened(received, n, pattern[0], pattern[1], random);

                    //Change every erased symbol so that the errors-only decode can't correct them
                    for(int position : erased)
                    {
                        received[position] = codeword[position] ^ (1 + random.nextInt(63));
                    }

                    int[] output = new int[n];
                    String label = "RS(" + n + "," + k + ") errors [" + pattern[0] + "] erasures [" + pattern[1] + "]";
                    int[] check = new int[n];
                    assertFalse(decoder.decode(received, check, erased, erased.length), label);
                    assertTrue(decoder.decodeWithErasureFallback(received, output, erased, erased.length), label);
                    assertArrayEquals(received, output, label);
                }
            }
        }
    }
}
