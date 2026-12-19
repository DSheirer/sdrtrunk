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
package io.github.dsheirer.gui.symbol;

/**
 * Modulation measurements over a window of symbols, for the modulation analysis display.
 *
 * The deviation at each symbol instant is modeled as the frequency error plus the symbol level (+/-1, +/-3) times a
 * third of the symbol deviation, fitted by least squares:
 *
 * - Frequency error: the carrier offset, in Hertz.
 * - Symbol deviation: the deviation of the outer (+/-3) symbols, in Hertz, to compare with the protocol's nominal
 * deviation (ie 1800 Hz for P25 Phase 1).
 * - Modulation fidelity: the RMS difference between each symbol's deviation and the fitted deviation for its level,
 * as a percentage of the symbol deviation.
 *
 * Magnitude error is the RMS variation of the signal magnitude at the symbol instants, relative to the mean, as a
 * percentage: zero for a steady constant envelope signal.
 *
 * EVM (error vector magnitude) applies to the derotated complex samples of differential phase modulation: the RMS
 * distance from the nearest of the eight positions, relative to the RMS magnitude, as a percentage.
 */
public class ModulationMeasurement
{
    private static final int MIN_SYMBOLS = 20;
    private static final double QUARTER_PI = Math.PI / 4.0;

    /**
     * Measurement result.  Values are NaN when there aren't enough symbols.
     * @param frequencyError in Hertz
     * @param symbolDeviation of the outer symbols, in Hertz
     * @param fidelity modulation fidelity, percent
     * @param count of symbols measured
     */
    public record Result(double frequencyError, double symbolDeviation, double fidelity, int count)
    {
    }

    /**
     * Measures the frequency error, symbol deviation and modulation fidelity.
     * @param deviation at each symbol instant, in Hertz.  NaN values are skipped.
     * @param level of each symbol: -3, -1, 1 or 3.
     * @param count of values to use, from the start of the arrays.
     */
    public static Result measure(float[] deviation, byte[] level, int count)
    {
        double sumLevel = 0.0;
        double sumDeviation = 0.0;
        int used = 0;

        for(int x = 0; x < count; x++)
        {
            if(Float.isFinite(deviation[x]))
            {
                sumLevel += level[x];
                sumDeviation += deviation[x];
                used++;
            }
        }

        if(used < MIN_SYMBOLS)
        {
            return new Result(Double.NaN, Double.NaN, Double.NaN, used);
        }

        double meanLevel = sumLevel / used;
        double meanDeviation = sumDeviation / used;
        double covariance = 0.0;
        double variance = 0.0;

        for(int x = 0; x < count; x++)
        {
            if(Float.isFinite(deviation[x]))
            {
                covariance += (level[x] - meanLevel) * (deviation[x] - meanDeviation);
                variance += (level[x] - meanLevel) * (level[x] - meanLevel);
            }
        }

        if(!(variance > 0.0))
        {
            return new Result(Double.NaN, Double.NaN, Double.NaN, used);
        }

        double slope = covariance / variance;
        double frequencyError = meanDeviation - slope * meanLevel;
        double sumSquares = 0.0;

        for(int x = 0; x < count; x++)
        {
            if(Float.isFinite(deviation[x]))
            {
                double residual = deviation[x] - frequencyError - slope * level[x];
                sumSquares += residual * residual;
            }
        }

        double symbolDeviation = 3.0 * slope;
        double fidelity = 100.0 * Math.sqrt(sumSquares / used) / Math.abs(symbolDeviation);
        return new Result(frequencyError, symbolDeviation, fidelity, used);
    }

    /**
     * Error vector magnitude of derotated complex samples.
     * @param i inphase values, NaN values are skipped
     * @param q quadrature values
     * @param count of values to use, from the start of the arrays.
     * @return EVM percent, or NaN when there aren't enough samples.
     */
    public static double evm(float[] i, float[] q, int count)
    {
        double sumSquares = 0.0;
        int used = 0;

        for(int x = 0; x < count; x++)
        {
            if(Float.isFinite(i[x]) && Float.isFinite(q[x]))
            {
                sumSquares += i[x] * i[x] + q[x] * q[x];
                used++;
            }
        }

        if(used < MIN_SYMBOLS || !(sumSquares > 0.0))
        {
            return Double.NaN;
        }

        double reference = Math.sqrt(sumSquares / used);
        double sumErrors = 0.0;

        for(int x = 0; x < count; x++)
        {
            if(Float.isFinite(i[x]) && Float.isFinite(q[x]))
            {
                double angle = Math.atan2(q[x], i[x]);
                double ideal = QUARTER_PI * Math.round(angle / QUARTER_PI);
                double errorI = i[x] / reference - Math.cos(ideal);
                double errorQ = q[x] / reference - Math.sin(ideal);
                sumErrors += errorI * errorI + errorQ * errorQ;
            }
        }

        return 100.0 * Math.sqrt(sumErrors / used);
    }

    /**
     * Magnitude error: the RMS difference of the signal magnitudes at the symbol instants from their mean, relative to
     * the mean, as a percentage.
     * @param magnitudes at the symbol instants, NaN values are skipped
     * @param count of values to use, from the start of the array.
     * @return magnitude error percent, or NaN when there aren't enough magnitudes.
     */
    public static double magnitudeError(float[] magnitudes, int count)
    {
        double sum = 0.0;
        int used = 0;

        for(int x = 0; x < count; x++)
        {
            if(Float.isFinite(magnitudes[x]))
            {
                sum += magnitudes[x];
                used++;
            }
        }

        if(used < MIN_SYMBOLS || !(sum > 0.0))
        {
            return Double.NaN;
        }

        double mean = sum / used;
        double sumSquares = 0.0;

        for(int x = 0; x < count; x++)
        {
            if(Float.isFinite(magnitudes[x]))
            {
                double error = magnitudes[x] / mean - 1.0;
                sumSquares += error * error;
            }
        }

        return 100.0 * Math.sqrt(sumSquares / used);
    }

    /**
     * Symbol level (-3, -1, 1 or 3) of a decided symbol (phase change in radians).
     */
    public static byte level(float symbol)
    {
        byte magnitude = (byte)(Math.abs(symbol) < Math.PI / 2.0 ? 1 : 3);
        return (byte)(symbol < 0 ? -magnitude : magnitude);
    }
}
