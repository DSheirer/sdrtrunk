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
package io.github.dsheirer.dsp.detect;

import io.github.dsheirer.gui.playlist.radioreference.RadioReferenceTone;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.IMessageListener;
import io.github.dsheirer.module.Module;
import io.github.dsheirer.module.decode.dmr.message.data.DataMessage;
import io.github.dsheirer.module.decode.dmr.message.voice.VoiceEMBMessage;
import io.github.dsheirer.module.decode.nxdn.NXDNMessage;
import io.github.dsheirer.module.decode.p25.identifier.APCO25Nac;
import io.github.dsheirer.module.decode.p25.phase1.message.P25P1Message;
import io.github.dsheirer.module.decode.squelch.ctcss.CTCSSCode;
import io.github.dsheirer.module.decode.squelch.ctcss.CTCSSDetector;
import io.github.dsheirer.module.decode.squelch.ctcss.CTCSSMessage;
import io.github.dsheirer.module.decode.squelch.dcs.DCSCode;
import io.github.dsheirer.module.decode.squelch.dcs.DCSDecoder;
import io.github.dsheirer.module.decode.squelch.dcs.DCSMessage;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.real.IRealBufferListener;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * Channel module for a hover listening channel that reports what identifies the transmission on the air, each time it
 * changes: the NAC of a P25 signal, the color code of DMR, the RAN of NXDN and, on an FM channel, the CTCSS tone or
 * DCS code.  Radio Reference lists the same things, so the listing that is transmitting can be named when several
 * share a frequency.
 *
 * The digital identifiers come from the channel's decoded messages.  The FM tone comes from the channel's
 * demodulated audio, which the NBFM decoder provides while its squelch is open, given to a CTCSS detector and a DCS
 * decoder that accept every code, since the hover listening channel has no tone squelch of its own.
 *
 * A tone or code that a listing on the frequency has is reported as soon as it is detected.  Any other has to stay
 * the detected one for {@link #UNLISTED_TONE_SECONDS} of audio first: a signal tuned off its centre gives a tone that
 * wanders between neighbours, and the first moments of a digital signal can pass for a low tone.
 */
public class SignalIdentifierProbe extends Module implements IRealBufferListener, IMessageListener
{
    private static final double AUDIO_SAMPLE_RATE = 8000;
    /**
     * A digital identifier is reported once this many messages in a row carry it, so one bad decode doesn't count
     */
    static final int REQUIRED_MESSAGES = 3;
    /**
     * A CTCSS tone is detected once this many audio buffers in a row have it: 4 buffers of 512 samples is a quarter
     * of a second
     */
    static final int REQUIRED_TONE_BUFFERS = 4;
    /**
     * A DCS code is detected once the decoder has found it this many times: a code word takes 0.17 seconds
     */
    static final int REQUIRED_CODE_WORDS = 3;
    /**
     * Seconds of audio that a tone or code no listing has must stay the detected one before it is reported
     */
    static final double UNLISTED_TONE_SECONDS = 1.25;
    /**
     * Audio stops while the squelch is closed.  A gap this long between buffers starts the detection again.
     */
    private static final long SQUELCH_GAP_NANOSECONDS = 250_000_000L;

    private final Consumer<RadioReferenceTone> mListener;
    private final Predicate<RadioReferenceTone> mListed;
    private final LongSupplier mClock;
    private CTCSSDetector mCTCSSDetector;
    private DCSDecoder mDCSDecoder;
    private long mLastBuffer;
    private boolean mHasBuffer;
    private CTCSSCode mTone;
    private int mToneBuffers;
    private DCSCode mCode;
    private int mCodeWords;
    //A detected tone or code that no listing has, and the audio samples since it was detected
    private RadioReferenceTone mPending;
    private int mPendingSamples;
    private RadioReferenceTone mReported;
    private RadioReferenceTone mCandidate;
    private int mCandidateCount;

    /**
     * Constructs an instance
     * @param detectTones true for an FM channel, to look for a CTCSS tone or DCS code in the demodulated audio
     * @param listed indicates a tone or code that a listing on the frequency has, or null when there are no listings
     * @param listener called on the channel's thread with each new identifier
     */
    public SignalIdentifierProbe(boolean detectTones, Predicate<RadioReferenceTone> listed,
                                 Consumer<RadioReferenceTone> listener)
    {
        this(detectTones, listed, listener, System::nanoTime);
    }

    /**
     * Constructs an instance
     * @param clock for the time in nanoseconds
     */
    SignalIdentifierProbe(boolean detectTones, Predicate<RadioReferenceTone> listed,
                          Consumer<RadioReferenceTone> listener, LongSupplier clock)
    {
        mListed = listed;
        mListener = listener;
        mClock = clock;

        if(detectTones)
        {
            //Fine resolution: neighbouring tones are as close as 2.5 Hz
            mCTCSSDetector = new CTCSSDetector(new ArrayList<>(CTCSSCode.STANDARD_CODES), true);
            Set<DCSCode> codes = EnumSet.allOf(DCSCode.class);
            codes.remove(DCSCode.UNKNOWN);
            mDCSDecoder = new DCSDecoder(codes);
        }
    }

    @Override
    public Listener<float[]> getBufferListener()
    {
        return audio -> {
            if(mCTCSSDetector != null && audio != null)
            {
                synchronized(this)
                {
                    process(audio);
                }
            }
        };
    }

    /**
     * Gives a buffer of the channel's demodulated 8 kHz audio to the tone detectors
     */
    private void process(float[] audio)
    {
        long now = mClock.getAsLong();

        if(mHasBuffer && now - mLastBuffer > SQUELCH_GAP_NANOSECONDS)
        {
            //Another transmission
            mCTCSSDetector.reset();
            mDCSDecoder.inlineReset();
            mTone = null;
            mToneBuffers = 0;
            mCode = null;
            mCodeWords = 0;
            mPending = null;
        }

        mLastBuffer = now;
        mHasBuffer = true;
        CTCSSMessage message = mCTCSSDetector.process(audio);
        CTCSSCode tone = message != null ? message.getCTCSSCode() : null;

        if(tone != null && !CTCSSCode.STANDARD_CODES.contains(tone))
        {
            tone = null;
        }

        if(tone != null && tone == mTone)
        {
            mToneBuffers++;
        }
        else
        {
            if(tone == null && mPending != null && mPending.type() == RadioReferenceTone.Type.CTCSS)
            {
                mPending = null;
            }

            mTone = tone;
            mToneBuffers = tone != null ? 1 : 0;
        }

        if(mToneBuffers >= REQUIRED_TONE_BUFFERS)
        {
            detected(new RadioReferenceTone(RadioReferenceTone.Type.CTCSS, tone, null, 0));
        }

        //The decoder has a message when it finds a code word, or has found none for the length of one
        DCSMessage codeWord = mDCSDecoder.process(audio);

        if(codeWord != null)
        {
            decoded(codeWord.getDCSCode());
        }

        if(mPending != null)
        {
            mPendingSamples += audio.length;

            if(mPendingSamples >= UNLISTED_TONE_SECONDS * AUDIO_SAMPLE_RATE)
            {
                RadioReferenceTone pending = mPending;
                mPending = null;
                report(pending);
            }
        }
    }

    /**
     * A code word from the DCS decoder
     */
    private void decoded(DCSCode code)
    {
        if(code == null || code == DCSCode.UNKNOWN)
        {
            mCode = null;
            mCodeWords = 0;

            if(mPending != null && mPending.type() == RadioReferenceTone.Type.DCS)
            {
                mPending = null;
            }

            return;
        }

        if(code == mCode)
        {
            mCodeWords++;
        }
        else
        {
            mCode = code;
            mCodeWords = 1;
        }

        if(mCodeWords >= REQUIRED_CODE_WORDS)
        {
            detected(new RadioReferenceTone(RadioReferenceTone.Type.DCS, null, code, 0));
        }
    }

    /**
     * A tone or code from the detectors: reported now when a listing has it, and otherwise once it has stayed the
     * detected one for long enough
     */
    private void detected(RadioReferenceTone identifier)
    {
        if(identifier.equals(mReported) || mListed != null && mListed.test(identifier))
        {
            mPending = null;
            report(identifier);
        }
        else if(!identifier.equals(mPending))
        {
            mPending = identifier;
            mPendingSamples = 0;
        }
    }

    /**
     * Reports an identifier that differs from the last one reported
     */
    private void report(RadioReferenceTone identifier)
    {
        if(!Objects.equals(identifier, mReported))
        {
            mReported = identifier;
            mListener.accept(identifier);
        }
    }

    @Override
    public Listener<IMessage> getMessageListener()
    {
        return message -> {
            RadioReferenceTone identifier = identify(message);

            if(identifier != null)
            {
                synchronized(this)
                {
                    if(identifier.equals(mCandidate))
                    {
                        mCandidateCount++;
                    }
                    else
                    {
                        mCandidate = identifier;
                        mCandidateCount = 1;
                    }

                    if(mCandidateCount >= REQUIRED_MESSAGES)
                    {
                        report(identifier);
                    }
                }
            }
        };
    }

    /**
     * Identifier carried by a decoded message, or null
     */
    static RadioReferenceTone identify(IMessage message)
    {
        if(message == null || !message.isValid())
        {
            return null;
        }

        if(message instanceof P25P1Message p25 && p25.getNAC() instanceof APCO25Nac nac && nac.getValue() > 0)
        {
            return new RadioReferenceTone(RadioReferenceTone.Type.NAC, null, null, nac.getValue());
        }

        if(message instanceof DataMessage data && data.getSlotType() != null && data.getSlotType().isValid())
        {
            return new RadioReferenceTone(RadioReferenceTone.Type.COLOR_CODE, null, null,
                data.getSlotType().getColorCode());
        }

        if(message instanceof VoiceEMBMessage voice && voice.getEMB() != null && voice.getEMB().isValid())
        {
            return new RadioReferenceTone(RadioReferenceTone.Type.COLOR_CODE, null, null, voice.getEMB().getColorCode());
        }

        if(message instanceof NXDNMessage nxdn)
        {
            return new RadioReferenceTone(RadioReferenceTone.Type.RAN, null, null, nxdn.getRAN());
        }

        return null;
    }

    @Override
    public void reset()
    {
    }

    @Override
    public void start()
    {
    }

    @Override
    public void stop()
    {
    }
}
