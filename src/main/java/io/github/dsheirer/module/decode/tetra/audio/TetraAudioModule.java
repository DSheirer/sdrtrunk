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

package io.github.dsheirer.module.decode.tetra.audio;

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.audio.codec.mbe.JmbeAudioModule;
import io.github.dsheirer.audio.squelch.SquelchState;
import io.github.dsheirer.audio.squelch.SquelchStateEvent;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.tetra.message.mac.MacTraffic;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.settings.Settings;
import jmbe.frame.CorrectedACELPFrame;
import jmbe.frame.CorrectedAMRFrame;
import jmbe.frame.ICorrectedFrame;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * TETRA speech audio module for one timeslot.  Decodes the speech traffic channel (TCH/S) slots to audio with the
 * TETRA ACELP or AMR codec of the JMBE audio library (version 3.1.0 or later).
 *
 * The speech channel decoding (de-interleaving, soft decision Viterbi decoding and CRC check) of each slot is done in
 * sdrtrunk with the JMBE api, using the soft bits from the demodulator, and the codec synthesizes audio from the
 * corrected frames.  A slot whose first half was stolen for signalling (STCH) carries speech in its second half only,
 * and the codec conceals the stolen frame.
 *
 * Audio is only decoded while the timeslot's audio squelch is open.  The channel state opens the squelch when the
 * decoder state reports a call, which isn't the case for encrypted calls, circuit mode data calls or traffic that the
 * decoder state hasn't confirmed as a call.
 */
public abstract class TetraAudioModule extends JmbeAudioModule
{
    private static final Logger LOG = LoggerFactory.getLogger(TetraAudioModule.class);

    /**
     * Scales the approximately unit magnitude demodulator soft bits to the JMBE soft bit range of -127 to 127, leaving
     * headroom for soft bits that are larger than the mean before they are clipped.
     */
    private static final float SOFT_BIT_SCALE = 64.0f;
    private static final int SOFT_BIT_MAX = 127;
    private static final String JMBE_VERSION_ADVICE = "TETRA audio requires JMBE library version 3.1.0 or later.  " +
        "Use the JMBE Creator to create the latest version of the library";

    private final SquelchStateListener mSquelchStateListener = new SquelchStateListener();
    private boolean mUnsquelched;

    /**
     * Constructs an instance
     * @param settings for the JMBE library location
     * @param aliasList for the channel
     * @param timeslot 1 - 4
     */
    protected TetraAudioModule(Settings settings, AliasList aliasList, int timeslot)
    {
        super(settings, aliasList, timeslot);
    }

    /**
     * Creates an audio module for the speech codec
     * @param settings for the JMBE library location
     * @param aliasList for the channel
     * @param timeslot 1 - 4
     * @param speechCodec used by the channel
     * @return audio module
     */
    public static TetraAudioModule create(Settings settings, AliasList aliasList, int timeslot,
                                          TetraSpeechCodec speechCodec)
    {
        return switch(speechCodec)
        {
            case AMR -> new Amr(settings, aliasList, timeslot);
            case ACELP -> new Acelp(settings, aliasList, timeslot);
        };
    }

    /**
     * Channel decodes the speech frames of a traffic slot.
     * @param softBits 432 type-4 soft bits of a slot, or 216 type-4 soft bits of block 2 when half slot is true, in the
     * JMBE convention where a positive value is a 0 bit
     * @param halfSlot true when the first half of the slot was stolen for signalling
     * @return speech frames in time order
     */
    protected abstract ICorrectedFrame[] correct(int[] softBits, boolean halfSlot);

    /**
     * Indicates if the speech frame failed its CRC check (or was stolen) and is concealed by the codec
     */
    protected abstract boolean isBadFrame(ICorrectedFrame frame);

    @Override
    protected String getUnsupportedCodecAdvice()
    {
        return JMBE_VERSION_ADVICE;
    }

    @Override
    public Listener<SquelchStateEvent> getSquelchStateListener()
    {
        return mSquelchStateListener;
    }

    @Override
    public void reset()
    {
        mUnsquelched = false;
    }

    @Override
    public void start()
    {
    }

