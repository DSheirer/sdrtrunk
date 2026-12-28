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

package io.github.dsheirer.dsp.squelch;

import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for automatic baseband recording activity detection.
 */
class BasebandSquelchDetectorTest
{
    private static final double NOISE_POWER = 4E-8; //-74 dB

    private static void feedNoise(BasebandSquelchDetector detector, double noisePower, double seconds,
                                  int sampleRate, Random random)
    {
        double sigma = Math.sqrt(noisePower / 2.0);
        int count = (int)Math.round(seconds * sampleRate);

        for(int x = 0; x < count; x++)
        {
            detector.process((float)(sigma * random.nextGaussian()), (float)(sigma * random.nextGaussian()));
        }
    }

    /**
     * Feeds a carrier whose total power (carrier + noise) is snrDb decibels over noisePower.
     */
    private static void feedCarrierOverNoise(BasebandSquelchDetector detector, double noisePower, double totalOverNoiseDb,
                                             double seconds, int sampleRate, Random random)
    {
        double totalPower = noisePower * Math.pow(10.0, totalOverNoiseDb / 10.0);
        double carrierAmplitude = Math.sqrt(Math.max(0.0, totalPower - noisePower));
        double sigma = Math.sqrt(noisePower / 2.0);
        int count = (int)Math.round(seconds * sampleRate);

        for(int x = 0; x < count; x++)
        {
            double i = carrierAmplitude + sigma * random.nextGaussian();
            double q = sigma * random.nextGaussian();
            detector.process((float)i, (float)q);
        }
    }

    @Test
    void noiseOnlyLearnsFloorAndStaysClosed()
    {
        for(int sampleRate: new int[]{25000, 50000})
        {
            Random random = new Random(100 + sampleRate);
            BasebandSquelchDetector detector = new BasebandSquelchDetector(sampleRate);
            assertTrue(detector.isRecording(), "Records until noise is measured");
            assertFalse(detector.hasNoiseFloor());

            feedNoise(detector, NOISE_POWER, 2.0, sampleRate, random);
            assertTrue(detector.hasNoiseFloor(), "Noise floor learned at " + sampleRate);
            assertFalse(detector.isRecording(), "Closed after learning noise at " + sampleRate);
            assertEquals(-74.0f, detector.getNoiseFloorDb(), 1.0f);

            double sigma = Math.sqrt(NOISE_POWER / 2.0);
            int samples = sampleRate * 30;

            for(int x = 0; x < samples; x++)
            {
                detector.process((float)(sigma * random.nextGaussian()), (float)(sigma * random.nextGaussian()));
                assertFalse(detector.isRecording(), "False trigger on noise at sample " + x + " rate " + sampleRate);
            }
        }
    }

    @Test
    void weakBurstOpensAndClosesAfterFiveHundredMillisecondHang()
    {
        for(int sampleRate: new int[]{25000, 50000})
        {
            for(double overNoiseDb: new double[]{6.0, 7.0, 8.0})
            {
                Random random = new Random(200 + sampleRate + (int)(overNoiseDb * 10));
                BasebandSquelchDetector detector = new BasebandSquelchDetector(sampleRate);
                feedNoise(detector, NOISE_POWER, 2.0, sampleRate, random);
                assertFalse(detector.isRecording());

                //Measure open time on weak burst
                double totalPower = NOISE_POWER * Math.pow(10.0, overNoiseDb / 10.0);
                double carrierAmplitude = Math.sqrt(totalPower - NOISE_POWER);
                double sigma = Math.sqrt(NOISE_POWER / 2.0);
                double openSeconds = -1.0;

                for(int x = 0; x < sampleRate / 2; x++)
                {
                    double i = carrierAmplitude + sigma * random.nextGaussian();
                    double q = sigma * random.nextGaussian();
                    detector.process((float)i, (float)q);

                    if(openSeconds < 0.0 && detector.isRecording())
                    {
                        openSeconds = (double)(x + 1) / sampleRate;
                    }
                }

                assertTrue(openSeconds > 0.0, "Opened on " + overNoiseDb + " dB burst at " + sampleRate);
                assertEquals(0.010, openSeconds, 0.006, "Open time for " + overNoiseDb + " dB at " + sampleRate);
                assertTrue(detector.isRecording());

                //Measure hang close time when returning to noise
                double closeSeconds = -1.0;

                for(int x = 0; x < sampleRate * 2; x++)
                {
                    detector.process((float)(sigma * random.nextGaussian()), (float)(sigma * random.nextGaussian()));

                    if(!detector.isRecording())
                    {
                        closeSeconds = (double)(x + 1) / sampleRate;
                        break;
                    }
                }

                assertEquals(0.500, closeSeconds, 0.015, "Hang time for " + overNoiseDb + " dB at " + sampleRate);
            }
        }
    }

    @Test
    void gapShorterThanHangStaysOpen()
    {
        Random random = new Random(301);
        int sampleRate = 25000;
        BasebandSquelchDetector detector = new BasebandSquelchDetector(sampleRate);
        feedNoise(detector, NOISE_POWER, 2.0, sampleRate, random);
        assertFalse(detector.isRecording());

        feedCarrierOverNoise(detector, NOISE_POWER, 7.0, 0.25, sampleRate, random);
        assertTrue(detector.isRecording());

        //300 ms noise gap (< 500 ms hang) must remain open for every sample
        double sigma = Math.sqrt(NOISE_POWER / 2.0);
        int gapSamples = (int)Math.round(0.30 * sampleRate);

        for(int x = 0; x < gapSamples; x++)
        {
            detector.process((float)(sigma * random.nextGaussian()), (float)(sigma * random.nextGaussian()));
            assertTrue(detector.isRecording(), "Closed too early during short gap at sample " + x);
        }

        feedCarrierOverNoise(detector, NOISE_POWER, 7.0, 0.25, sampleRate, random);
        assertTrue(detector.isRecording());

        feedNoise(detector, NOISE_POWER, 0.60, sampleRate, random);
        assertFalse(detector.isRecording());
    }

