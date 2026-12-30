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
package io.github.dsheirer.module.decode.tonealert;

import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.module.decode.nbfm.NBFMDecoder;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.SourceEvent;
import org.junit.jupiter.api.Test;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.BufferedInputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Plays the test-signals fake page recording (FakePageRecording.java) through the NBFM decoder with the Lane
 * station alert configured and checks when the audio is muted, alerting and open.
 */
public class StationAlertRecordingTest
{
    private static final File RECORDING = new File("test-signals/lane_page_461575_center_461500.wav");
    private static final double CHANNEL_OFFSET = 75_000.0;
    private static final int DECIMATION = 5;

    private enum Output {ALERT, AUDIO}

    private record Segment(Output output, double start, double end) {}

    @Test
    void recordingAlertsAndHolds() throws Exception
    {
        recordingAlertsAndHolds(false);
    }

    @Test
    void noiseReductionDoesNotChangeTheAlerts() throws Exception
    {
        recordingAlertsAndHolds(true);
    }

    private void recordingAlertsAndHolds(boolean noiseReduction) throws Exception
    {
        assumeTrue(RECORDING.isFile(), "Run test-signals/FakePageRecording.java to create the recording");
        StationAlertMode.setOpen(false);

        DecodeConfigNBFM config = new DecodeConfigNBFM();
        config.setAudioALC(true);
        config.setAudioNoiseReduction(noiseReduction);
        config.setToneAlertEnabled(true);
        config.setToneAlertToneA(1153.4);
        config.setToneAlertToneB(1357.6);
        NBFMDecoder decoder = new NBFMDecoder(config);
        decoder.setMessageListener(message -> {});

        List<Segment> segments = new ArrayList<>();
        List<String> calls = new ArrayList<>();
        double[] now = new double[1];

        decoder.setBufferListener(buffer -> {
            Output output = isAlertSound(buffer) ? Output.ALERT : Output.AUDIO;
            double end = now[0];
            double start = end - buffer.length / 8000.0;
            Segment last = segments.isEmpty() ? null : segments.getLast();

            if(last != null && last.output() == output && start - last.end() < 0.25)
            {
                segments.set(segments.size() - 1, new Segment(output, last.start(), end));
            }
            else
            {
                segments.add(new Segment(output, start, end));
            }
        });
        decoder.setDecoderStateListener(event -> {
            if(event.getEvent() == DecoderStateEvent.Event.START || event.getEvent() == DecoderStateEvent.Event.END)
            {
                calls.add(String.format("%.1f %s", now[0], event.getEvent()));
            }
        });

        try(AudioInputStream stream = AudioSystem.getAudioInputStream(new BufferedInputStream(
            new java.io.FileInputStream(RECORDING))))
        {
            double sampleRate = stream.getFormat().getSampleRate();
            decoder.getSourceEventListener().receive(SourceEvent.sampleRateChange(sampleRate / DECIMATION));
            float[] taps = lowPass(101, 20_000.0 / sampleRate);
            float[] historyI = new float[taps.length];
            float[] historyQ = new float[taps.length];
            int historyPointer = 0;
            long sample = 0;
            byte[] bytes = new byte[4 * 5000];
            int read;

            while((read = stream.readNBytes(bytes, 0, bytes.length)) > 0)
            {
                ByteBuffer buffer = ByteBuffer.wrap(bytes, 0, read).order(ByteOrder.LITTLE_ENDIAN);
                int frames = read / 4;
                float[] i = new float[frames / DECIMATION + 1];
                float[] q = new float[frames / DECIMATION + 1];
                int out = 0;

                for(int x = 0; x < frames; x++)
                {
                    double inI = buffer.getShort() / 32768.0;
                    double inQ = buffer.getShort() / 32768.0;
                    double angle = -2 * Math.PI * CHANNEL_OFFSET * sample / sampleRate;
                    double cos = Math.cos(angle);
                    double sin = Math.sin(angle);
                    historyI[historyPointer] = (float)(inI * cos - inQ * sin);
                    historyQ[historyPointer] = (float)(inI * sin + inQ * cos);
                    historyPointer = (historyPointer + 1) % taps.length;
                    sample++;

                    if(sample % DECIMATION == 0)
                    {
                        float sumI = 0;
                        float sumQ = 0;

                        for(int t = 0; t < taps.length; t++)
                        {
                            int index = (historyPointer + t) % taps.length;
                            sumI += taps[t] * historyI[index];
                            sumQ += taps[t] * historyQ[index];
                        }

                        i[out] = sumI;
                        q[out] = sumQ;
                        out++;
                    }
                }

                now[0] = sample / sampleRate;
                decoder.receive(new ComplexSamples(java.util.Arrays.copyOf(i, out), java.util.Arrays.copyOf(q, out),
                    0));
            }
        }

        System.out.println("Station alert recording timeline:");
        segments.forEach(segment -> System.out.printf("  %5.1f - %5.1f s  %s%n", segment.start(), segment.end(),
            segment.output()));
        System.out.println("Calls: " + calls);

        List<Segment> alerts = segments.stream().filter(segment -> segment.output() == Output.ALERT).toList();
        assertEquals(2, alerts.size(), "two alerts for the twice-sent page");
        assertTrue(alerts.get(0).start() > 18.5 && alerts.get(0).start() < 19.6, "first alert opens during tone B");
        assertTrue(alerts.get(1).start() > 22.5 && alerts.get(1).start() < 23.6, "second alert opens during tone B");

        for(Segment segment : segments)
        {
            assertTrue(segment.start() > 17.5, "nothing plays before the Lane page: " + segment);
            assertTrue(segment.end() < 55.0, "nothing plays after the 30 second hold: " + segment);
        }

        assertTrue(segments.stream().anyMatch(segment -> segment.output() == Output.AUDIO &&
            segment.start() < 26.5 && segment.end() > 39.0), "dispatch audio plays after the tones");
        assertTrue(segments.stream().anyMatch(segment -> segment.output() == Output.AUDIO &&
            segment.start() < 47.5 && segment.end() > 52.5), "follow-up inside the hold plays");

        //Closed only mutes: traffic before the page and after the hold is still a call
        assertEquals(10, calls.size(), "every transmission is a call: " + calls);
        assertTrue(calls.getFirst().endsWith("START") && Double.parseDouble(calls.getFirst().split(" ")[0]) < 3.0,
            "muted traffic before the page is a call: " + calls);
        assertTrue(calls.get(8).endsWith("START") && Double.parseDouble(calls.get(8).split(" ")[0]) > 55.0,
            "muted traffic after the hold is a call: " + calls);
    }

