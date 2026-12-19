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
package io.github.dsheirer.gui.analog;

import io.github.dsheirer.dsp.filter.resample.RealResampler;
import io.github.dsheirer.module.decode.analog.AnalogModulation;
import io.github.dsheirer.module.decode.analog.IAnalogSampleListener;
import io.github.dsheirer.module.decode.squelch.ctcss.CTCSSCode;
import io.github.dsheirer.module.decode.squelch.dcs.DCSCode;
import io.github.dsheirer.module.decode.squelch.dcs.DCSDecoder;
import io.github.dsheirer.module.decode.squelch.dcs.DCSMessage;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.function.Consumer;
import org.jtransforms.fft.FloatFFT_1D;

/**
 * Measures an analog (FM or AM) channel for the modulation analysis display, from the decoder's channel filtered
 * complex samples.  Runs on the decoder thread, only while the display is showing, and doesn't affect decoding.
 *
 * The analyzer demodulates the samples itself: FM as the phase change between samples, and AM as the envelope.  The
 * demodulated signal is resampled to 8 kHz audio, the same as the decoders' audio, so that the measurements cover the
 * audio band.  Every 100 ms the analyzer measures the most recent 1.024 seconds of audio, when the decoder's squelch
 * was open for all of it:
 *
 * - Carrier frequency error: FM, the average of the demodulated frequency.  AM, the average phase change between
 * samples, which follows the carrier since AM doesn't change the phase.
 * - Deviation (FM, Hertz) or modulation depth (AM, percent of the carrier): positive and negative peaks and RMS.  The
 * peaks are interpolated between the audio samples (band limited), since a tone's peaks can fall between samples.
 * - Signal level in dB (full scale), and for FM the level variation: the RMS variation of the signal magnitude
 * relative to its mean, which is zero for a steady signal and grows with fading.
 * - DCS code (FM): from the DCS decoder in auxiliary mode, once the same code repeats three times in a row.
 * - Sub-audible tone (CTCSS), without a DCS code: the strongest component from 60 to 260 Hz when it stands out from
 * the band (12 dB above the band's median, and at least 1% of the nominal deviation or depth) and it's within 1% of
 * the same standard tone for 300 ms, with its frequency interpolated between spectrum bins and its deviation or depth.
 * - Audio frequency: the strongest component from 300 to 3800 Hz when it's a tone, not voice: 30 dB above the band's
 * median, at least 1% of the nominal, and half of the band's power.
 * - Scope: 50 ms of the demodulated audio, triggered on a rising zero crossing.
 * - Audio spectrum, in dB relative to a sine at the nominal deviation (FM) or 100% modulation (AM).
 */
public class AnalogAnalyzer implements IAnalogSampleListener
{
    public static final double AUDIO_SAMPLE_RATE = 8000.0;
    public static final int WINDOW = 8192;
    public static final int UPDATE = 800;
    public static final int SCOPE_LENGTH = 400;
    public static final double TONE_MINIMUM = 60.0;
    public static final double TONE_MAXIMUM = 260.0;
    public static final double AUDIO_MINIMUM = 300.0;
    public static final double AUDIO_MAXIMUM = 3800.0;
    private static final double TONE_PROMINENCE_DB = 12.0;
    private static final double AUDIO_PROMINENCE_DB = 30.0;
    //Share of the audio band's power in a tone to count
    private static final double AUDIO_TONE_SHARE = 0.5;
    private static final int TONE_BINS = 3;
    //Smallest tone: 1% of the nominal deviation or modulation depth
    private static final double PEAK_FLOOR_DB = -40.0;
    private static final double TONE_CODE_TOLERANCE = 0.01;
    private static final int TONE_REPEATS = 3;
    private static final int DCS_REPEATS = 3;
    //A DCS codeword repeats every 23 bits at 134.4 baud (1369 audio samples), reported per 512 sample audio buffer
    private static final int DCS_REPEAT_MAXIMUM = 2000;
    private static final int DCS_HOLD = (int)AUDIO_SAMPLE_RATE;
    private static final int INTERPOLATION_HALF = 16;
    private static final int INTERPOLATION_STEPS = 16;
    private static final double[][] INTERPOLATION_KERNELS = interpolationKernels();

