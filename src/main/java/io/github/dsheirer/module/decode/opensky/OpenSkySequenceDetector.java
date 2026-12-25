package io.github.dsheirer.module.decode.opensky;

/**
 * Experimental per-survivor phase tracking for a pre-timed OpenSky slot.
 * The caller supplies four complex samples per symbol at 1/8, 3/8, 5/8 and 7/8 of the symbol.
 * No sync acquisition or resampling is performed here. Use one instance per stream.
 * This is an alternative hard-decision path for offline tests, independent of OpenSkyFramer.
 */
public final class OpenSkySequenceDetector
{
    private static final int STATES = 16; // Last two levels
    private static final int SAMPLES = 4;
    private final double[] mCos = new double[16];
    private final double[] mSin = new double[16];
    private final double[] mRotateI = new double[4];
    private final double[] mRotateQ = new double[4];
    private final double mRetention;
    private final byte[][] mTrace = new byte[OpenSkySlot.LENGTH][STATES];

    /**
     * @param step phase in radians per symbol per unit of the signed level (-3, -1, +1, +3)
     * @param offset carrier phase advance in radians per symbol
     * @param retention fraction of the complex phase estimate retained each symbol
     */
    public OpenSkySequenceDetector(double step, double offset, double retention)
    {
        if(!Double.isFinite(step) || step <= 0 || !Double.isFinite(offset) || !(retention >= 0 && retention < 1))
        {
            throw new IllegalArgumentException("Invalid phase or retention");
        }
        mRetention = retention;
        for(int level = 0; level < 4; level++)
        {
            double phase = (2 * level - 3) * step + offset;
            mRotateI[level] = Math.cos(phase);
            mRotateQ[level] = Math.sin(phase);
            for(int k = 0; k < SAMPLES; k++)
            {
                double angle = phase * (k + 0.5) / SAMPLES;
                mCos[level * SAMPLES + k] = Math.cos(angle);
                mSin[level * SAMPLES + k] = Math.sin(angle);
            }
        }
    }

    /** Returns 280 frequency levels from 1120 interleaved complex samples, I then Q. */
    public int[] detect(float[] iq)
    {
        if(iq.length != 2 * SAMPLES * OpenSkySlot.LENGTH)
        {
            throw new IllegalArgumentException("Expected four complex samples per slot symbol");
        }
        double[][] re = new double[2][STATES];
        double[][] im = new double[2][STATES];
        double[][] score = new double[2][STATES];
        double[] matchI = new double[4];
        double[] matchQ = new double[4];
        int current = 0;
        for(int symbol = 0; symbol < OpenSkySlot.LENGTH; symbol++)
        {
            for(int level = 0; level < 4; level++)
            {
                double i = 0;
                double q = 0;
                for(int k = 0; k < SAMPLES; k++)
                {
                    int pos = 2 * (symbol * SAMPLES + k);
                    int tap = level * SAMPLES + k;
                    i += iq[pos] * mCos[tap] + iq[pos + 1] * mSin[tap];
                    q += iq[pos + 1] * mCos[tap] - iq[pos] * mSin[tap];
                }
                matchI[level] = i;
                matchQ[level] = q;
            }
            int next = 1 - current;
            java.util.Arrays.fill(score[next], Double.NEGATIVE_INFINITY);
            for(int state = 0; state < STATES; state++)
            {
                double oldI = re[current][state];
                double oldQ = im[current][state];
                double prior = score[current][state] - Math.sqrt(oldI * oldI + oldQ * oldQ);
                for(int level = 0; level < 4; level++)
                {
                    int dest = (state * 4 + level) % STATES;
                    double i = oldI + matchI[level];
                    double q = oldQ + matchQ[level];
                    // Reward the increase in coherent magnitude, then rotate to the next symbol boundary.
                    double candidate = prior + Math.sqrt(i * i + q * q);
                    if(candidate > score[next][dest])
                    {
                        score[next][dest] = candidate;
                        re[next][dest] = mRetention * (i * mRotateI[level] - q * mRotateQ[level]);
                        im[next][dest] = mRetention * (q * mRotateI[level] + i * mRotateQ[level]);
                        mTrace[symbol][dest] = (byte)state;
                    }
                }
            }
            current = next;
        }
        int best = 0;
        for(int state = 1; state < STATES; state++)
        {
            if(score[current][state] > score[current][best])
            {
                best = state;
            }
        }
        int[] levels = new int[OpenSkySlot.LENGTH];
        for(int symbol = levels.length - 1; symbol >= 0; symbol--)
        {
            levels[symbol] = best % 4;
            best = mTrace[symbol][best];
        }
        return levels;
    }
}
