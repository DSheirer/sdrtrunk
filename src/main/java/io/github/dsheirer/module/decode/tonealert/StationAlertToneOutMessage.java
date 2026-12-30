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

import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.message.Message;
import io.github.dsheirer.protocol.Protocol;

import java.util.Collections;
import java.util.List;

/**
 * Tone out heard on a station alert channel that isn't the channel's page, from the NBFM decoder to the channel
 * decoder state for the Events tab.
 */
public class StationAlertToneOutMessage extends Message
{
    private final StationAlertToneTracker.ToneOut mToneOut;
    private final Protocol mProtocol;
    private final int mTimeslot;

    public StationAlertToneOutMessage(StationAlertToneTracker.ToneOut toneOut)
    {
        this(toneOut, Protocol.NBFM, 0);
    }

    public StationAlertToneOutMessage(StationAlertToneTracker.ToneOut toneOut, Protocol protocol, int timeslot)
    {
        super(toneOut.time());
        mToneOut = toneOut;
        mProtocol = protocol != null ? protocol : Protocol.NBFM;
        mTimeslot = timeslot;
    }

    public StationAlertToneTracker.ToneOut getToneOut()
    {
        return mToneOut;
    }

    /**
     * Details for the Events tab.
     * @param count of times the tone out was sent in the transmission
     */
    public String getDetails(int count)
    {
        StationAlertLog.Tone first = mToneOut.first();
        StationAlertLog.Tone second = mToneOut.second();
        StringBuilder sb = new StringBuilder(String.format("Tone out %.1f Hz %.1f s / %.1f Hz %.1f s",
            first.frequency(), first.seconds(), second.frequency(), second.seconds()));

        if(count > 1)
        {
            sb.append(" x").append(count);
        }

        sb.append(mToneOut.ourTones() ? " - our tones, no alert" : " - not our tones");

        //The file name keeps the details of each tone out unique for the decode event duplicate detector
        if(!first.transmission().isEmpty())
        {
            sb.append(" - ").append(first.transmission());
        }

        return sb.toString();
    }

    @Override
    public String toString()
    {
        return "STATION ALERT TONE OUT " + getDetails(1);
    }

    @Override
    public boolean isValid()
    {
        return true;
    }

    @Override
    public Protocol getProtocol()
    {
        return mProtocol;
    }

    @Override
    public int getTimeslot()
    {
        return mTimeslot;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }
}