    private final Consumer<Snapshot> mListener;
    private final FloatFFT_1D mFFT = new FloatFFT_1D(WINDOW);
    private final float[] mWindowFunction = new float[WINDOW];
    private final double mWindowSum;
    private final float[] mAudio = new float[WINDOW];
    private final boolean[] mOpen = new boolean[WINDOW];
    private final ArrayDeque<Block> mBlocks = new ArrayDeque<>();
    private AnalogModulation mModulation;
    private double mSampleRate;
    private double mChannelBandwidth;
    private RealResampler mResampler;
    private DCSDecoder mDCSDecoder;
    private float mPreviousI;
    private float mPreviousQ;
    private boolean mHasPrevious;
    private boolean mSquelched = true;
    private int mAudioPointer;
    private long mAudioCount;
    private int mSinceUpdate;
    private double mBlockSamples;
    private DCSCode mDCSCandidate;
    private int mDCSRepeats;
    private long mDCSCandidateSample;
    private DCSCode mDCSCode;
    private CTCSSCode mPreviousToneCode;
    private int mToneRepeats;
    private long mDCSCodeSample;

    /**
     * Constructs an instance
     * @param listener to receive a snapshot of the measurements every 100 ms of audio, on the decoder thread.
     */
    public AnalogAnalyzer(Consumer<Snapshot> listener)
    {
        mListener = listener;
        double sum = 0.0;

        for(int x = 0; x < WINDOW; x++)
        {
            mWindowFunction[x] = (float)(0.5 - 0.5 * Math.cos(2.0 * Math.PI * x / WINDOW));
            sum += mWindowFunction[x];
        }

        mWindowSum = sum;
    }

    /**
     * Clears the measurement history, for example when the display was hidden.
     */
    public void reset()
    {
        mModulation = null;
    }

    @Override
    public void receive(AnalogModulation modulation, double sampleRate, double channelBandwidth, float[] i, float[] q,
                        boolean squelched)
    {
        if(!(sampleRate > 0.0) || i.length == 0)
        {
            return;
        }

        if(modulation != mModulation || sampleRate != mSampleRate || channelBandwidth != mChannelBandwidth)
        {
            start(modulation, sampleRate, channelBandwidth);
        }

        float[] demodulated = new float[i.length];
        Block block = new Block();
        block.count = i.length;

        for(int x = 0; x < i.length; x++)
        {
            double power = i[x] * i[x] + q[x] * q[x];
            double magnitude = Math.sqrt(power);
            block.magnitude += magnitude;
            block.power += power;

            if(mHasPrevious)
            {
                //Phase change from the previous sample: x[n] * conj(x[n - 1])
                double rotationI = i[x] * mPreviousI + q[x] * mPreviousQ;
                double rotationQ = q[x] * mPreviousI - i[x] * mPreviousQ;
                double angle = Math.atan2(rotationQ, rotationI);
                block.angle += angle;
                demodulated[x] = modulation == AnalogModulation.FM ? (float)angle : (float)magnitude;
            }
            else
            {
                demodulated[x] = modulation == AnalogModulation.FM ? 0.0f : (float)magnitude;
            }

            mPreviousI = i[x];
            mPreviousQ = q[x];
            mHasPrevious = true;
        }

        //Squelch state at the end of these samples, for the audio that they produce
        block.open = !squelched;
        mSquelched = squelched;
        mBlocks.addLast(block);
        mBlockSamples += block.count;

        //Keep the blocks that cover the audio window
        while(mBlocks.size() > 1 && mBlockSamples - mBlocks.peekFirst().count >= WINDOW / AUDIO_SAMPLE_RATE * sampleRate)
        {
            mBlockSamples -= mBlocks.removeFirst().count;
        }

        mResampler.resample(demodulated);
    }

