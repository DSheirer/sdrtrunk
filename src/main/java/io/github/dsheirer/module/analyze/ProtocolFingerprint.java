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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Physical layer fingerprints of digital protocols, and matching of a signal's measured baud rate, modulation, symbol
 * levels, deviation and TDMA bursts against them.  A match names the protocols that the signal is consistent with
 * even when no decoder decodes it: encrypted or inbound traffic, a protocol that sdrtrunk doesn't decode (e.g.
 * ProVoice, D-STAR or AIS), or a signal too weak to decode.
 */
public class ProtocolFingerprint
{
    /**
     * Modulation of a fingerprint
     */
    public enum Modulation
    {
        DBPSK("DBPSK", 2, false),
        D8PSK("D8PSK", 8, false),
        DQPSK("\u03C0/4 DQPSK", 4, false),
        FSK2("2-FSK", 2, true),
        FSK4("4-FSK", 4, true);

        private final String mLabel;
        private final int mOrder;
        private final boolean mFrequency;

        Modulation(String label, int order, boolean frequency)
        {
            mLabel = label;
            mOrder = order;
            mFrequency = frequency;
        }

        public String getLabel()
        {
            return mLabel;
        }

        /**
         * Symbol levels or phase changes
         */
        public int getOrder()
        {
            return mOrder;
        }

        /**
         * Indicates if it's a frequency (FSK) modulation
         */
        public boolean isFrequency()
        {
            return mFrequency;
        }
    }

    /**
     * Fingerprint of a protocol's physical layer
     * @param name of the protocol, or protocols that share the fingerprint
     * @param baudRate symbols per second
     * @param modulation of the symbols
     * @param deviation of the outermost FSK level in Hertz, or 0 for PSK
     * @param tdmaPeriod in seconds between a radio's bursts when it transmits TDMA bursts, or 0
     */
    public record Fingerprint(String name, double baudRate, Modulation modulation, double deviation,
                              double tdmaPeriod)
    {
    }

    /**
     * Fingerprints.  FSK deviations are of the outermost level as measured at the symbol centers, which the shaping
     * filter moves from the nominal deviation: about 81% of nominal for NXDN's root raised cosine filter, about 108%
     * for P25 C4FM.  Values marked measured are from recordings; the others are nominal values scaled for the filter.
     */
    public static final List<Fingerprint> FINGERPRINTS = List.of(
        new Fingerprint("AIS", 9600, Modulation.FSK2, 2200, 0),
        new Fingerprint("D-STAR", 4800, Modulation.FSK2, 1150, 0),
        new Fingerprint("DGPS", 9600, Modulation.FSK2, 3000, 0), //measured
        new Fingerprint(Fsk4BurstCandidate.NAME, 9600, Modulation.FSK4, 4800, 0), //measured
        new Fingerprint("DMR", 4800, Modulation.FSK4, 1900, 0.060), //measured
        new Fingerprint("dPMR", 2400, Modulation.FSK4, 930, 0), //measured
        new Fingerprint("EDACS / ProVoice", 9600, Modulation.FSK2, 1880, 0), //measured
        new Fingerprint("FLEX 1600", 1600, Modulation.FSK2, 4800, 0),
        new Fingerprint("FLEX 3200", 1600, Modulation.FSK4, 4800, 0),
        new Fingerprint("FLEX 3200 / 6400", 3200, Modulation.FSK4, 4800, 0),
        new Fingerprint("FLEX 3200 (2-level)", 3200, Modulation.FSK2, 4800, 0),
        new Fingerprint("M17", 4800, Modulation.FSK4, 2630, 0), //from a synthetic signal
        new Fingerprint("Motorola Type II", 3600, Modulation.FSK2, 3450, 0), //measured
        new Fingerprint("NXDN48", 2400, Modulation.FSK4, 850, 0), //measured
        new Fingerprint("NXDN96", 4800, Modulation.FSK4, 1935, 0), //measured
        new Fingerprint("P25 Phase 1 C4FM", 4800, Modulation.FSK4, 1950, 0), //measured
        new Fingerprint("P25 Phase 1 LSM / CQPSK", 4800, Modulation.DQPSK, 0, 0), //measured
        new Fingerprint("P25 Phase 2 (inbound H-CPM)", 6000, Modulation.FSK4, 2250, 0.060),
        new Fingerprint("P25 Phase 2 (outbound H-DQPSK)", 6000, Modulation.DQPSK, 0, 0), //measured
        new Fingerprint("POCSAG 1200", 1200, Modulation.FSK2, 4500, 0),
        new Fingerprint("POCSAG 2400", 2400, Modulation.FSK2, 4500, 0),
        new Fingerprint("TETRA", 18000, Modulation.DQPSK, 0, 0.0567), //measured
        new Fingerprint("Tetrapol", 8000, Modulation.FSK2, 1550, 0), //measured
        new Fingerprint("VDL Mode 2", 10500, Modulation.D8PSK, 0, 0),
        new Fingerprint("YSF", 4800, Modulation.FSK4, 2900, 0) //measured
    );

