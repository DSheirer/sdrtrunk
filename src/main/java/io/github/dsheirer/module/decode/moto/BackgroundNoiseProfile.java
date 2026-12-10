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

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The background sound of one Motorola Type II site's analog voice channels, learned from the endings of calls where
 * the transmitter is still up and nobody is talking.  Shared by every voice channel of the site and used by
 * BackgroundNoiseReducer.
 *
 * The background differs from site to site, so each site has its own profile.  It is learned again each time the
 * application starts.
 */
public class BackgroundNoiseProfile
{
    private static final Logger LOGGER = LoggerFactory.getLogger(BackgroundNoiseProfile.class);
    /** Endings that have to be learned before the profile is used */
    public static final int MINIMUM_ENDINGS = 2;
    /** An ending this far from the learned level is not the background (static, or a voice that ran to the end) */
    public static final double MAXIMUM_LEVEL_DIFFERENCE_DB = 6.0;
    /** This many refused endings in a row mean the background itself has changed: start again from the latest */
    public static final int REFUSALS_BEFORE_RESTART = 5;
    private static final float NEW_ENDING_WEIGHT = 0.3f;
    private static final Map<String,BackgroundNoiseProfile> PROFILES = new ConcurrentHashMap<>();

    private final String mName;
    private volatile float[] mPower;
    private float[] mCandidate;
    private int mEndings;
    private int mRefusals;

    /**
     * Constructs an instance
     * @param name of the site, for logging
     */
    public BackgroundNoiseProfile(String name)
    {
        mName = name;
    }

    /**
     * Profile shared by the voice channels of a site.
     * @param site key, the same for every voice channel of the site
     */
    public static BackgroundNoiseProfile forSite(String site)
    {
        return PROFILES.computeIfAbsent(site, BackgroundNoiseProfile::new);
    }

    /**
     * Learned background power per frequency bin, or null until enough endings have been learned.  The array is
     * never modified after it is returned.
     */
    public float[] getPower()
    {
        return mPower;
    }

    /**
     * @return count of endings learned
     */
    public synchronized int getEndings()
    {
        return mEndings;
    }

    /**
     * Offers the average power spectrum of a call's voice-free ending.
     * @param ending power per frequency bin
     * @return true if it was learned
     */
    public synchronized boolean learn(float[] ending)
    {
        double endingTotal = 0.0;

        for(float value: ending)
        {
            endingTotal += value;
        }

        if(!(endingTotal > 0.0) || Double.isInfinite(endingTotal))
        {
            return false;
        }

        float[] current = mCandidate;

        if(current != null && current.length == ending.length)
        {
            double currentTotal = 0.0;

            for(float value: current)
            {
                currentTotal += value;
            }

            double difference = 10.0 * Math.log10(endingTotal / currentTotal);

            if(Math.abs(difference) > MAXIMUM_LEVEL_DIFFERENCE_DB)
            {
                mRefusals++;

                if(mRefusals < REFUSALS_BEFORE_RESTART)
                {
                    LOGGER.debug("Background noise [{}] ending not learned - {} dB from the learned level",
                        mName, String.format("%+.1f", difference));
                    return false;
                }

                LOGGER.debug("Background noise [{}] - {} endings in a row were far from the learned level, " +
                    "learning again from the latest", mName, mRefusals);
                current = null;
                mEndings = 0;
                mPower = null;
            }
        }
        else
        {
            current = null;
        }

        float[] updated = new float[ending.length];

        for(int x = 0; x < ending.length; x++)
        {
            updated[x] = current == null ? ending[x] :
                (1.0f - NEW_ENDING_WEIGHT) * current[x] + NEW_ENDING_WEIGHT * ending[x];
        }

        mCandidate = updated;
        mRefusals = 0;
        mEndings++;

        if(mEndings >= MINIMUM_ENDINGS)
        {
            mPower = updated;
        }

        LOGGER.debug("Background noise [{}] learned ending {}{}", mName, mEndings,
            mEndings < MINIMUM_ENDINGS ? " - not in use yet" : "");
        return true;
    }
}
