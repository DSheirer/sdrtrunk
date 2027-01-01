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
package io.github.dsheirer.module.decode.tonealert;

import io.github.dsheirer.channel.IChannelDescriptor;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.module.decode.event.ActivitySummary;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.protocol.Protocol;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Station alert page and tone-out events for a decoder state's Events tab.
 */
public class StationAlertEvents
{
    private final Protocol mProtocol;
    private DecodeEvent mPageEvent;
    private String mPageEventFileName;
    private int mPageCount;
    private DecodeEvent mToneOutEvent;
    private StationAlertToneTracker.ToneOut mToneOut;
    private int mToneOutRepeatCount;
    private int mToneOutCount;

    public StationAlertEvents(Protocol protocol)
    {
        mProtocol = protocol;
    }

    public int getPageCount()
    {
        return mPageCount;
    }

    public int getToneOutCount()
    {
        return mToneOutCount;
    }

    /**
     * Adds station alert counts to the activity summary.
     */
    public void addSummary(ActivitySummary summary)
    {
        StationAlertLog log = StationAlertLog.getDefault();
        summary.section("Station Alert");
        summary.field("Pages", mPageCount);
        summary.field("Other tone outs", mToneOutCount);
        summary.field("Recordings", log.getDirectory() + " (" + log.getRetentionHours() + " hours)");
    }

    /**
     * Shows a station alert page in the Events tab.
     */
    public void process(StationAlertMessage message, IChannelDescriptor channel, IdentifierCollection identifiers,
                        Consumer<IDecodeEvent> broadcast)
    {
        if(message.getState() == StationAlertMessage.State.DETECTED)
        {
            mPageCount++;

            if(mPageEvent == null || !message.getFileName().equals(mPageEventFileName))
            {
                mPageEvent = DecodeEvent.builder(DecodeEventType.PAGE, message.getTimestamp())
                    .channel(channel)
                    .details(message.getDetails())
                    .identifiers(copy(identifiers))
                    .protocol(mProtocol)
                    .build();
                mPageEventFileName = message.getFileName();
            }
            else
            {
                mPageEvent.setDetails(message.getDetails());
                mPageEvent.update(message.getTimestamp());
            }

            broadcast.accept(mPageEvent);
        }
        else if(mPageEvent != null && message.getFileName().equals(mPageEventFileName))
        {
            mPageEvent.setDetails(message.getDetails());
            mPageEvent.end(message.getTimestamp());
            broadcast.accept(mPageEvent);
            mPageEvent = null;
            mPageEventFileName = null;
        }
    }

    /**
     * Shows a tone out that isn't this channel's page in the Events tab.
     */
    public void process(StationAlertToneOutMessage message, IChannelDescriptor channel, IdentifierCollection identifiers,
                        Consumer<IDecodeEvent> broadcast)
    {
        StationAlertToneTracker.ToneOut toneOut = message.getToneOut();
        mToneOutCount++;

        if(mToneOutEvent != null && toneOut.sameTones(mToneOut) &&
            toneOut.first().transmission().equals(mToneOut.first().transmission()))
        {
            mToneOutRepeatCount++;
            mToneOutEvent.setDetails(message.getDetails(mToneOutRepeatCount));
            mToneOutEvent.end(toneOut.second().time() + Math.round(toneOut.second().seconds() * 1000));
        }
        else
        {
            mToneOutRepeatCount = 1;
            mToneOutEvent = DecodeEvent.builder(DecodeEventType.PAGE, message.getTimestamp())
                .channel(channel)
                .details(message.getDetails(1))
                .identifiers(copy(identifiers))
                .protocol(mProtocol)
                .build();
            mToneOutEvent.end(toneOut.second().time() + Math.round(toneOut.second().seconds() * 1000));
        }

        mToneOut = toneOut;
        broadcast.accept(mToneOutEvent);
    }

    private static IdentifierCollection copy(IdentifierCollection identifiers)
    {
        List<Identifier> copy = new ArrayList<>();

        if(identifiers != null)
        {
            copy.addAll(identifiers.getIdentifiers());
        }

        return new IdentifierCollection(copy);
    }
}