    @Test
    void carrierLongerThanSixtySecondsStaysOpen()
    {
        Random random = new Random(401);
        int sampleRate = 25000;
        BasebandSquelchDetector detector = new BasebandSquelchDetector(sampleRate);
        feedNoise(detector, NOISE_POWER, 2.0, sampleRate, random);
        assertFalse(detector.isRecording());
        float learnedFloorDb = detector.getNoiseFloorDb();

        //Open with a 7 dB carrier and sustain it for 75 seconds (no carrier timeout)
        feedCarrierOverNoise(detector, NOISE_POWER, 7.0, 0.1, sampleRate, random);
        assertTrue(detector.isRecording());

        double totalPower = NOISE_POWER * Math.pow(10.0, 7.0 / 10.0);
        double carrierAmplitude = Math.sqrt(totalPower - NOISE_POWER);
        double sigma = Math.sqrt(NOISE_POWER / 2.0);
        int sustainedSamples = sampleRate * 75;

        for(int x = 0; x < sustainedSamples; x++)
        {
            double i = carrierAmplitude + sigma * random.nextGaussian();
            double q = sigma * random.nextGaussian();
            detector.process((float)i, (float)q);
            assertTrue(detector.isRecording(), "Carrier closed at sample " + x);
        }

        assertEquals(learnedFloorDb, detector.getNoiseFloorDb(), 0.01f, "Noise floor frozen while recording");

        //Returns to noise and closes after hang
        feedNoise(detector, NOISE_POWER, 0.6, sampleRate, random);
        assertFalse(detector.isRecording());
    }

    @Test
    void startupDuringTransmissionRecordsUntilNoiseArrives()
    {
        Random random = new Random(501);
        int sampleRate = 25000;
        BasebandSquelchDetector detector = new BasebandSquelchDetector(sampleRate);

        //Control channel or transmission already in progress from sample 0 for > 60 seconds
        double totalPower = NOISE_POWER * Math.pow(10.0, 7.0 / 10.0);
        double carrierAmplitude = Math.sqrt(totalPower - NOISE_POWER);
        double sigma = Math.sqrt(NOISE_POWER / 2.0);
        int samples = sampleRate * 65;

        for(int x = 0; x < samples; x++)
        {
            double i = carrierAmplitude + sigma * random.nextGaussian();
            double q = sigma * random.nextGaussian();
            detector.process((float)i, (float)q);
            assertTrue(detector.isRecording(), "Lost startup transmission at sample " + x);
        }

        assertFalse(detector.hasNoiseFloor(), "Carrier must not be mistaken for noise");

        //Once real noise arrives, floor is learned and normal splitting begins
        feedNoise(detector, NOISE_POWER, 1.5, sampleRate, random);
        assertTrue(detector.hasNoiseFloor());
        assertFalse(detector.isRecording());

        feedCarrierOverNoise(detector, NOISE_POWER, 7.0, 0.2, sampleRate, random);
        assertTrue(detector.isRecording());
        feedNoise(detector, NOISE_POWER, 0.6, sampleRate, random);
        assertFalse(detector.isRecording());
    }

    @Test
    void noiseFloorStepUpRecoversInsteadOfRecordingForever()
    {
        Random random = new Random(601);
        int sampleRate = 25000;
        double lowNoise = 1E-9; //-90 dB
        double highNoise = 1.6E-8; //-78 dB (+12 dB gain step)
        BasebandSquelchDetector detector = new BasebandSquelchDetector(sampleRate);

        feedNoise(detector, lowNoise, 2.0, sampleRate, random);
        assertFalse(detector.isRecording());
        assertEquals(-90.0f, detector.getNoiseFloorDb(), 1.0f);

        //Noise jumps +12 dB: initially opens, then recovers once sustained noise is observed
        feedNoise(detector, highNoise, 0.05, sampleRate, random);
        assertTrue(detector.isRecording());

        feedNoise(detector, highNoise, 4.0, sampleRate, random);
        assertFalse(detector.isRecording(), "Should recover and close after noise floor step up");
        assertEquals(-78.0f, detector.getNoiseFloorDb(), 1.0f);

        //Stays closed on the new noise floor
        double sigma = Math.sqrt(highNoise / 2.0);

        for(int x = 0; x < sampleRate * 10; x++)
        {
            detector.process((float)(sigma * random.nextGaussian()), (float)(sigma * random.nextGaussian()));
            assertFalse(detector.isRecording(), "Reopened on raised noise floor at sample " + x);
        }

        //A weak burst over the new noise floor still opens and closes normally
        feedCarrierOverNoise(detector, highNoise, 7.0, 0.2, sampleRate, random);
        assertTrue(detector.isRecording());
        feedNoise(detector, highNoise, 0.6, sampleRate, random);
        assertFalse(detector.isRecording());
    }
}