    /**
     * Measurements of the signal for matching
     * @param baudRate measured, or 0 when not bauded
     * @param bauded score of the bauded heuristic
     * @param fsk score of the FSK heuristic
     * @param psk score of the PSK heuristic
     * @param pskOrder phase changes measured for PSK: 2, 4 or 8, or 0
     * @param levels FSK levels measured, or 0
     * @param deviation of the outermost FSK level in Hertz, or 0
     * @param burstPeriod of TDMA bursts in seconds, or 0 when none were measured
     */
    public record Measurements(double baudRate, double bauded, double fsk, double psk, int pskOrder, int levels,
                               double deviation, double burstPeriod)
    {
    }

    /**
     * A fingerprint that matches the signal, with the score of the match
     */
    public record Match(Fingerprint fingerprint, double score)
    {
    }

    private ProtocolFingerprint()
    {
    }

    /**
     * Fingerprints that match the measurements, best first: those that score at least 0.3 and at least half of the
     * best match's score
     */
    public static List<Match> match(Measurements measurements)
    {
        List<Match> matches = new ArrayList<>();

        if(measurements.baudRate() <= 0 || measurements.bauded() <= 0)
        {
            return matches;
        }

        for(Fingerprint fingerprint: FINGERPRINTS)
        {
            double score = score(fingerprint, measurements);

            if(score > 0)
            {
                matches.add(new Match(fingerprint, score));
            }
        }

        matches.sort(Comparator.comparingDouble(Match::score).reversed());
        double best = matches.isEmpty() ? 0.0 : matches.get(0).score();
        matches.removeIf(match -> match.score() < 0.3 || match.score() < best * 0.5);
        return matches;
    }

    /**
     * Score of a fingerprint for the measurements, 0 to 1
     */
    static double score(Fingerprint fingerprint, Measurements measurements)
    {
        //The baud rate must match
        if(Math.abs(measurements.baudRate() - fingerprint.baudRate()) > fingerprint.baudRate() * 0.02)
        {
            return 0.0;
        }

        Modulation modulation = fingerprint.modulation();
        double score = measurements.bauded();

        if(modulation.isFrequency())
        {
            //FSK, with less weight when the PSK measure is also high: C4FM and pi/4 DQPSK share their phase changes
            score *= Math.max(measurements.fsk(), 0.25) * (1.0 - 0.5 * measurements.psk());

            if(measurements.levels() > 0)
            {
                score *= measurements.levels() == modulation.getOrder() ? 1.0 : 0.6;
            }

            if(measurements.deviation() > 0 && fingerprint.deviation() > 0)
            {
                double error = Math.abs(Math.log(measurements.deviation() / fingerprint.deviation()));
                score *= 1.0 - ramp(error, 0.12, 0.4);
            }
            else
            {
                score *= 0.7;
            }
        }
        else
        {
            score *= Math.max(measurements.psk(), 0.25) * (1.0 - 0.5 * measurements.fsk());

            if(measurements.pskOrder() > 0)
            {
                score *= measurements.pskOrder() == modulation.getOrder() ? 1.0 : 0.4;
            }
        }

        //TDMA bursts at another period don't fit.  Bursts aren't required: a repeater's outbound is continuous.
        if(measurements.burstPeriod() > 0)
        {
            if(fingerprint.tdmaPeriod() > 0)
            {
                score *= Math.abs(measurements.burstPeriod() - fingerprint.tdmaPeriod()) <=
                    fingerprint.tdmaPeriod() * 0.05 ? 1.0 : 0.5;
            }
            else
            {
                score *= 0.4;
            }
        }

        return score;
    }

    private static double ramp(double value, double low, double high)
    {
        return Math.max(0.0, Math.min(1.0, (value - low) / (high - low)));
    }
}