    @Override
    public void receive(IMessage message)
    {
        if(mUnsquelched && message instanceof MacTraffic traffic && traffic.getTimeslot() == getTimeslot() &&
            hasAudioCodec() && isCorrectedFrameSupported())
        {
            processTraffic(traffic);
        }
    }

    /**
     * Decodes the speech frames of the traffic slot to audio
     */
    private void processTraffic(MacTraffic traffic)
    {
        int[] softBits = toSoftBits(traffic);

        if(softBits.length != (traffic.isHalfSlot() ? 216 : 432))
        {
            return;
        }

        try
        {
            for(ICorrectedFrame frame: correct(softBits, traffic.isHalfSlot()))
            {
                addAudio(getAudio(null, frame));

                //Voice quality: a frame is clean when it passed its CRC check
                addVoiceFrameErrors(isBadFrame(frame) ? Math.max(2, frame.getErrorCountTotal()) : 0);
            }
        }
        catch(Exception e)
        {
            LOG.error("Error decoding TETRA " + getCodecName() + " audio - continuing [" + e.getLocalizedMessage() +
                "]");
        }
    }

    /**
     * Converts the traffic soft bits (positive is a one) to JMBE soft bits (-127 to 127, positive is a zero).  When
     * soft bits aren't available, the hard bits are used at full confidence.
     */
    public static int[] toSoftBits(MacTraffic traffic)
    {
        float[] soft = traffic.getSoftBits();

        if(soft != null)
        {
            int[] converted = new int[soft.length];

            for(int x = 0; x < soft.length; x++)
            {
                int value = Math.round(-soft[x] * SOFT_BIT_SCALE);
                converted[x] = Math.max(-SOFT_BIT_MAX, Math.min(SOFT_BIT_MAX, value));
            }

            return converted;
        }

        int[] converted = new int[traffic.getMessage().size()];

        for(int x = 0; x < converted.length; x++)
        {
            converted[x] = traffic.getMessage().get(x) ? -SOFT_BIT_MAX : SOFT_BIT_MAX;
        }

        return converted;
    }

    /**
     * Closes the audio segment and resets the codec when the squelch closes at the end of a call
     */
    public class SquelchStateListener implements Listener<SquelchStateEvent>
    {
        @Override
        public void receive(SquelchStateEvent event)
        {
            if(event.getTimeslot() == getTimeslot())
            {
                if(event.getSquelchState() == SquelchState.UNSQUELCH)
                {
                    mUnsquelched = true;
                }
                else if(event.getSquelchState() == SquelchState.SQUELCH)
                {
                    mUnsquelched = false;
                    closeAudioSegment();
                }
            }
        }
    }

    /**
     * TETRA ACELP (EN 300 395-2) audio module: two 30 ms frames per slot
     */
    public static class Acelp extends TetraAudioModule
    {
        public Acelp(Settings settings, AliasList aliasList, int timeslot)
        {
            super(settings, aliasList, timeslot);
        }

        @Override
        protected String getCodecName()
        {
            return TetraSpeechCodec.ACELP.getJmbeCodecName();
        }

        @Override
        protected ICorrectedFrame[] correct(int[] softBits, boolean halfSlot)
        {
            return halfSlot ? CorrectedACELPFrame.correctStolen(softBits) : CorrectedACELPFrame.correct(softBits);
        }

        @Override
        protected boolean isBadFrame(ICorrectedFrame frame)
        {
            return frame instanceof CorrectedACELPFrame acelp && acelp.isBadFrame();
        }
    }

    /**
     * AMR 4.75 kbps audio module: three 20 ms frames per slot
     */
    public static class Amr extends TetraAudioModule
    {
        public Amr(Settings settings, AliasList aliasList, int timeslot)
        {
            super(settings, aliasList, timeslot);
        }

        @Override
        protected String getCodecName()
        {
            return TetraSpeechCodec.AMR.getJmbeCodecName();
        }

        @Override
        protected ICorrectedFrame[] correct(int[] softBits, boolean halfSlot)
        {
            return halfSlot ? CorrectedAMRFrame.correctStolen(softBits) : CorrectedAMRFrame.correct(softBits);
        }

        @Override
        protected boolean isBadFrame(ICorrectedFrame frame)
        {
            return frame instanceof CorrectedAMRFrame amr && amr.isBadFrame();
        }
    }
}
