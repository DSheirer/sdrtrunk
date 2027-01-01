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

package io.github.dsheirer.module.survey;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Finds the tuner's aliases among a survey's signals.  A strong signal just outside the tuned window folds back into the
 * other edge of the window, exactly one sample rate from where it is, and decodes there like a channel of its own.
 *
 * A signal is only taken for an alias when all of this is true: it was never heard away from a window's edge, the signal
 * it would be a copy of is listed, both have the same identity, and it's weaker.
 *
 * Not thread safe: use only from the survey thread.
 */
class SurveyAliases
{
    /**
     * Share of the sample rate, beyond each edge, from which the tuner's filter lets a signal fold back
     */
    static final double FOLD_SHARE = 0.10;
    /**
     * Most distance in Hertz between two measurements of a frequency
     */
    static final long TOLERANCE_HZ = 3000;
    /**
     * Least that an alias of a voice channel is weaker than its source.  The channels of a site have about the same
     * strength, so two of them one sample rate apart aren't taken for a signal and its alias.
     */
    static final double MINIMUM_LOSS_DB = 8.0;
    private static final long ROUND_HZ = 1000;
    //Frequencies heard at a window's edge, with the frequencies they would be aliases of
    private final TreeMap<Long,TreeSet<Long>> mSources = new TreeMap<>();
    //Frequencies heard where nothing folds to
    private final TreeSet<Long> mClean = new TreeSet<>();
    private final TreeSet<Long> mAliases = new TreeSet<>();

    /**
     * An alias among the entries
     */
    record Alias(SurveyEntry entry, SurveyEntry source)
    {
    }

    /**
     * Frequency of the signal that would fold to the frequency
     * @param frequency in Hertz
     * @param center frequency of the tuner
     * @param sampleRate of the tuner
     * @return frequency in Hertz, or 0 when the frequency isn't near enough to the edge
     */
    static long getSource(long frequency, long center, double sampleRate)
    {
        long offset = frequency - center;

        if(sampleRate <= 0 || Math.abs(offset) < sampleRate * (0.5 - FOLD_SHARE))
        {
            return 0;
        }

        return frequency - Math.round(Math.signum(offset) * sampleRate);
    }

    /**
     * Notes where in the window a signal was heard
     */
    void heard(long frequency, long center, double sampleRate)
    {
        long rounded = Math.round((double)frequency / ROUND_HZ) * ROUND_HZ;
        long source = getSource(frequency, center, sampleRate);

        if(source == 0)
        {
            mClean.add(rounded);
        }
        else
        {
            mSources.computeIfAbsent(rounded, key -> new TreeSet<>())
                .add(Math.round((double)source / ROUND_HZ) * ROUND_HZ);
        }
    }

    /**
     * Indicates if a signal heard in the window is an alias found before
     */
    boolean isAlias(long frequency, long center, double sampleRate)
    {
        return !mAliases.isEmpty() && getSource(frequency, center, sampleRate) != 0 && isNear(mAliases, frequency) &&
            !isNear(mClean, frequency);
    }

    /**
     * Finds the entries that are aliases of other entries, and remembers their frequencies
     */
    List<Alias> find(List<SurveyEntry> entries)
    {
        List<Alias> found = new ArrayList<>();

        for(SurveyEntry entry: entries)
        {
            if(!isIdentified(entry) || isNear(mClean, entry.getFrequency()))
            {
                continue;
            }

            SurveyEntry source = getSource(entry, entries);

            if(source != null)
            {
                mAliases.add(entry.getFrequency());
                found.add(new Alias(entry, source));
            }
        }

        return found;
    }

    private SurveyEntry getSource(SurveyEntry entry, List<SurveyEntry> entries)
    {
        for(TreeSet<Long> sources: mSources.subMap(entry.getFrequency() - TOLERANCE_HZ, true,
            entry.getFrequency() + TOLERANCE_HZ, true).values())
        {
            for(SurveyEntry other: entries)
            {
                if(isNear(sources, other.getFrequency()) && isCopy(entry, other))
                {
                    return other;
                }
            }
        }

        return null;
    }

    /**
     * Indicates if the entry is a weaker copy of the source, by what they decoded
     */
    static boolean isCopy(SurveyEntry entry, SurveyEntry source)
    {
        if(entry.getId() == source.getId() || !isIdentified(entry) || !isIdentified(source) ||
            !isSameIdentity(entry, source))
        {
            return false;
        }

        boolean control = isControl(entry);

        if(control != isControl(source))
        {
            return false;
        }

        double loss = source.getPeakSnrDb() - entry.getPeakSnrDb();
        //A site has one control channel at a time.  NaN is never greater.
        return control && isShared(entry, source, "Site") ? loss > 0 : loss >= MINIMUM_LOSS_DB;
    }

    /**
     * Indicates if both have the same network access code, or the same system and site, and no system details that differ.
     * The site alone may differ: P25 voice channels don't always tell their own.
     */
    private static boolean isSameIdentity(SurveyEntry a, SurveyEntry b)
    {
        if(!isSameFamily(a.getProtocol(), b.getProtocol()))
        {
            return false;
        }

        for(String key: List.of("WACN", "System", "NAC"))
        {
            String valueA = a.getDetails().get(key);
            String valueB = b.getDetails().get(key);

            if(valueA != null && valueB != null && !valueA.equals(valueB))
            {
                return false;
            }
        }

        return isShared(a, b, "NAC") || (isShared(a, b, "System") && isShared(a, b, "Site"));
    }

    private static boolean isSameFamily(String a, String b)
    {
        return a != null && b != null && (a.equals(b) || (a.startsWith("P25") && b.startsWith("P25")));
    }

    private static boolean isShared(SurveyEntry a, SurveyEntry b, String key)
    {
        Map<String,String> details = a.getDetails();
        return details.get(key) != null && details.get(key).equals(b.getDetails().get(key));
    }

    private static boolean isControl(SurveyEntry entry)
    {
        return "Control".equals(entry.getChannelType());
    }

    private static boolean isIdentified(SurveyEntry entry)
    {
        return entry.getStatus() == SurveyEntry.Status.IDENTIFIED || entry.getStatus() == SurveyEntry.Status.POSSIBLE;
    }

    private static boolean isNear(TreeSet<Long> frequencies, long frequency)
    {
        Long nearest = frequencies.ceiling(frequency - TOLERANCE_HZ);
        return nearest != null && nearest <= frequency + TOLERANCE_HZ;
    }
}
