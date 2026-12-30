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
package io.github.dsheirer.module.decode.p25.audio;

import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25;
import io.github.dsheirer.module.decode.tonealert.StationAlertHeartbeat;
import io.github.dsheirer.module.decode.tonealert.StationAlertLog;
import io.github.dsheirer.module.decode.tonealert.StationAlertMessage;
import io.github.dsheirer.module.decode.tonealert.StationAlertMode;
import io.github.dsheirer.module.decode.tonealert.StationAlertRecorder;
import io.github.dsheirer.module.decode.tonealert.StationAlertToneOutMessage;
import io.github.dsheirer.module.decode.tonealert.StationAlertToneSet;
import io.github.dsheirer.module.decode.tonealert.StationAlertToneTracker;
import io.github.dsheirer.module.decode.tonealert.StationAlertTransmissionRecorder;
import io.github.dsheirer.module.decode.tonealert.ToneAlertGate;
import io.github.dsheirer.protocol.Protocol;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Station alert for one P25 audio path.  Detection runs on decoded 8 kHz call audio.  Other talkgroups on the same
 * system stay muted while the mode is closed, and the paged talkgroup stays open for the hold time, including the
 * following dispatch call.
 */
public class P25StationAlertAudio
{
    private static final Logger mLog = LoggerFactory.getLogger(P25StationAlertAudio.class);

    private final ToneAlertGate mGate;
    private final StationAlertRecorder mRecorder;
    private final StationAlertTransmissionRecorder mTransmissionRecorder;
    private final P25StationAlertHold mHold;
    private final Protocol mProtocol;
    private final int mTimeslot;
    private final int mHoldMilliseconds;
    private final LongSupplier mClock;
    private final Consumer<IMessage> mMessageConsumer;
    private long mStreamMilliseconds;
    private String mTalkgroup = "";
    private boolean mPageOnThisCall;
    private boolean mRecorderErrorLogged;

    /**
     * Constructs an instance, or returns null when the station alert is not configured.
     */
    public static P25StationAlertAudio create(DecodeConfigP25 config, String channelName, Protocol protocol,
                                              int timeslot, P25StationAlertHold hold, Consumer<IMessage> messages)
    {
        if(config == null || !config.isToneAlertConfigured())
        {
            return null;
        }

        return new P25StationAlertAudio(config, channelName, protocol, timeslot, hold, messages,
            System::currentTimeMillis, StationAlertLog::getDefault);
    }

    P25StationAlertAudio(DecodeConfigP25 config, String channelName, Protocol protocol, int timeslot,
                         P25StationAlertHold hold, Consumer<IMessage> messages, LongSupplier clock,
                         java.util.function.Supplier<StationAlertLog> stationAlertLog)
    {
        List<StationAlertToneSet> toneSets = config.getConfiguredToneSets();
        mProtocol = protocol;
        mTimeslot = timeslot;
        mHold = hold != null ? hold : new P25StationAlertHold();
        mHoldMilliseconds = config.getToneAlertHoldSeconds() * 1000;
        mClock = clock;
        mMessageConsumer = messages;
        //Hold is applied per talkgroup after the call, so the gate itself does not keep audio open
        mGate = new ToneAlertGate(toneSets, config.getToneAlertTolerance(), 0, new ToneAlertGate.CallControl()
        {
            @Override
            public void callStart() {}

            @Override
            public void callContinuation() {}

            @Override
            public void callEnd() {}
        }, mClock, StationAlertMode::isOpen);

        String channel = channelName != null && !channelName.isBlank() ? channelName : "P25";
        StationAlertLog log = stationAlertLog.get();
        mRecorder = new StationAlertRecorder(channel, toneSets.getFirst().getDescription(), log, mClock,
            new StationAlertRecorder.Listener()
            {
                @Override
                public void pageDetected(long time, String fileName, int pages)
                {
                    send(new StationAlertMessage(time, StationAlertMessage.State.DETECTED, mGate.getDescription(),
                        fileName, pages, 0, mProtocol, mTimeslot));
                }

                @Override
                public void pageSaved(StationAlertLog.Page page, String fileName)
                {
                    send(new StationAlertMessage(mClock.getAsLong(), StationAlertMessage.State.SAVED, page.tones(),
                        fileName, page.pages(), page.seconds(), mProtocol, mTimeslot));
                }
            }, config.getToneAlertPreRollSeconds() * 1000);
        mGate.setPageListener(() -> {
            mPageOnThisCall = true;
            mRecorder.pageDetected(mGate.getDescription());
        });

        mTransmissionRecorder = config.isToneAlertRecordTransmissions() ?
            new StationAlertTransmissionRecorder(channel, log, mClock) : null;

        StationAlertToneTracker toneTracker = new StationAlertToneTracker(channel, toneSets,
            config.getToneAlertTolerance(), mClock,
            () -> {
                String fileName = mTransmissionRecorder != null ? mTransmissionRecorder.getFileName() : null;
                return fileName != null ? fileName : "";
            }, log::saveTone);
        toneTracker.setToneOutListener(toneOut -> send(new StationAlertToneOutMessage(toneOut, mProtocol, mTimeslot)));
        mGate.setBlockListener(toneTracker);
    }

