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

import io.github.dsheirer.settings.Setting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Minitor-style pager alert sound at 8 kHz that replaces the channel audio while it plays.
 *
 * Uses SDRTrunk/alerts/minitor_alert.wav in the user's home folder when present, looped, otherwise a synthesized
 * high/low warble.
 */
public class MinitorAlertTone
{
    private static final Logger mLog = LoggerFactory.getLogger(MinitorAlertTone.class);
    public static final Path ALERT_FILE = Path.of(System.getProperty("user.home"), "SDRTrunk", "alerts",
        "minitor_alert.wav");
    /**
     * System property that overrides the alert file location
     */
    public static final String ALERT_FILE_PROPERTY = "sdrtrunk.station.alert.sound";
    private static final double SAMPLE_RATE = TwoToneDetector.SAMPLE_RATE;
    private static final double HIGH_TONE = 2900.0;
    private static final double LOW_TONE = 2050.0;
    private static final int WARBLE_SAMPLES = 800;
    private static final float AMPLITUDE = 0.4f;
    private static final int RAMP_SAMPLES = 40;
    private static final Map<Path,CachedSound> sSounds = new HashMap<>();

    private final float[] mFileSamples;
    private int mPosition;
    private int mRampPosition;
    private double mPhase;

    public MinitorAlertTone()
    {
        this(null);
    }

    /**
     * Constructs an instance
     * @param alertSound WAV file for this tone set, or null/blank to use the station alert sound in Settings
     */
    public MinitorAlertTone(String alertSound)
    {
        mFileSamples = loadAlertFile(alertSound);
    }

    /**
     * Restarts the alert sound from the beginning.
     */
    public void restart()
    {
        mPosition = 0;
        mRampPosition = 0;
        mPhase = 0;
    }

    /**
     * Fills a buffer with the next alert samples.
     * @param length of the buffer
     * @return alert samples
     */
    public float[] next(int length)
    {
        float[] samples = new float[length];

        if(mFileSamples != null && mFileSamples.length > 0)
        {
            for(int x = 0; x < length; x++)
            {
                samples[x] = mFileSamples[mPosition];
                mPosition = (mPosition + 1) % mFileSamples.length;
            }

            return samples;
        }

        for(int x = 0; x < length; x++)
        {
            double frequency = mPosition < WARBLE_SAMPLES ? HIGH_TONE : LOW_TONE;
            mPhase += 2.0 * Math.PI * frequency / SAMPLE_RATE;

            if(mPhase > 2.0 * Math.PI)
            {
                mPhase -= 2.0 * Math.PI;
            }

            float gain = AMPLITUDE;

            if(mRampPosition < RAMP_SAMPLES)
            {
                gain *= (float)mRampPosition++ / RAMP_SAMPLES;
            }

            samples[x] = gain * (float)Math.sin(mPhase);
            mPosition = (mPosition + 1) % (2 * WARBLE_SAMPLES);
        }

        return samples;
    }

    /**
     * Loads the alert file as 8 kHz mono, reloading it when the file changes.
     * @return samples or null when there's no usable file
     */
    private static synchronized float[] loadAlertFile(String alertSound)
    {
        String override = System.getProperty(ALERT_FILE_PROPERTY);
        String saved = Setting.APPLICATION_STATION_ALERT_SOUND.get("");
        File file;

        if(override != null)
        {
            file = new File(override);
        }
        else if(alertSound != null && !alertSound.isBlank())
        {
            file = new File(alertSound);
        }
        else
        {
            file = saved != null && !saved.isBlank() ? new File(saved) : ALERT_FILE.toFile();
        }

        if(!file.isFile())
        {
            sSounds.remove(file.toPath());
            return null;
        }

        Path path = file.toPath();
        CachedSound cached = sSounds.get(path);

        if(cached != null && file.lastModified() == cached.modified)
        {
            return cached.samples;
        }

        float[] loaded = null;

        try(AudioInputStream source = AudioSystem.getAudioInputStream(file))
        {
            AudioFormat sourceFormat = source.getFormat();
            AudioFormat pcm = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, sourceFormat.getSampleRate(), 16,
                sourceFormat.getChannels(), sourceFormat.getChannels() * 2, sourceFormat.getSampleRate(), false);

            try(AudioInputStream converted = AudioSystem.getAudioInputStream(pcm, source))
            {
                byte[] bytes = converted.readAllBytes();
                int channels = pcm.getChannels();
                int frames = bytes.length / (2 * channels);
                ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
                float[] mono = new float[frames];

                for(int frame = 0; frame < frames; frame++)
                {
                    float sum = 0;

                    for(int channel = 0; channel < channels; channel++)
                    {
                        sum += buffer.getShort() / 32768.0f;
                    }

                    mono[frame] = sum / channels;
                }

                loaded = resample(mono, pcm.getSampleRate());
                mLog.info("Loaded station alert sound [" + file + "] - " + loaded.length + " samples");
            }
        }
        catch(Exception e)
        {
            mLog.error("Unable to load station alert sound [" + file + "] - using the built-in alert", e);
        }

        sSounds.put(path, new CachedSound(file.lastModified(), loaded));
        return loaded;
    }

    private record CachedSound(long modified, float[] samples) {}

    private static float[] resample(float[] samples, double sampleRate)
    {
        if(Math.abs(sampleRate - SAMPLE_RATE) < 1)
        {
            return samples;
        }

        //Box filter ahead of the linear interpolation to limit aliasing from higher sample rates
        int span = Math.max(1, (int)Math.round(sampleRate / SAMPLE_RATE));
        float[] smoothed = new float[samples.length];
        double sum = 0;

        for(int x = 0; x < samples.length; x++)
        {
            sum += samples[x];

            if(x >= span)
            {
                sum -= samples[x - span];
            }

            smoothed[x] = (float)(sum / Math.min(span, x + 1));
        }

        int length = (int)(samples.length * SAMPLE_RATE / sampleRate);
        float[] resampled = new float[length];
        double step = sampleRate / SAMPLE_RATE;

        for(int x = 0; x < length; x++)
        {
            double position = x * step;
            int index = (int)position;
            double fraction = position - index;
            float a = smoothed[Math.min(index, smoothed.length - 1)];
            float b = smoothed[Math.min(index + 1, smoothed.length - 1)];
            resampled[x] = (float)(a + (b - a) * fraction);
        }

        return resampled;
    }
}
