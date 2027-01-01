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

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.opensky.OpenSkyDecoder;
import io.github.dsheirer.module.decode.opensky.OpenSkyMessage;
import io.github.dsheirer.module.decode.opensky.message.CallsignBroadcast;
import io.github.dsheirer.module.decode.opensky.message.Broadcast;
import io.github.dsheirer.module.decode.opensky.message.LinkMessage;
import io.github.dsheirer.module.decode.opensky.message.SiteBroadcast;
import io.github.dsheirer.module.decode.p25.hvd.HvdDemodulator;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.Arrays;

/**
 * Detects 9600 baud OpenSky downlinks using recurring 21-symbol markers and 64-symbol idle
 * windows from a Rockwall, TX recording (2025-03-26), not protocol sync words. The same idle structure
 * occurs in the Signal Identification Wiki OpenSky example. Other waveform variants may go undetected.
 * The differential sampler is shared with HVD, but neither its P25 sync nor its framer is used.
 *
 * The OpenSky decoder runs alongside the detector to report the system, site, location and callsign from the site's
 * own broadcasts.  Site messages are also evidence, since they're error corrected and the patterns are seldom sent on
 * some busy channels.  In scene of incident (SOI) mode, where a vehicle repeats for the radios around it, the decoder
 * reports the mode from the slot headers, which are also error corrected.
 */
public class OpenSkyCandidate extends ProtocolCandidate
{
    public static final String NAME = "OpenSky";
    /** Detail that is only reported for SOI mode */
    public static final String MODE = "Mode";
    public static final String SCENE_OF_INCIDENT = "SOI (Scene of Incident)";
    private static final int PHASES = HvdDemodulator.PHASES;
    private static final int SLOT = 280 * PHASES;
    private static final int MAX_SLOTS = 4;
    private static final int TOLERANCE = PHASES / 2;

    //Oldest symbol first. A positive deviation sets the sign bit and an outer level sets the magnitude bit.
    private record Pattern(long positive, long outer) {}

    private static final Pattern[] IDLE = {
        new Pattern(0x6E411213023B2B5CL, 0x9FC0AB3449D37EB9L),
        new Pattern(0x3A144746572E7E09L, 0x376A019EE3F9D413L),
        new Pattern(0xF72774756462B2C5L, 0x9FC0AB3449D37EB9L),
        new Pattern(0x5F8DDEDFCE48186FL, 0x376A019EE3F9D413L)
    };

    private final long[] mPositive = new long[PHASES];
    private final long[] mOuter = new long[PHASES];
    private HvdDemodulator mSampler;
    private long mPosition;
    private long mLastMarker;
    private int mMarkerCount;
    private boolean mInverted;
    private long mLastEvidence;
    private long mLastMatch;
    private int mLastPattern;
    private double mSampleRate;
    private OpenSkyDecoder mDecoder;
    private boolean mDecoderInverted;

    public OpenSkyCandidate()
    {
        super(NAME, CandidateGroup.PROTOCOL, 3, null);
    }

    @Override
    public boolean isBaseband()
    {
        return true;
    }

    @Override
    protected void startDecoder(double sampleRate)
    {
        stop();
        mSampleRate = sampleRate;
        mPosition = 0;
        mLastMarker = 0;
        mLastEvidence = 0;
        mMarkerCount = 0;
        mLastMatch = 0;
        mLastPattern = -1;
        Arrays.fill(mPositive, 0);
        Arrays.fill(mOuter, 0);
        mSampler = new HvdDemodulator(sampleRate, this::sample);
        startDecoder(false);
    }

    @Override
    protected void process(ComplexSamples samples)
    {
        mSampler.process(samples.i(), samples.q());

        if(mDecoder != null)
        {
            mDecoder.getComplexSamplesListener().receive(mDecoderInverted ? conjugate(samples) : samples);
        }
    }

    /** Restores the polarity of a signal with an inverted spectrum, which the decoder doesn't support. */
    private static ComplexSamples conjugate(ComplexSamples samples)
    {
        float[] q = samples.q().clone();

        for(int x = 0; x < q.length; x++)
        {
            q[x] = -q[x];
        }

        return new ComplexSamples(samples.i(), q, samples.timestamp());
    }

    /** Starts the decoder, or restarts it when the polarity changes. */
    private void startDecoder(boolean inverted)
    {
        if(mDecoder != null && mDecoderInverted == inverted)
        {
            return;
        }

        stop();

        //The decoder needs a higher sample rate than the detector
        if(mSampleRate > 2 * OpenSkyDecoder.getStopFrequency())
        {
            mDecoder = new OpenSkyDecoder();
            mDecoder.setMessageListener(this::decoded);
            mDecoder.setSampleRate(mSampleRate, false);
            mDecoder.start();
            mDecoderInverted = inverted;
        }
    }

