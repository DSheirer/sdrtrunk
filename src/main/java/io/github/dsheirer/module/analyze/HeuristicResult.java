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

/**
 * Result of a signal heuristic, e.g. whether the signal is bauded, at a point in the analysis.
 * @param heuristic measured
 * @param score from 0 to 1 of how likely the signal has the characteristic, or NaN for a measurement that has no
 * likelihood (e.g. the frequency error), which shows only its value
 * @param value describing the measurement, or null
 */
public record HeuristicResult(Heuristic heuristic, double score, String value)
{
    /**
     * Indicates if the result is a measurement without a score
     */
    public boolean isMeasurement()
    {
        return Double.isNaN(score);
    }

    /**
     * Display groups of the heuristics
     */
    public enum Group
    {
        SIGNAL("Signal"),
        TRANSMISSION("Transmission");

        private final String mLabel;

        Group(String label)
        {
            mLabel = label;
        }

        public String getLabel()
        {
            return mLabel;
        }
    }

    /**
     * Signal characteristics that the analyzer measures, in display order
     */
    public enum Heuristic
    {
        SIGNAL("Signal Present", Group.SIGNAL),
        VOICE("Modulated Voice", Group.SIGNAL),
        INVERTED_VOICE("Inverted Voice", Group.SIGNAL),
        BAUDED("Bauded", Group.SIGNAL),
        FSK("FSK", Group.SIGNAL),
        PSK("PSK", Group.SIGNAL),
        CARRIER("Unmodulated Carrier", Group.SIGNAL),
        WIDEBAND("Wideband or Noise-like", Group.SIGNAL),
        FINGERPRINT("Fingerprint", Group.SIGNAL),
        CONTINUOUS("Continuous", Group.TRANSMISSION),
        TDMA("TDMA Bursts", Group.TRANSMISSION),
        SIMULCAST("Simulcast or Multipath", Group.TRANSMISSION),
        FREQUENCY_ERROR("Frequency Error", Group.TRANSMISSION);

        private final String mLabel;
        private final Group mGroup;

        Heuristic(String label, Group group)
        {
            mLabel = label;
            mGroup = group;
        }

        /**
         * Display label
         */
        public String getLabel()
        {
            return mLabel;
        }

        /**
         * Display group
         */
        public Group getGroup()
        {
            return mGroup;
        }
    }
}