    private void start(AnalogModulation modulation, double sampleRate, double channelBandwidth)
    {
        mModulation = modulation;
        mSampleRate = sampleRate;
        mChannelBandwidth = channelBandwidth;
        mHasPrevious = false;
        mBlocks.clear();
        mBlockSamples = 0.0;
        Arrays.fill(mOpen, false);
        mAudioPointer = 0;
        mAudioCount = 0;
        mSinceUpdate = 0;
        mDCSCandidate = null;
        mDCSRepeats = 0;
        mDCSCode = null;
        mPreviousToneCode = null;
        mToneRepeats = 0;
        mResampler = new RealResampler(sampleRate, AUDIO_SAMPLE_RATE, 4192, 512);
        mResampler.setListener(this::processAudio);

        if(modulation == AnalogModulation.FM)
        {
            //Auxiliary mode: reports each detected code
            mDCSDecoder = new DCSDecoder();
            mDCSDecoder.setMessageListener(message -> {
                if(message instanceof DCSMessage dcsMessage && dcsMessage.getDCSCode() != null)
                {
                    dcs(dcsMessage.getDCSCode());
                }
            });
        }
        else
        {
            mDCSDecoder = null;
        }
    }

    /**
     * Counts repeats of a detected DCS code: the code repeats every 23 bits, while noise and voice produce scattered
     * codes.
     */
    private void dcs(DCSCode code)
    {
        if(code == mDCSCandidate && mAudioCount - mDCSCandidateSample <= DCS_REPEAT_MAXIMUM)
        {
            mDCSRepeats++;
        }
        else
        {
            mDCSCandidate = code;
            mDCSRepeats = 1;
        }

        mDCSCandidateSample = mAudioCount;

        if(mDCSRepeats >= DCS_REPEATS)
        {
            mDCSCode = code;
            mDCSCodeSample = mAudioCount;
        }
    }

    private void processAudio(float[] audio)
    {
        boolean open = !mSquelched;

        for(float sample : audio)
        {
            mAudio[mAudioPointer] = sample;
            mOpen[mAudioPointer] = open;
            mAudioPointer = (mAudioPointer + 1) % WINDOW;
            mAudioCount++;
            mSinceUpdate++;

            if(mSinceUpdate >= UPDATE)
            {
                mSinceUpdate = 0;
                mListener.accept(analyze());
            }
        }

        if(mDCSDecoder != null && open)
        {
            mDCSDecoder.process(audio);
        }
    }

    /**
     * Nominal peak deviation for the channel bandwidth (FM, Hertz) or 100% modulation (AM, percent).
     */
    public static double getNominal(AnalogModulation modulation, double channelBandwidth)
    {
        return modulation == AnalogModulation.FM ? channelBandwidth / 5.0 : 100.0;
    }

