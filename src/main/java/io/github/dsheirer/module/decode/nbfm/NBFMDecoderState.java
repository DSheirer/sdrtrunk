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

package io.github.dsheirer.module.decode.nbfm;

import io.github.dsheirer.module.decode.event.ActivitySummary;
import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.string.SimpleStringIdentifier;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.analog.AnalogDecoderState;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.tonealert.StationAlertLog;
import io.github.dsheirer.module.decode.tonealert.StationAlertMessage;
import io.github.dsheirer.module.decode.tonealert.StationAlertToneOutMessage;
import io.github.dsheirer.module.decode.tonealert.StationAlertToneTracker;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.module.decode.squelch.ctcss.CTCSSMessage;
import io.github.dsheirer.module.decode.squelch.dcs.DCSMessage;
import io.github.dsheirer.module.decode.squelch.SquelchDecoderConfig;
import io.github.dsheirer.module.decode.squelch.ctcss.CTCSSCode;
import io.github.dsheirer.module.decode.squelch.dcs.DCSCode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * NBFM decoder state - tracks channel tone filtering configuration and detected tones
 */
public class NBFMDecoderState extends AnalogDecoderState
{
    private String mChannelName;
    private Identifier mChannelNameIdentifier;
    private Identifier mTalkgroupIdentifier;

    // Tone filter configuration (from DecodeConfigNBFM)
    private boolean mSquelchDecoderEnabled = false;
    private List<SquelchDecoderConfig> mConfiguredSquelchDecoders = new ArrayList<>();

    // Current status
    private volatile String mToneStatus = "No tone detected";

    // Per-tone detection counts: key = display string, value = [acceptCount, rejectCount]
    private final Map<String, int[]> mToneCounts = new LinkedHashMap<>();

    // Station alert page shown in the Events tab while it records
    private final boolean mToneAlertConfigured;
    private DecodeEvent mPageEvent;
    private String mPageEventFileName;
    private volatile int mStationAlertPageCount;
    private DecodeEvent mToneOutEvent;
    private StationAlertToneTracker.ToneOut mToneOut;
    private int mToneOutCount;
    private volatile int mStationAlertToneOutCount;

    /**
     * Constructs an instance
     * @param channelName to use for this channel
     * @param decodeConfig with talkgroup identifier and tone filter settings
     */
    public NBFMDecoderState(String channelName, DecodeConfigNBFM decodeConfig)
    {
        mChannelName = (channelName != null && !channelName.isEmpty()) ? channelName : "NBFM CHANNEL";
        mChannelNameIdentifier = new SimpleStringIdentifier(mChannelName, IdentifierClass.CONFIGURATION, Form.CHANNEL_NAME, Role.ANY);
        mTalkgroupIdentifier = new NBFMTalkgroup(decodeConfig.getTalkgroup());

        mToneAlertConfigured = decodeConfig.isToneAlertConfigured();
        mSquelchDecoderEnabled = decodeConfig.isSquelchDecoderEnabled();
        if(mSquelchDecoderEnabled && decodeConfig.getSquelchDecoders() != null)
        {
            mConfiguredSquelchDecoders.addAll(decodeConfig.getSquelchDecoders());
        }
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.NBFM;
    }

    @Override
    protected Identifier getChannelNameIdentifier()
    {
        return mChannelNameIdentifier;
    }

    @Override
    protected Identifier getTalkgroupIdentifier()
    {
        return mTalkgroupIdentifier;
    }

    /**
     * Called by IMessage receive when a matching CTCSS tone is detected (allowed)
     */
    public void setAcceptedCTCSS(CTCSSCode code)
    {
        if(code != null)
        {
            mToneStatus = "CTCSS: " + code.getDisplayString() + " [ALLOWED]";
            incrementCount(code.getDisplayString(), true);
        }
    }

    /**
     * Called by IMessage receive when a matching DCS code is detected (allowed)
     */
    public void setAcceptedDCS(DCSCode code)
    {
        if(code != null)
        {
            mToneStatus = "DCS: " + code.toString() + " [ALLOWED]";
            incrementCount("DCS " + code.toString(), true);
        }
    }

    /**
     * Called by IMessage receive when a non-matching CTCSS tone is detected (rejected)
     */
    public void setRejectedCTCSS(CTCSSCode code)
    {
        if(code != null)
        {
            mToneStatus = "CTCSS: " + code.getDisplayString() + " [REJECTED]";
            incrementCount(code.getDisplayString(), false);
        }
    }

    /**
     * Called by IMessage receive when a non-matching DCS code is detected (rejected)
     */
    public void setRejectedDCS(DCSCode code)
    {
        if(code != null)
        {
            mToneStatus = "DCS: " + code.toString() + " [REJECTED]";
            incrementCount("DCS " + code.toString(), false);
        }
    }

    /**
     * Called by IMessage receive when tone is lost
     */
    public void setToneLost()
    {
        mToneStatus = "No tone detected";
        getIdentifierCollection().remove(Form.TONE);
    }

    private void incrementCount(String toneLabel, boolean accepted)
    {
        synchronized(mToneCounts)
        {
            int[] counts = mToneCounts.computeIfAbsent(toneLabel, k -> new int[]{0, 0});
            if(accepted)
            {
                if (counts[0] < Integer.MAX_VALUE)
                {
                    counts[0]++;
                }
            }
            else
            {
                if(counts[1] < Integer.MAX_VALUE)
                {
                    counts[1]++;
                }
            }
        }
    }

