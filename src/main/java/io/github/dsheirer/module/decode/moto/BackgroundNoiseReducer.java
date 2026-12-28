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

package io.github.dsheirer.module.decode.moto;

import io.github.dsheirer.audio.AbstractAudioFilter;
import java.util.Arrays;
import java.util.function.LongSupplier;
import org.jtransforms.fft.FloatFFT_1D;

/**
 * Reduces the steady background sound of a Motorola Type II analog voice channel (the low-speed data that reaches
 * into the voice band, transmitter hum and hiss) using the site's BackgroundNoiseProfile, and teaches that profile
 * from the voice-free ending of each transmission.
 *
 * The 8 kHz audio is processed in 64 ms frames a quarter apart.  Each frequency is turned down by as much as it
 * resembles the learned background, up to the limit, and left alone where the voice is stronger than the background.
 * Until the profile has learned enough endings the audio passes through unchanged.  The audio is delayed by 64 ms
 * either way.
 *
 * A transmission with nobody talking matches the background and is turned down whole.
 */
public class BackgroundNoiseReducer extends AbstractAudioFilter
{
    public static final int SAMPLE_RATE = 8000;
    public static final int FRAME_LENGTH = 512;
    public static final int HOP_LENGTH = 128;
    public static final int BIN_COUNT = FRAME_LENGTH / 2 + 1;
    /** Delay through the filter in samples */
    public static final int DELAY = FRAME_LENGTH - 1;
    /** Shortest voice-free ending that is learned */
    public static final double MINIMUM_ENDING_SECONDS = 0.5;
    private static final int MINIMUM_ENDING_FRAMES = (int)Math.ceil(MINIMUM_ENDING_SECONDS * SAMPLE_RATE / HOP_LENGTH);
    private static final int ENDING_FRAMES_KEPT = (int)(2.5 * SAMPLE_RATE / HOP_LENGTH);
    private static final int MINIMUM_LIVE_FRAMES = 20;
    private static final int MAXIMUM_FRAMES = 5 * 60 * SAMPLE_RATE / HOP_LENGTH;
    private static final long TRANSMISSION_GAP_NANOSECONDS = 500_000_000L;
    private static final float OVERSUBTRACTION = 2.0f;
    private static final float SMOOTHING = 0.96f;
    private static final float SYNTHESIS_SCALE = 1.0f / 1.5f; //Sum of the squared Hann window at a quarter hop
    private static final double SILENT_RATIO = 1.0e-6;
    private static final int VOICE_BIN_START = 600 * FRAME_LENGTH / SAMPLE_RATE + 1;
    private static final int VOICE_BIN_END = 3000 * FRAME_LENGTH / SAMPLE_RATE;
    private static final float[] WINDOW = new float[FRAME_LENGTH];

    static
    {
        for(int x = 0; x < FRAME_LENGTH; x++)
        {
            WINDOW[x] = (float)(0.5 - 0.5 * Math.cos(2.0 * Math.PI * x / FRAME_LENGTH));
        }
    }

    private final BackgroundNoiseProfile mProfile;
    private final float mGainFloor;
    private final LongSupplier mClock;
    private final FloatFFT_1D mFFT = new FloatFFT_1D(FRAME_LENGTH);
    private final float[] mHistory = new float[FRAME_LENGTH];
    private final float[] mOverlap = new float[FRAME_LENGTH];
    private final float[] mFrame = new float[FRAME_LENGTH];
    private final float[] mPower = new float[BIN_COUNT];
    private final float[] mPrevious = new float[BIN_COUNT];
    private final float[] mPending = new float[HOP_LENGTH];
    private int mPendingCount;
    private float[] mOutputQueue = new float[4096];
    private int mOutputStart;
    private int mOutputCount;
    private float[] mActiveProfile;
    private long mLastBuffer;
    private boolean mStarted;

    //Kept for learning from the ending of the transmission
    private final float[][] mRecentPower = new float[ENDING_FRAMES_KEPT][BIN_COUNT];
    private float[] mVoiceEnergy = new float[1024];
    private float[] mTotalEnergy = new float[1024];
    private int mFrameCount;