    /**
     * Sets the talkgroup of the current call.  Hold-open follows this talkgroup across later calls.
     */
    public void setTalkgroup(Identifier talkgroup)
    {
        mTalkgroup = talkgroup != null && talkgroup.getValue() != null ? talkgroup.getValue().toString() : "";
    }

    /**
     * Processes decoded call audio.
     * @return audio to play, or null to mute the buffer
     */
    public float[] process(float[] audio)
    {
        if(audio == null || audio.length == 0)
        {
            return audio;
        }

        StationAlertHeartbeat.samplesProcessed();
        mStreamMilliseconds += audio.length * 1000L / (long)io.github.dsheirer.module.decode.tonealert.TwoToneDetector.SAMPLE_RATE;

        try
        {
            mRecorder.audio(audio, mStreamMilliseconds);

            if(mTransmissionRecorder != null)
            {
                mTransmissionRecorder.audio(audio);
            }
        }
        catch(RuntimeException e)
        {
            logRecorderError(e);
        }

        boolean wasAlerting = mGate.isAlerting();
        float[] output = mGate.process(audio);

        if(wasAlerting && !mGate.isAlerting())
        {
            mHold.open(mTalkgroup, mClock.getAsLong() + mHoldMilliseconds);
        }

        try
        {
            mRecorder.update(mGate.isAlerting() || mHold.isOpen(mTalkgroup, mClock.getAsLong()));
        }
        catch(RuntimeException e)
        {
            logRecorderError(e);
        }

        if(output != null)
        {
            return output;
        }

        if(mHold.isOpen(mTalkgroup, mClock.getAsLong()) || StationAlertMode.isOpen())
        {
            return audio;
        }

        return null;
    }

    /**
     * Ends the current call.  A page on this call opens the talkgroup for the hold time.
     */
    public void callEnded()
    {
        if(mPageOnThisCall || mGate.isAlerting())
        {
            mHold.open(mTalkgroup, mClock.getAsLong() + mHoldMilliseconds);
        }

        mGate.carrierLost();
        mPageOnThisCall = false;
        mStreamMilliseconds = 0;

        try
        {
            mRecorder.finish();

            if(mTransmissionRecorder != null)
            {
                mTransmissionRecorder.end();
            }
        }
        catch(RuntimeException e)
        {
            logRecorderError(e);
        }
    }

    /**
     * Saves any page that is still recording.
     */
    public void finish()
    {
        try
        {
            mRecorder.finish();

            if(mTransmissionRecorder != null)
            {
                mTransmissionRecorder.end();
            }
        }
        catch(RuntimeException e)
        {
            logRecorderError(e);
        }
    }

    private void send(IMessage message)
    {
        if(mMessageConsumer != null)
        {
            mMessageConsumer.accept(message);
        }
    }

    private void logRecorderError(RuntimeException e)
    {
        if(!mRecorderErrorLogged)
        {
            mRecorderErrorLogged = true;
            mLog.error("Station alert - page recording error", e);
        }
    }
}