    private Snapshot analyze()
    {
        double nominal = getNominal(mModulation, mChannelBandwidth);
        boolean open = mAudioCount >= WINDOW;

        for(int x = 0; x < WINDOW && open; x++)
        {
            open = mOpen[x];
        }

        if(!open)
        {
            return Snapshot.closed(mModulation, nominal);
        }

        //The window in time order, in Hertz (FM) or the envelope (AM)
        double[] signal = new double[WINDOW];
        double scale = mModulation == AnalogModulation.FM ? mSampleRate / (2.0 * Math.PI) : 1.0;
        double sum = 0.0;

        for(int x = 0; x < WINDOW; x++)
        {
            signal[x] = mAudio[(mAudioPointer + x) % WINDOW] * scale;
            sum += signal[x] * mWindowFunction[x];
        }

        //Windowed average, so that a tone that doesn't fit the window a whole number of cycles doesn't bias it
        double mean = sum / mWindowSum;
        double carrierError;

        if(mModulation == AnalogModulation.FM)
        {
            carrierError = mean;

            for(int x = 0; x < WINDOW; x++)
            {
                signal[x] -= mean;
            }
        }
        else
        {
            //The average phase change between samples: the carrier, since AM doesn't change the phase
            double angle = 0.0;
            double samples = 0.0;

            for(Block block : mBlocks)
            {
                angle += block.angle;
                samples += block.count;
            }

            carrierError = angle / samples * mSampleRate / (2.0 * Math.PI);

            for(int x = 0; x < WINDOW; x++)
            {
                signal[x] = mean > 0.0 ? 100.0 * (signal[x] / mean - 1.0) : 0.0;
            }
        }

        double sumSquares = 0.0;

        for(double value : signal)
        {
            sumSquares += value * value;
        }

        double peakPositive = peak(signal, 1.0);
        double peakNegative = -peak(signal, -1.0);

        if(mModulation == AnalogModulation.AM)
        {
            //The envelope can't go below zero (-100%): interpolation near zero can ring past it
            peakNegative = Math.max(peakNegative, -100.0);
        }

        double count = 0.0;
        double magnitude = 0.0;
        double power = 0.0;

        for(Block block : mBlocks)
        {
            count += block.count;
            magnitude += block.magnitude;
            power += block.power;
        }

        double level = power > 0.0 ? 10.0 * Math.log10(power / count) : Double.NaN;
        double meanMagnitude = magnitude / count;
        double levelVariation = mModulation == AnalogModulation.FM && meanMagnitude > 0.0 ?
                100.0 * Math.sqrt(Math.max(0.0, power / count / (meanMagnitude * meanMagnitude) - 1.0)) : Double.NaN;

        float[] spectrum = spectrum(signal, nominal);
        Peak tone = peak(spectrum, signal, TONE_MINIMUM, TONE_MAXIMUM, TONE_PROMINENCE_DB);
        Peak audio = peak(spectrum, signal, AUDIO_MINIMUM, AUDIO_MAXIMUM, AUDIO_PROMINENCE_DB);

        if(audio != null && getPowerShare(spectrum, audio.frequency(), AUDIO_MINIMUM, AUDIO_MAXIMUM) < AUDIO_TONE_SHARE)
        {
            //Voice or several tones, not a tone to count
            audio = null;
        }
        DCSCode dcsCode = mDCSCode != null && mAudioCount - mDCSCodeSample <= DCS_HOLD ? mDCSCode : null;
        CTCSSCode toneCode = tone != null && dcsCode == null ? getToneCode(tone.frequency()) : null;

        //A tone is a CTCSS tone when it's within 1% of a standard tone in TONE_REPEATS consecutive measurements
        mToneRepeats = toneCode != null && toneCode == mPreviousToneCode ? mToneRepeats + 1 : 1;
        mPreviousToneCode = toneCode;

        if(toneCode == null || mToneRepeats < TONE_REPEATS)
        {
            tone = null;
            toneCode = null;
        }

        return new Snapshot(mModulation, nominal, true, carrierError, level, levelVariation, peakPositive,
                peakNegative, Math.sqrt(sumSquares / WINDOW), tone != null ? tone.frequency() : Double.NaN,
                tone != null ? tone.amplitude() : Double.NaN, toneCode, dcsCode,
                audio != null ? audio.frequency() : Double.NaN, scope(signal), spectrum);
    }

    /**
     * Largest value of the signal (times the sign), interpolated between samples: the largest sample, or a value
     * between samples near a local maximum within 15% of the largest sample.
     */
    static double peak(double[] signal, double sign)
    {
        double largest = Double.NEGATIVE_INFINITY;

        for(double value : signal)
        {
            largest = Math.max(largest, value * sign);
        }

        double peak = largest;
        double threshold = largest - 0.15 * Math.abs(largest);

        for(int n = INTERPOLATION_HALF; n < signal.length - INTERPOLATION_HALF; n++)
        {
            double value = signal[n] * sign;

            if(value >= threshold && value >= signal[n - 1] * sign && value >= signal[n + 1] * sign)
            {
                for(double[] kernel : INTERPOLATION_KERNELS)
                {
                    double interpolated = 0.0;

                    for(int k = 0; k < kernel.length; k++)
                    {
                        interpolated += signal[n - INTERPOLATION_HALF + 1 + k] * kernel[k];
                    }

                    peak = Math.max(peak, interpolated * sign);
                }
            }
        }

        return peak;
    }

