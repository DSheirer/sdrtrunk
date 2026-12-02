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

package io.github.dsheirer.module.decode.p25.phase1.message;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.hdu.HDUMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.hdu.HeaderData;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.LinkControlWord;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.EncryptionSyncParameters;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.LDU1Message;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.LDU2Message;
import io.github.dsheirer.module.decode.p25.phase1.message.tdu.TDULCMessage;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Monte Carlo measurement of the HDU, LDU1, LDU2 and TDULC decoders over a binary symmetric channel.  Each trial
 * encodes random hex bits, flips each bit of the inner code words with the bit error probability and decodes the frame
 * with the message class.  A trial is recovered when the decoded word is valid and matches, wrong when it is valid
 * and doesn't match, and failed when it is invalid.  The seed is fixed so the counts are reproducible.
 *
 * Takes about two minutes, so it only runs when the P25P1_RS_MEASUREMENT environment variable is true:
 *
 * P25P1_RS_MEASUREMENT=true ./gradlew test --tests '*P25P1ReedSolomonMeasurementTest'
 */
@EnabledIfEnvironmentVariable(named = "P25P1_RS_MEASUREMENT", matches = "true")
public class P25P1ReedSolomonMeasurementTest
{
    private static final int TRIALS = 100_000;
    private static final long SEED = 102;
    private static final double[] LDU_BIT_ERROR_RATES = {0.04, 0.05, 0.06, 0.07, 0.08, 0.10};
    private static final double[] TDULC_BIT_ERROR_RATES = {0.08, 0.10, 0.11, 0.12, 0.13, 0.14};
    private static final double[] HDU_BIT_ERROR_RATES = {0.11, 0.12, 0.13, 0.14, 0.15, 0.16};

    private enum Result
    {
        RECOVERED, FAILED, WRONG
    }

    private interface Trial
    {
        Result run(Random random, double bitErrorRate);
    }

    @Test
    public void measure()
    {
        measure("LDU1 LC RS(24,12,13)", LDU_BIT_ERROR_RATES, P25P1ReedSolomonMeasurementTest::ldu1);
        measure("LDU2 ESS RS(24,16,9)", LDU_BIT_ERROR_RATES, P25P1ReedSolomonMeasurementTest::ldu2);
        measure("TDULC LC RS(24,12,13)", TDULC_BIT_ERROR_RATES, P25P1ReedSolomonMeasurementTest::tdulc);
        measure("HDU RS(36,20,17)", HDU_BIT_ERROR_RATES, P25P1ReedSolomonMeasurementTest::hdu);
    }

    private static void measure(String label, double[] bitErrorRates, Trial trial)
    {
        System.out.println(label + " trials:" + TRIALS + " seed:" + SEED);
        System.out.println("| BER | recovered | failed | wrong |");

        for(double bitErrorRate : bitErrorRates)
        {
            Random random = new Random(SEED);
            int[] counts = new int[Result.values().length];

            for(int x = 0; x < TRIALS; x++)
            {
                counts[trial.run(random, bitErrorRate).ordinal()]++;
            }

            System.out.printf("| %.0f%% | %d | %d | %d |%n", bitErrorRate * 100, counts[Result.RECOVERED.ordinal()],
                counts[Result.FAILED.ordinal()], counts[Result.WRONG.ordinal()]);
        }
    }

    /**
     * Flips each bit in the range with the bit error probability.
     */
    private static void addErrors(CorrectedBinaryMessage message, int start, int length, Random random,
                                  double bitErrorRate)
    {
        for(int x = start; x < start + length; x++)
        {
            if(random.nextDouble() < bitErrorRate)
            {
                message.flip(x);
            }
        }
    }

    private static void addLDUErrors(CorrectedBinaryMessage message, Random random, double bitErrorRate)
    {
        for(int start : P25P1TestEncoder.LDU_WORD_STARTS)
        {
            addErrors(message, start, 10, random, bitErrorRate);
        }
    }

    /**
     * Indicates if the decoded word holds the data hex bits.
     */
    private static boolean matches(BinaryMessage decoded, int[] data)
    {
        for(int x = 0; x < data.length; x++)
        {
            if(decoded.getInt(x * 6, x * 6 + 5) != data[x])
            {
                return false;
            }
        }

        return true;
    }

    private static Result result(boolean valid, boolean matches)
    {
        if(!valid)
        {
            return Result.FAILED;
        }

        return matches ? Result.RECOVERED : Result.WRONG;
    }

    private static Result ldu1(Random random, double bitErrorRate)
    {
        int[] data = P25P1TestEncoder.randomHexBits(random, 12);
        CorrectedBinaryMessage message = P25P1TestEncoder.ldu(P25P1TestEncoder.encodeReedSolomon(data, 12));
        addLDUErrors(message, random, bitErrorRate);
        LinkControlWord lc = new LDU1Message(message, 0x293, 0L).getLinkControlWord();
        return result(lc.isValid(), matches(lc.getMessage(), data));
    }

    private static Result ldu2(Random random, double bitErrorRate)
    {
        int[] data = P25P1TestEncoder.randomHexBits(random, 16);
        CorrectedBinaryMessage message = P25P1TestEncoder.ldu(P25P1TestEncoder.encodeReedSolomon(data, 8));
        addLDUErrors(message, random, bitErrorRate);
        EncryptionSyncParameters ess = new LDU2Message(message, 0x293, 0L).getEncryptionSyncParameters();

        BinaryMessage expectedMessage = new BinaryMessage(96);

        for(int x = 0; x < 16; x++)
        {
            expectedMessage.load(x * 6, 6, data[x]);
        }

        EncryptionSyncParameters expected = new EncryptionSyncParameters(expectedMessage);
        boolean matches = expected.getMessageIndicator().equals(ess.getMessageIndicator()) &&
            expected.getEncryptionKey().getValue().getAlgorithm() == ess.getEncryptionKey().getValue().getAlgorithm() &&
            expected.getEncryptionKey().getValue().getKey() == ess.getEncryptionKey().getValue().getKey();
        return result(ess.isValid(), matches);
    }

    private static Result tdulc(Random random, double bitErrorRate)
    {
        int[] data = P25P1TestEncoder.randomHexBits(random, 12);
        CorrectedBinaryMessage message = P25P1TestEncoder.tdulc(P25P1TestEncoder.encodeReedSolomon(data, 12));
        addErrors(message, 0, message.size(), random, bitErrorRate);
        LinkControlWord lc = new TDULCMessage(message, 0x293, 0L).getLinkControlWord();
        return result(lc.isValid(), matches(lc.getMessage(), data));
    }

    private static Result hdu(Random random, double bitErrorRate)
    {
        int[] data = P25P1TestEncoder.randomHexBits(random, 20);
        CorrectedBinaryMessage message = P25P1TestEncoder.hdu(P25P1TestEncoder.encodeReedSolomon(data, 16));
        addErrors(message, 0, message.size(), random, bitErrorRate);
        HDUMessage hdu = new HDUMessage(message, 0x293, 0L);
        boolean valid = hdu.isValid();
        HeaderData headerData = hdu.getHeaderData();
        return result(valid && headerData.isValid(), matches(headerData.getMessage(), data));
    }
}