    /** Counts the site messages, and collects the details from the site's own broadcasts. */
    private void decoded(IMessage message)
    {
        if(message instanceof OpenSkyMessage slot)
        {
            if(slot.getHeader().isSceneOfIncident())
            {
                receiveEvidence(MODE, SCENE_OF_INCIDENT);
                getDetails().add(ProtocolDetails.VENDOR, "Harris");
            }

            for(LinkMessage linkMessage: slot.getLinkMessages())
            {
                if(linkMessage instanceof Broadcast)
                {
                    receiveEvidence(ProtocolDetails.VENDOR, "Harris");
                }

                //Neighbor broadcasts have the same fields for other sites
                if(linkMessage instanceof SiteBroadcast site)
                {
                    getDetails().add("Site", (site.getSite() + " " + site.getSiteName()).trim());
                    getDetails().add(ProtocolDetails.SITE_LOCATION, site.getLocation());
                }
                else if(linkMessage instanceof CallsignBroadcast callsign)
                {
                    getDetails().add("Callsign", callsign.getCallsign());
                }
            }
        }
    }

    private void sample(double i, double q)
    {
        int phase = (int)(mPosition++ % PHASES);
        long positive = mPositive[phase] = (mPositive[phase] << 1) | (q > 0 ? 1 : 0);
        long outer = mOuter[phase] = (mOuter[phase] << 1) | (i < 0 ? 1 : 0);

        if(mPosition >= 21 * PHASES && mPosition - mLastMarker >= PHASES)
        {
            checkMarker(positive, outer);
        }

        //Count a match on adjacent sampling phases only once.
        if(mPosition < Long.SIZE * PHASES || mPosition - mLastMatch < PHASES)
        {
            return;
        }

        for(int x = 0; x < IDLE.length; x++)
        {
            Pattern pattern = IDLE[x];
            int errors = Long.bitCount(positive ^ pattern.positive());
            //Conjugated I/Q reverses the sign of all deviations, preserving the inner/outer decisions.
            if(Math.min(errors, Long.SIZE - errors) <= 8 && Long.bitCount(outer ^ pattern.outer()) <= 14)
            {
                int match = 2 * x + (errors > Long.SIZE / 2 ? 1 : 0);
                long elapsed = mPosition - mLastMatch;
                long slots = (elapsed + SLOT / 2) / SLOT;
                if(match == mLastPattern && slots >= 1 && slots <= MAX_SLOTS &&
                    Math.abs(elapsed - slots * SLOT) <= TOLERANCE)
                {
                    detected((match & 1) == 1);
                }
                mLastPattern = match;
                mLastMatch = mPosition;
                return;
            }
        }
    }

    /**
     * Short marker seen even when the idle sequence is absent. Ignore the variable sign of symbol six.
     * Require three aligned matches with consistent polarity since this window is shorter.
     */
    private void checkMarker(long positive, long outer)
    {
        int signs = Long.bitCount((positive ^ 0x1D358EL) & 0x1F7FFFL);
        int errors = Math.min(signs, 20 - signs);
        if(errors > 3)
        {
            return;
        }

        int first = errors + Long.bitCount((outer ^ 0x5CCF4L) & 0x1FFFFFL);
        int second = Long.bitCount((positive ^ 0x1D358FL) & 0x1F7FFFL);
        second = Math.min(second, 20 - second) + Long.bitCount((outer ^ 0x5CCB1L) & 0x1FFFFFL);
        if(Math.min(first, second) <= 2)
        {
            boolean inverted = signs > 10;
            long elapsed = mPosition - mLastMarker;
            long slots = (elapsed + SLOT / 2) / SLOT;
            mMarkerCount = inverted == mInverted && slots >= 1 && slots <= MAX_SLOTS &&
                Math.abs(elapsed - slots * SLOT) <= TOLERANCE ? mMarkerCount + 1 : 1;
            mLastMarker = mPosition;
            mInverted = inverted;
            if(mMarkerCount >= 3)
            {
                detected(inverted);
            }
        }
    }

    private void detected(boolean inverted)
    {
        //An idle window and a marker in the same slot provide a single observation.
        if(mPosition - mLastEvidence >= SLOT - TOLERANCE)
        {
            receiveEvidence("Waveform", "9600 baud 4FSK, repeating OpenSky pattern, 280-symbol slots");
            getDetails().add(ProtocolDetails.VENDOR, "Harris");
            mLastEvidence = mPosition;
            startDecoder(inverted);
        }
    }

    @Override
    public void stop()
    {
        if(mDecoder != null)
        {
            mDecoder.stop();
            mDecoder = null;
        }
    }
}