    /**
     * Windowed sinc kernels that interpolate between samples n - 0.5 and n + 0.5, in INTERPOLATION_STEPS steps, from
     * samples n - INTERPOLATION_HALF + 1 to n + INTERPOLATION_HALF.
     */
    private static double[][] interpolationKernels()
    {
        double[][] kernels = new double[INTERPOLATION_STEPS + 1][2 * INTERPOLATION_HALF];

        for(int step = 0; step <= INTERPOLATION_STEPS; step++)
        {
            double fraction = -0.5 + (double)step / INTERPOLATION_STEPS;

            for(int k = 0; k < 2 * INTERPOLATION_HALF; k++)
            {
                //Distance from the interpolated point to the sample
                double t = (k - INTERPOLATION_HALF + 1) - fraction;
                double sinc = Math.abs(t) < 1e-12 ? 1.0 : Math.sin(Math.PI * t) / (Math.PI * t);
                //Blackman window across the kernel span
                double w = 0.42 + 0.5 * Math.cos(Math.PI * t / INTERPOLATION_HALF) +
                        0.08 * Math.cos(2.0 * Math.PI * t / INTERPOLATION_HALF);
                kernels[step][k] = Math.abs(t) < INTERPOLATION_HALF ? sinc * w : 0.0;
            }
        }

        return kernels;
    }

    /**
     * Power spectrum of the windowed signal in dB relative to a sine with a peak amplitude of the nominal value.
     */
    private float[] spectrum(double[] signal, double nominal)
    {
        float[] samples = new float[WINDOW];

        for(int x = 0; x < WINDOW; x++)
        {
            samples[x] = (float)(signal[x] * mWindowFunction[x]);
        }

        mFFT.realForward(samples);
        float[] spectrum = new float[WINDOW / 2];
        //A sine of peak amplitude A peaks at A * (window sum) / 2
        double reference = nominal * mWindowSum / 2.0;

        for(int k = 1; k < WINDOW / 2; k++)
        {
            double re = samples[2 * k];
            double im = samples[2 * k + 1];
            spectrum[k] = (float)(10.0 * Math.log10((re * re + im * im) / (reference * reference) + 1e-20));
        }

        spectrum[0] = spectrum[1];
        return spectrum;
    }

    /**
     * Strongest component in the band when it stands out from the band's median by the prominence: its frequency
     * interpolated between bins (parabola through the dB values of the peak and its neighbors) and its peak amplitude
     * measured at that frequency.
     */
    private Peak peak(float[] spectrum, double[] signal, double minimum, double maximum, double prominence)
    {
        double binHz = AUDIO_SAMPLE_RATE / WINDOW;
        int first = (int)Math.ceil(minimum / binHz);
        int last = Math.min(spectrum.length - 2, (int)Math.floor(maximum / binHz));
        int best = first;
        float[] band = Arrays.copyOfRange(spectrum, first, last + 1);

        for(int k = first; k <= last; k++)
        {
            if(spectrum[k] > spectrum[best])
            {
                best = k;
            }
        }

        Arrays.sort(band);

        if(spectrum[best] < PEAK_FLOOR_DB || spectrum[best] - band[band.length / 2] < prominence)
        {
            return null;
        }

        double alpha = spectrum[best - 1];
        double beta = spectrum[best];
        double gamma = spectrum[best + 1];
        double denominator = alpha - 2.0 * beta + gamma;
        double delta = denominator < 0.0 ? 0.5 * (alpha - gamma) / denominator : 0.0;
        double frequency = (best + Math.clamp(delta, -0.5, 0.5)) * binHz;
        return new Peak(frequency, amplitude(signal, frequency));
    }

    /**
     * Share of the band's power within TONE_BINS bins of the frequency.
     */
    private static double getPowerShare(float[] spectrum, double frequency, double minimum, double maximum)
    {
        double binHz = AUDIO_SAMPLE_RATE / WINDOW;
        int center = (int)Math.round(frequency / binHz);
        double tone = 0.0;
        double total = 0.0;

        for(int k = (int)Math.ceil(minimum / binHz); k <= Math.min(spectrum.length - 1, maximum / binHz); k++)
        {
            double power = Math.pow(10.0, spectrum[k] / 10.0);
            total += power;

            if(Math.abs(k - center) <= TONE_BINS)
            {
                tone += power;
            }
        }

        return total > 0.0 ? tone / total : 0.0;
    }

