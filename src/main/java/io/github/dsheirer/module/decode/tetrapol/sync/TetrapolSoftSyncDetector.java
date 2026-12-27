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

package io.github.dsheirer.module.decode.tetrapol.sync;

/**
 * TETRAPOL soft symbol frame synchronization detector.
 *
 * Each 160-bit TETRAPOL frame starts with an 8-bit frame synchronization word (01100010) that the modulator
 * differentially encodes, so the FM discriminator observes the symbols 1010011 for bits 1 - 7 (bit 0 depends on the
 * final bit of the preceding frame).  Seven symbols are too short for a reliable detection, so this detector correlates
 * against the synchronization symbols of three consecutive frames (a comb with a 160 symbol spacing) for a total of 21
 * reference symbols.  The reference weights are zero-mean so that a residual frequency offset (DC) doesn't bias the
 * score.
 *
 * The returned score is signed: a large positive value indicates synchronization with normal polarity and a large
 * negative value indicates synchronization with inverted polarity (e.g. spectral inversion).  A detection indicates
 * that the most recent symbol is the final synchronization symbol (bit 7) of the most recent frame.
 */
public abstract class TetrapolSoftSyncDetector
{
    public static final int FRAME_LENGTH = 160;
    public static final int SYNC_LENGTH = 8;
    public static final int FRAME_COUNT = 3;
    /**
     * Symbol window spanning the synchronization symbols of three frames
     */
    public static final int WINDOW_LENGTH = FRAME_LENGTH * (FRAME_COUNT - 1) + SYNC_LENGTH;
    /**
     * Discriminator domain synchronization symbols (bit 0 is unknown)
     */
    public static final boolean[] SYNC_SYMBOLS = {false, true, false, true, false, false, true, true};
    /**
     * Zero-mean reference weights for symbols 1 - 7 with a zero weight for symbol 0.  Padded to 16 lanes to support
     * 512-bit vectors.
     */
    protected static final float[] SYNC_WEIGHTS = new float[16];
    /**
     * Ideal correlation score for noise-free +/-1 symbols.
     */
    public static final float IDEAL_SCORE;

    static
    {
        float mean = 0;

        for(int x = 1; x < SYNC_LENGTH; x++)
        {
            mean += SYNC_SYMBOLS[x] ? 1 : -1;
        }

        mean /= (SYNC_LENGTH - 1);
        float ideal = 0;

        for(int x = 1; x < SYNC_LENGTH; x++)
        {
            SYNC_WEIGHTS[x] = (SYNC_SYMBOLS[x] ? 1 : -1) - mean;
            ideal += Math.abs(SYNC_WEIGHTS[x]);
        }

        IDEAL_SCORE = ideal * FRAME_COUNT;
    }

    /**
     * Symbol history buffer that is double length (plus padding) so that the window can always be read contiguously.
     */
    protected final float[] mSymbols = new float[WINDOW_LENGTH * 2 + 16];
    protected int mSymbolPointer = 0;

    /**
     * Processes the soft symbol and calculates the correlation score for the current window.
     * @param symbol soft symbol, normalized to approximately +/- 1.0
     * @return signed correlation score.
     */
    public float process(float symbol)
    {
        mSymbols[mSymbolPointer] = symbol;
        mSymbols[mSymbolPointer + WINDOW_LENGTH] = symbol;
        mSymbolPointer++;

        if(mSymbolPointer >= WINDOW_LENGTH)
        {
            mSymbolPointer = 0;
        }

        return calculate();
    }

    /**
     * Resets the symbol history.
     */
    public void reset()
    {
        java.util.Arrays.fill(mSymbols, 0.0f);
        mSymbolPointer = 0;
    }

    /**
     * Calculates the correlation score for the current window where the oldest symbol is at mSymbolPointer.
     * @return signed score.
     */
    public abstract float calculate();
}
