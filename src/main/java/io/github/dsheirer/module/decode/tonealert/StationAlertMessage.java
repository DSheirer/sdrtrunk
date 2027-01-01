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
 * Station alert page detected or saved, from the NBFM decoder to the channel decoder state for the Events tab.
 */
public class StationAlertMessage extends Message
{
    public enum State {DETECTED, SAVED}

    private final State mState;
    private final String mTones;
    private final String mFileName;
    private final int mPages;
    private final double mSeconds;
    private final Protocol mProtocol;
    private final int mTimeslot;

    /**
     * Constructs an instance
     * @param timestamp of the detection or the save, in epoch milliseconds
     * @param state of the page
     * @param tones description
     * @param fileName of the page recording
     * @param pages detected in the recording
     * @param seconds of recording, when saved
     */
    public StationAlertMessage(long timestamp, State state, String tones, String fileName, int pages, double seconds)
    {
        this(timestamp, state, tones, fileName, pages, seconds, Protocol.NBFM, 0);
    }

    /**
     * Constructs an instance for a decoder other than NBFM.
     */
    public StationAlertMessage(long timestamp, State state, String tones, String fileName, int pages, double seconds,
                               Protocol protocol, int timeslot)
    {
        super(timestamp);
        mState = state;
        mTones = tones;
        mFileName = fileName;
        mPages = pages;
        mSeconds = seconds;
        mProtocol = protocol != null ? protocol : Protocol.NBFM;
        mTimeslot = timeslot;
    }

    public State getState()
    {
        return mState;
    }

    public String getFileName()
    {
        return mFileName;
    }

    public int getPages()
    {
        return mPages;
    }

    /**
     * Details for the Events tab.
     */
    public String getDetails()
    {
        StringBuilder sb = new StringBuilder(mTones != null && mTones.contains("Long tone") ? "Long tone page " :
            "Two-tone page ").append(mTones);

        if(mPages > 1)
        {
            sb.append(" x").append(mPages);
        }

        //The file name keeps the details of each page unique for the decode event duplicate detector
        sb.append(mState == State.SAVED ? " - saved " : " - recording ").append(mFileName);
        return sb.toString();
    }

    @Override
    public String toString()
    {
        return "STATION ALERT " + mState + " " + getDetails() +
            (mState == State.SAVED ? String.format(" %.1f s", mSeconds) : "");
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
