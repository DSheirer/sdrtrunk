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

package io.github.dsheirer.module.decode.m17.sync;

import io.github.dsheirer.dsp.c4fm.DibitSyncDetector;
import io.github.dsheirer.dsp.c4fm.ISoftC4FMSyncDetector;
import io.github.dsheirer.dsp.c4fm.ReferenceSyncWaveform;
import io.github.dsheirer.dsp.symbol.Dibit;
import java.util.EnumMap;
import java.util.Map;

/**
 * Soft symbol sync detector that correlates the most recent 8 soft symbols against the M17 sync patterns and reports
 * the best score.  The detected pattern is available from getDetectedPattern() after each call to process().
 *
 * Two of the patterns are the inverse of the other two, so two correlations cover the four patterns.  Scalar only: the
 * patterns are too short for SIMD to pay off.
 */
public class M17SoftSyncDetector implements ISoftC4FMSyncDetector
{
    private static final int LENGTH = M17SyncPattern.DIBIT_LENGTH;
    private static final float[] LINK_SETUP_SYMBOLS = M17SyncPattern.LINK_SETUP.getSymbols();
    private static final float[] PACKET_SYMBOLS = M17SyncPattern.PACKET.getSymbols();
    private final Map<M17SyncPattern,DibitSyncDetector> mPatternDetectors = new EnumMap<>(M17SyncPattern.class);
    //Symbol buffer holds two copies of the symbols for wrap-free reads
    private final float[] mSymbols = new float[LENGTH * 2];
    private int mSymbolPointer = 0;
    private M17SyncPattern mDetectedPattern = M17SyncPattern.STREAM;

    /**
     * Constructs an instance
     */
    public M17SoftSyncDetector()
    {
        for(M17SyncPattern pattern: M17SyncPattern.VALUES)
        {
            mPatternDetectors.put(pattern, new DibitSyncDetector(pattern.getPattern(), LENGTH));
        }
    }

    /**
     * Sync pattern that produced the best score from the most recent call to process().
     */
    public M17SyncPattern getDetectedPattern()
    {
        return mDetectedPattern;
    }

    @Override
    public float process(float softSymbol)
    {
        mSymbols[mSymbolPointer] = softSymbol;
        mSymbols[mSymbolPointer + LENGTH] = softSymbol;
        mSymbolPointer = (mSymbolPointer + 1) % LENGTH;
        float linkSetup = 0;
        float packet = 0;

        for(int x = 0; x < LENGTH; x++)
        {
            linkSetup += LINK_SETUP_SYMBOLS[x] * mSymbols[mSymbolPointer + x];
            packet += PACKET_SYMBOLS[x] * mSymbols[mSymbolPointer + x];
        }

        if(Math.abs(linkSetup) >= Math.abs(packet))
        {
            mDetectedPattern = linkSetup >= 0 ? M17SyncPattern.LINK_SETUP : M17SyncPattern.STREAM;
            return Math.abs(linkSetup);
        }

        mDetectedPattern = packet >= 0 ? M17SyncPattern.PACKET : M17SyncPattern.BERT;
        return Math.abs(packet);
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
        return mDetectedPattern.getWaveformMean();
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