    /**
     * Constructs an instance
     * @param profile of the site, shared by its voice channels
     * @param limit the most that the background is turned down, in dB (18 is strong, 9 is gentle)
     */
    public BackgroundNoiseReducer(BackgroundNoiseProfile profile, double limit)
    {
        this(profile, limit, System::nanoTime);
    }

    /**
     * Constructs an instance
     * @param profile of the site, shared by its voice channels
     * @param limit the most that the background is turned down, in dB
     * @param clock in nanoseconds, used to recognise the gap between two transmissions
     */
    BackgroundNoiseReducer(BackgroundNoiseProfile profile, double limit, LongSupplier clock)
    {
        mProfile = profile;
        mGainFloor = (float)Math.pow(10.0, -Math.max(0.0, limit) / 20.0);
        mClock = clock;
        mOutputCount = HOP_LENGTH - 1; //Primed so that every buffer returns as many samples as it was given
    }

    /**
     * Processes a buffer of 8 kHz audio.
     * @return a new buffer of the same length, delayed by DELAY samples
     */
    @Override
    public synchronized float[] filter(float[] samples)
    {
        long now = mClock.getAsLong();

        if(mStarted && now - mLastBuffer > TRANSMISSION_GAP_NANOSECONDS)
        {
            transmissionEnded();
        }

        mLastBuffer = now;

        if(!mStarted)
        {
            mStarted = true;
            mActiveProfile = mProfile.getPower();
        }

        for(float sample: samples)
        {
            mPending[mPendingCount++] = sample;

            if(mPendingCount == HOP_LENGTH)
            {
                processHop();
                mPendingCount = 0;
            }
        }

        float[] output = new float[samples.length];

        for(int x = 0; x < output.length; x++)
        {
            output[x] = mOutputQueue[mOutputStart];
            mOutputStart = (mOutputStart + 1) % mOutputQueue.length;
        }

        mOutputCount -= output.length;
        return output;
    }

    /**
     * Call when a transmission ends or the voice channel stops: learns from the ending of the transmission.
     */
    public synchronized void transmissionEnded()
    {
        learnFromEnding();
        mFrameCount = 0;
        Arrays.fill(mPrevious, 0.0f);
        mActiveProfile = mProfile.getPower();
    }

    /**
     * Takes the next HOP_LENGTH samples from mPending and queues HOP_LENGTH finished samples.
     */
    private void processHop()
    {
        System.arraycopy(mHistory, HOP_LENGTH, mHistory, 0, FRAME_LENGTH - HOP_LENGTH);
        System.arraycopy(mPending, 0, mHistory, FRAME_LENGTH - HOP_LENGTH, HOP_LENGTH);

        for(int x = 0; x < FRAME_LENGTH; x++)
        {
            mFrame[x] = mHistory[x] * WINDOW[x];
        }

        mFFT.realForward(mFrame);

        float voice = 0.0f;
        float total = 0.0f;

        for(int bin = 0; bin < BIN_COUNT; bin++)
        {
            float power;

            if(bin == 0)
            {
                power = mFrame[0] * mFrame[0];
            }
            else if(bin == BIN_COUNT - 1)
            {
                power = mFrame[1] * mFrame[1];
            }
            else
            {
                power = mFrame[2 * bin] * mFrame[2 * bin] + mFrame[2 * bin + 1] * mFrame[2 * bin + 1];
            }

            mPower[bin] = power;
            total += power;

            if(bin >= VOICE_BIN_START && bin < VOICE_BIN_END)
            {
                voice += power;
            }
        }

        remember(voice, total);
        float[] profile = mActiveProfile;

        if(profile != null && profile.length == BIN_COUNT)
        {
            for(int bin = 0; bin < BIN_COUNT; bin++)
            {
                float posterior = mPower[bin] / (OVERSUBTRACTION * profile[bin] + 1.0e-20f);
                float prior = SMOOTHING * mPrevious[bin] + (1.0f - SMOOTHING) * Math.max(posterior - 1.0f, 0.0f);
                float gain = Math.max(prior / (1.0f + prior), mGainFloor);
                mPrevious[bin] = gain * gain * posterior;

                if(bin == 0)
                {
                    mFrame[0] *= gain;
                }
                else if(bin == BIN_COUNT - 1)
                {
                    mFrame[1] *= gain;
                }
                else
                {
                    mFrame[2 * bin] *= gain;
                    mFrame[2 * bin + 1] *= gain;
                }
            }
        }

        mFFT.realInverse(mFrame, true);

        for(int x = 0; x < FRAME_LENGTH; x++)
        {
            mOverlap[x] += mFrame[x] * WINDOW[x] * SYNTHESIS_SCALE;
        }

        if(mOutputCount + HOP_LENGTH > mOutputQueue.length)
        {
            float[] larger = new float[mOutputQueue.length * 2];

            for(int x = 0; x < mOutputCount; x++)
            {
                larger[x] = mOutputQueue[(mOutputStart + x) % mOutputQueue.length];
            }

            mOutputQueue = larger;
            mOutputStart = 0;
        }

        for(int x = 0; x < HOP_LENGTH; x++)
        {
            mOutputQueue[(mOutputStart + mOutputCount + x) % mOutputQueue.length] = mOverlap[x];
        }

        mOutputCount += HOP_LENGTH;
        System.arraycopy(mOverlap, HOP_LENGTH, mOverlap, 0, FRAME_LENGTH - HOP_LENGTH);
        Arrays.fill(mOverlap, FRAME_LENGTH - HOP_LENGTH, FRAME_LENGTH, 0.0f);
    }