    /**
     * Identifies the built-in alert warble by the energy at its two tones.
     */
    private static boolean isAlertSound(float[] buffer)
    {
        double energy = 0;

        for(float sample : buffer)
        {
            energy += sample * sample;
        }

        if(energy < 1e-9)
        {
            return false;
        }

        //A buffer that spans a warble step holds half of each tone, which measures about 0.25 at each frequency
        double tones = goertzel(buffer, 2900.0) + goertzel(buffer, 2050.0);
        return tones * 2.0 / (buffer.length * energy) > 0.4;
    }

    private static double goertzel(float[] buffer, double frequency)
    {
        double coefficient = 2.0 * Math.cos(2.0 * Math.PI * frequency / 8000.0);
        double s1 = 0;
        double s2 = 0;

        for(float sample : buffer)
        {
            double s = sample + coefficient * s1 - s2;
            s2 = s1;
            s1 = s;
        }

        return s1 * s1 + s2 * s2 - coefficient * s1 * s2;
    }

    private static float[] lowPass(int length, double cutoff)
    {
        float[] taps = new float[length];
        double sum = 0;
        int middle = length / 2;

        for(int x = 0; x < length; x++)
        {
            int n = x - middle;
            double sinc = n == 0 ? 2 * cutoff : Math.sin(2 * Math.PI * cutoff * n) / (Math.PI * n);
            double window = 0.54 - 0.46 * Math.cos(2 * Math.PI * x / (length - 1));
            taps[x] = (float)(sinc * window);
            sum += taps[x];
        }

        for(int x = 0; x < length; x++)
        {
            taps[x] /= sum;
        }

        return taps;
    }
}