    /**
     * Peak amplitude of the component at the frequency: the windowed correlation with a complex sinusoid.
     */
    private double amplitude(double[] signal, double frequency)
    {
        double omega = 2.0 * Math.PI * frequency / AUDIO_SAMPLE_RATE;
        double re = 0.0;
        double im = 0.0;

        for(int x = 0; x < WINDOW; x++)
        {
            double weighted = signal[x] * mWindowFunction[x];
            re += weighted * Math.cos(omega * x);
            im -= weighted * Math.sin(omega * x);
        }

        return 2.0 * Math.hypot(re, im) / mWindowSum;
    }

    /**
     * Nearest standard CTCSS tone within 1% of the frequency, or null.
     */
    public static CTCSSCode getToneCode(double frequency)
    {
        CTCSSCode nearest = null;

        for(CTCSSCode code : CTCSSCode.STANDARD_CODES)
        {
            if(nearest == null || Math.abs(code.getFrequency() - frequency) < Math.abs(nearest.getFrequency() - frequency))
            {
                nearest = code;
            }
        }

        return nearest != null && Math.abs(nearest.getFrequency() - frequency) <= frequency * TONE_CODE_TOLERANCE ?
                nearest : null;
    }

    /**
     * 50 ms of the signal from the first rising zero crossing in the most recent update, or the most recent 50 ms.
     */
    private static float[] scope(double[] signal)
    {
        int start = WINDOW - SCOPE_LENGTH;

        for(int x = WINDOW - SCOPE_LENGTH - UPDATE; x <= WINDOW - SCOPE_LENGTH; x++)
        {
            if(signal[x - 1] < 0.0 && signal[x] >= 0.0)
            {
                start = x;
                break;
            }
        }

        float[] scope = new float[SCOPE_LENGTH];

        for(int x = 0; x < SCOPE_LENGTH; x++)
        {
            scope[x] = (float)signal[start + x];
        }

        return scope;
    }

    /**
     * Statistics of a buffer of channel samples
     */
    private static class Block
    {
        int count;
        double magnitude;
        double power;
        double angle;
        boolean open;
    }

    private record Peak(double frequency, double amplitude) {}

    /**
     * Measurements of the most recent 1.024 seconds of audio.
     * @param modulation of the channel
     * @param nominal peak deviation (FM, Hertz) or 100% modulation (AM, percent)
     * @param open true when the squelch was open for all of the audio, and the measurements are valid
     * @param carrierError in Hertz
     * @param level in dB full scale
     * @param levelVariation percent (FM), or NaN
     * @param peakPositive deviation (Hertz) or modulation depth (percent)
     * @param peakNegative deviation (Hertz) or modulation depth (percent), a negative value
     * @param rms deviation (Hertz) or modulation depth (percent)
     * @param toneFrequency sub-audible tone frequency in Hertz, or NaN
     * @param toneAmplitude sub-audible tone deviation (Hertz) or depth (percent), or NaN
     * @param toneCode nearest standard CTCSS tone, or null
     * @param dcsCode detected DCS code, or null
     * @param audioFrequency strongest audio tone frequency in Hertz, or NaN
     * @param scope 50 ms of audio in Hertz or percent, or null
     * @param spectrum audio spectrum in dB relative to the nominal, AUDIO_SAMPLE_RATE / WINDOW Hertz per bin, or null
     */
    public record Snapshot(AnalogModulation modulation, double nominal, boolean open, double carrierError,
                           double level, double levelVariation, double peakPositive, double peakNegative, double rms,
                           double toneFrequency, double toneAmplitude, CTCSSCode toneCode, DCSCode dcsCode,
                           double audioFrequency, float[] scope, float[] spectrum)
    {
        static Snapshot closed(AnalogModulation modulation, double nominal)
        {
            return new Snapshot(modulation, nominal, false, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN,
                    Double.NaN, Double.NaN, Double.NaN, null, null, Double.NaN, null, null);
        }
    }
}
