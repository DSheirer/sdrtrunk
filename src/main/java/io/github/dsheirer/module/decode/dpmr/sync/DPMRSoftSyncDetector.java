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

package io.github.dsheirer.module.decode.dpmr.sync;

import io.github.dsheirer.dsp.c4fm.DibitSyncDetector;
import io.github.dsheirer.dsp.c4fm.ISoftC4FMSyncDetector;
import io.github.dsheirer.dsp.c4fm.ReferenceSyncWaveform;
import io.github.dsheirer.dsp.symbol.Dibit;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

/**
 * Soft symbol sync detector that correlates the most recent 12 soft symbols against each of the dPMR sync patterns and
 * reports the best score.  The detected pattern is available from getDetectedPattern() after each call to process().
 *
 * Scalar only: the 12 symbol patterns are too short for SIMD to pay off per symbol (see the P25 Phase 2 sync detector
 * findings), and the detector runs at 2400 symbols per second.
 */
public class DPMRSoftSyncDetector implements ISoftC4FMSyncDetector
{
    private static final int LENGTH = DPMRSyncPattern.DIBIT_LENGTH;
    private static final float[][] PATTERNS = new float[DPMRSyncPattern.VALUES.length][];
    private final Map<DPMRSyncPattern, DibitSyncDetector> mPatternDetectors = new EnumMap<>(DPMRSyncPattern.class);
    //Symbol buffer holds two copies of the symbols for wrap-free reads
    private final float[] mSymbols = new float[LENGTH * 2];
    private int mSymbolPointer = 0;
    private DPMRSyncPattern mDetectedPattern = DPMRSyncPattern.FS2;

    static
    {
        for(DPMRSyncPattern pattern : DPMRSyncPattern.VALUES)
        {
            PATTERNS[pattern.ordinal()] = pattern.getSymbols();
        }
    }

    /**
     * Constructs an instance
     */
    public DPMRSoftSyncDetector()
    {
        for(DPMRSyncPattern pattern : DPMRSyncPattern.VALUES)
        {
            mPatternDetectors.put(pattern, new DibitSyncDetector(pattern.getPattern(), LENGTH));
        }
    }

    /**
     * Sync pattern that produced the best score from the most recent call to process().
     */
    public DPMRSyncPattern getDetectedPattern()
    {
        return mDetectedPattern;
    }

    /**
     * Resets the symbol buffer
     */
    public void reset()
    {
        Arrays.fill(mSymbols, 0.0f);
        mSymbolPointer = 0;
    }

    @Override
    public float process(float softSymbol)
    {
        mSymbols[mSymbolPointer] = softSymbol;
        mSymbols[mSymbolPointer + LENGTH] = softSymbol;
        mSymbolPointer++;
        mSymbolPointer %= LENGTH;

        float best = -Float.MAX_VALUE;
        int bestIndex = 0;

        for(int p = 0; p < PATTERNS.length; p++)
        {
            float[] pattern = PATTERNS[p];
            float score = 0;

            for(int x = 0; x < LENGTH; x++)
            {
                score += pattern[x] * mSymbols[mSymbolPointer + x];
            }

            if(score > best)
            {
                best = score;
                bestIndex = p;
            }
        }

        mDetectedPattern = DPMRSyncPattern.VALUES[bestIndex];
        return best;
    }

    @Override
    public float[] getPatternSymbols()
    {
        return mDetectedPattern.getSymbols();
    }

    @Override
    public Dibit[] getPatternDibits()
    {
        return mDetectedPattern.getDibits();
    }

    @Override
    public float getPatternSymbolMean()
    {
        return mDetectedPattern.getSymbolMean();
    }

    @Override
    public int getDibitLength()
    {
        return LENGTH;
    }

    @Override
    public ReferenceSyncWaveform getReferenceWaveform(double samplesPerSymbol)
    {
        return mPatternDetectors.get(mDetectedPattern).getReferenceWaveform(samplesPerSymbol);
    }
}