    /**
     *  Provides information for UI display in Now Playing panel.
     */
    @Override
    public String getActivitySummary()
    {
        ActivitySummary summary = new ActivitySummary("NBFM");

        if(mToneAlertConfigured)
        {
            StationAlertLog log = StationAlertLog.getDefault();
            summary.section("Station Alert");
            summary.field("Pages", mStationAlertPageCount);
            summary.field("Other tone outs", mStationAlertToneOutCount);
            summary.field("Recordings", log.getDirectory() + " (" + log.getRetentionHours() + " hours)");
        }

        summary.section("Squelch Decoder");
        summary.field("Status", mSquelchDecoderEnabled ? "Enabled" : "Disabled");

        if(mSquelchDecoderEnabled && !mConfiguredSquelchDecoders.isEmpty())
        {
            summary.field("Configured Decoder", mConfiguredSquelchDecoders.get(0).getDisplayString());
        }

        synchronized(mToneCounts)
        {
            if(!mToneCounts.isEmpty())
            {
                summary.section("Detected Codes");
                ActivitySummary.Table table = summary.table("Code", "Status", "Count");

                for(Map.Entry<String, int[]> entry : mToneCounts.entrySet())
                {
                    int accepted = entry.getValue()[0];
                    int rejected = entry.getValue()[1];

                    if(accepted > 0)
                    {
                        table.row(entry.getKey(), "Allowed", accepted < Integer.MAX_VALUE ? accepted : ">Max value");
                    }
                    else
                    {
                        table.row(entry.getKey(), "Rejected", rejected < Integer.MAX_VALUE ? rejected : ">Max value");
                    }
                }
            }
        }

        return summary.toString();
    }

    /**
     * Shows a station alert page in the Events tab: one event per page recording, updated when dispatch sends the page
     * again and when the recording is saved.
     */
    private void processStationAlert(StationAlertMessage message)
    {
        if(message.getState() == StationAlertMessage.State.DETECTED)
        {
            mStationAlertPageCount++;

            if(mPageEvent == null || !message.getFileName().equals(mPageEventFileName))
            {
                List<Identifier> identifiers = new ArrayList<>(getIdentifierCollection().getIdentifiers());
                identifiers.add(mTalkgroupIdentifier);
                mPageEvent = DecodeEvent.builder(DecodeEventType.PAGE, message.getTimestamp())
                    .channel(getChannelDescriptor())
                    .details(message.getDetails())
                    .identifiers(new IdentifierCollection(identifiers))
                    .protocol(Protocol.NBFM)
                    .build();
                mPageEventFileName = message.getFileName();
            }
            else
            {
                mPageEvent.setDetails(message.getDetails());
                mPageEvent.update(message.getTimestamp());
            }

            broadcast(mPageEvent);
        }
        else if(mPageEvent != null && message.getFileName().equals(mPageEventFileName))
        {
            mPageEvent.setDetails(message.getDetails());
            mPageEvent.end(message.getTimestamp());
            broadcast(mPageEvent);
            mPageEvent = null;
            mPageEventFileName = null;
        }
    }

    /**
     * Shows a tone out that isn't this channel's page in the Events tab.  The same tone out sent again in the same
     * transmission updates its event.
     */
    private void processToneOut(StationAlertToneOutMessage message)
    {
        StationAlertToneTracker.ToneOut toneOut = message.getToneOut();
        mStationAlertToneOutCount++;

        if(mToneOutEvent != null && toneOut.sameTones(mToneOut) &&
            toneOut.first().transmission().equals(mToneOut.first().transmission()))
        {
            mToneOutCount++;
            mToneOutEvent.setDetails(message.getDetails(mToneOutCount));
            mToneOutEvent.end(toneOut.second().time() + Math.round(toneOut.second().seconds() * 1000));
        }
        else
        {
            mToneOutCount = 1;
            List<Identifier> identifiers = new ArrayList<>(getIdentifierCollection().getIdentifiers());
            identifiers.add(mTalkgroupIdentifier);
            mToneOutEvent = DecodeEvent.builder(DecodeEventType.PAGE, message.getTimestamp())
                .channel(getChannelDescriptor())
                .details(message.getDetails(1))
                .identifiers(new IdentifierCollection(identifiers))
                .protocol(Protocol.NBFM)
                .build();
            mToneOutEvent.end(toneOut.second().time() + Math.round(toneOut.second().seconds() * 1000));
        }

        mToneOut = toneOut;
        broadcast(mToneOutEvent);
    }

    /**
     * Listener for IMessages originating in NBFM decoder. If the squelch decoders are enabled,
     * the message contains information on decoded squelch code (CTCSS/DCS) which is added to the
     * identifier collection. A tally is collected for codes accepted and rejected for use
     * in getActivitySummary.
     *
     */
    @Override
    public void receive(IMessage message)
    {
        if(message instanceof CTCSSMessage ctcssMessage)
        {
            getIdentifierCollection().update(ctcssMessage.getIdentifiers());
            if (ctcssMessage.getCodeState() != null)
            {
                switch (ctcssMessage.getCodeState())
                {
                    case ACCEPTED -> setAcceptedCTCSS(ctcssMessage.getCTCSSCode());
                    case REJECTED -> setRejectedCTCSS(ctcssMessage.getCTCSSCode());
                    case LOST -> setToneLost();
                }
            }
        }
        if(message instanceof DCSMessage dcsMessage)
        {
            getIdentifierCollection().update(dcsMessage.getIdentifiers());
            if (dcsMessage.getCodeState() != null)
            {
                switch (dcsMessage.getCodeState())
                {
                    case ACCEPTED -> setAcceptedDCS(dcsMessage.getDCSCode());
                    case REJECTED -> setRejectedDCS(dcsMessage.getDCSCode());
                    case LOST -> setToneLost();
                }
            }
        }
        if(message instanceof StationAlertMessage stationAlertMessage)
        {
            processStationAlert(stationAlertMessage);
        }
        if(message instanceof StationAlertToneOutMessage toneOutMessage)
        {
            processToneOut(toneOutMessage);
        }
    }
}
