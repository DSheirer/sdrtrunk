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

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;

/**
 * Sequential tone signaling candidates, from the pure tones in the FM audio:
 *
 * <ul>
 * <li>Two-tone paging (e.g. Motorola Quick Call II): a first tone of 0.35 - 1.6 seconds, then without a gap a second,
 * different tone of 0.7 - 10 seconds.</li>
 * <li>Selective calling (5-tone): five or more back to back tones of 25 - 130 ms each, every one a digit of the same
 * tone set: CCIR or EEA (the same tones; EEA's are shorter), ZVEI1 or EIA.  A repeat tone repeats the previous
 * digit.</li>
 * </ul>
 */
public class ToneSignalingCandidate extends ProtocolCandidate
{
    private static final DecimalFormat HZ_FORMAT = new DecimalFormat("0.0");

    /**
     * Kind of tone signaling
     */
    public enum Kind
    {
        SELCALL("Selective Call (5-Tone)"),
        TWO_TONE("Two-Tone Paging");

        private final String mLabel;

        Kind(String label)
        {
            mLabel = label;
        }

        public String getLabel()
        {
            return mLabel;
        }
    }

    /**
     * Selective call tone set: the tones of digits 0 - 9, then the repeat tone
     */
    private record ToneSet(String name, double[] tones, double maxToneSeconds)
    {
    }

    private static final double[] CCIR_TONES = {1981, 1124, 1197, 1275, 1358, 1446, 1540, 1640, 1747, 1860, 2110};
    private static final List<ToneSet> TONE_SETS = List.of(
        new ToneSet("EEA", CCIR_TONES, 0.06),
        new ToneSet("CCIR", CCIR_TONES, 0.13),
        new ToneSet("ZVEI1", new double[]{2400, 1060, 1160, 1270, 1400, 1530, 1670, 1830, 2000, 2200, 2600}, 0.13),
        new ToneSet("EIA", new double[]{600, 741, 882, 1023, 1164, 1305, 1446, 1587, 1728, 1869, 459}, 0.13));
    private static final double SELCALL_MIN_SECONDS = 0.025;
    private static final double SELCALL_MAX_SECONDS = 0.13;
    private static final double SELCALL_MAX_GAP_SECONDS = 0.03;
    private static final int SELCALL_MIN_TONES = 5;

    private final Kind mKind;
    private ToneTracker mTracker;
    private final List<ToneTracker.Segment> mRun = new ArrayList<>();
    private ToneTracker.Segment mPrevious;

    /**
     * Constructs an instance
     * @param kind of signaling
     * @param confidenceCount of detections for a 95% score
     */
    public ToneSignalingCandidate(Kind kind, double confidenceCount)
    {
        super(kind.getLabel(), CandidateGroup.SIGNALING, confidenceCount, null);
        mKind = kind;
    }

    @Override
    protected void startDecoder(double sampleRate)
    {
        mTracker = new ToneTracker(this::segment);
        mRun.clear();
        mPrevious = null;
    }

    @Override
    public void stop()
    {
        if(mTracker != null)
        {
            mTracker.flush();
            endRun();
            mTracker = null;
        }
    }

    @Override
    protected void processAudio(float[] audio)
    {
        if(mTracker != null)
        {
            mTracker.receive(audio);
        }
    }

    private void segment(ToneTracker.Segment segment)
    {
        if(mKind == Kind.TWO_TONE)
        {
            twoTone(segment);
        }
        else
        {
            selcall(segment);
        }
    }

    private void twoTone(ToneTracker.Segment segment)
    {
        ToneTracker.Segment first = mPrevious;
        mPrevious = segment;

        if(first != null && segment.gapBefore() <= 0.15 && first.seconds() >= 0.35 && first.seconds() <= 1.6 &&
            segment.seconds() >= 0.7 && segment.seconds() <= 10.0 &&
            Math.abs(first.frequency() - segment.frequency()) > first.frequency() * 0.02)
        {
            receiveEvidence("Tones", HZ_FORMAT.format(first.frequency()) + " / " +
                HZ_FORMAT.format(segment.frequency()) + " Hz");
            mPrevious = null;
        }
    }

    private void selcall(ToneTracker.Segment segment)
    {
        boolean selcallTone = segment.seconds() >= SELCALL_MIN_SECONDS && segment.seconds() <= SELCALL_MAX_SECONDS;

        if(selcallTone && (mRun.isEmpty() || segment.gapBefore() <= SELCALL_MAX_GAP_SECONDS))
        {
            mRun.add(segment);
            return;
        }

        endRun();

        if(selcallTone)
        {
            mRun.add(segment);
        }
    }

    /**
     * Decodes the run of short tones as a selective call
     */
    private void endRun()
    {
        if(mRun.size() >= SELCALL_MIN_TONES)
        {
            double longest = 0.0;

            for(ToneTracker.Segment segment: mRun)
            {
                longest = Math.max(longest, segment.seconds());
            }

            for(ToneSet set: TONE_SETS)
            {
                if(longest > set.maxToneSeconds())
                {
                    continue;
                }

                String digits = decode(set);

                if(digits != null)
                {
                    receiveEvidence("Call", set.name() + " " + digits);
                    break;
                }
            }
        }

        mRun.clear();
    }

    /**
     * Digits of the run in the tone set, or null when a tone isn't in the set
     */
    private String decode(ToneSet set)
    {
        StringBuilder digits = new StringBuilder();
        char previous = 0;

        for(ToneTracker.Segment segment: mRun)
        {
            int match = -1;

            for(int x = 0; x < set.tones().length; x++)
            {
                if(Math.abs(segment.frequency() - set.tones()[x]) <= set.tones()[x] * 0.018)
                {
                    match = x;
                    break;
                }
            }

            if(match < 0)
            {
                return null;
            }

            char digit = match == 10 ? previous : (char)('0' + match);

            if(digit == 0)
            {
                return null;
            }

            digits.append(digit);
            previous = digit;
        }

        return digits.toString();
    }
}