    /**
     * Keeps the frame's energies, and its spectrum among the most recent, for learning at the end.
     */
    private void remember(float voice, float total)
    {
        if(mFrameCount >= MAXIMUM_FRAMES)
        {
            return; //A transmission this long is not learned from
        }

        if(mFrameCount == mVoiceEnergy.length)
        {
            mVoiceEnergy = Arrays.copyOf(mVoiceEnergy, mVoiceEnergy.length * 2);
            mTotalEnergy = Arrays.copyOf(mTotalEnergy, mTotalEnergy.length * 2);
        }

        mVoiceEnergy[mFrameCount] = voice;
        mTotalEnergy[mFrameCount] = total;
        System.arraycopy(mPower, 0, mRecentPower[mFrameCount % ENDING_FRAMES_KEPT], 0, BIN_COUNT);
        mFrameCount++;
    }

    /**
     * Finds the voice-free ending of the transmission and offers it to the profile: the frames at the end whose
     * voice band energy stays within twice the quietest quarter's level.
     */
    private void learnFromEnding()
    {
        if(mFrameCount < MINIMUM_LIVE_FRAMES || mFrameCount >= MAXIMUM_FRAMES)
        {
            return;
        }

        float loudest = 0.0f;

        for(int x = 0; x < mFrameCount; x++)
        {
            loudest = Math.max(loudest, mTotalEnergy[x]);
        }

        double silent = loudest * SILENT_RATIO;
        float[] live = new float[mFrameCount];
        int liveCount = 0;
        int end = -1;

        for(int x = 0; x < mFrameCount; x++)
        {
            if(mTotalEnergy[x] > silent)
            {
                live[liveCount++] = mVoiceEnergy[x];
                end = x;
            }
        }

        if(liveCount < MINIMUM_LIVE_FRAMES)
        {
            return;
        }

        Arrays.sort(live, 0, liveCount);
        double position = 0.25 * (liveCount - 1);
        int below = (int)Math.floor(position);
        int above = Math.min(below + 1, liveCount - 1);
        double threshold = 2.0 * (live[below] + (position - below) * (live[above] - live[below]));
        int start = end;

        while(start > 0 && mVoiceEnergy[start] <= threshold)
        {
            start--;
        }

        //The ending is frames start + 1 to end; only the most recent spectra are still held
        int first = Math.max(start + 1, mFrameCount - ENDING_FRAMES_KEPT);
        int count = end - first + 1;

        if(end - start < MINIMUM_ENDING_FRAMES || count < MINIMUM_ENDING_FRAMES)
        {
            return;
        }

        float[] ending = new float[BIN_COUNT];

        for(int frame = first; frame <= end; frame++)
        {
            float[] power = mRecentPower[frame % ENDING_FRAMES_KEPT];

            for(int bin = 0; bin < BIN_COUNT; bin++)
            {
                ending[bin] += power[bin] / count;
            }
        }

        mProfile.learn(ending);
    }
}
