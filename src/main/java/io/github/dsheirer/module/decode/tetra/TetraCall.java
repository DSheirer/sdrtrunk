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

package io.github.dsheirer.module.decode.tetra;

import io.github.dsheirer.module.decode.event.DecodeEventType;

/**
 * State of a call that is shared between the timeslot decoder states, since the call signalling arrives on the control
 * timeslot while the traffic is carried on an assigned timeslot.  The control channel and the traffic channels of a
 * site share the call, so the fields are visible across the channel processing threads.
 */
public class TetraCall
{
    private volatile int mCallIdentifier = -1;
    private volatile int mDestination;
    private volatile int mSource;
    //DMO: the source address is a pseudo SSI that the caller chose at random rather than its own ISSI
    private volatile boolean mPseudoSource;
    //True calling party identity from a DMO DM-INFO when the call's source address isn't the caller's own ISSI
    private volatile int mCallingPartySsi = -1;
    private volatile int mCallingPartyMcc;
    private volatile int mCallingPartyMnc;
    private volatile int mUsageMarker = -1;
    private volatile boolean mGroup = true;
    private volatile boolean mSpeech = true;
    private volatile boolean mEncrypted;
    private volatile long mLastActivity;
    private volatile TetraChannel mTrafficChannel;
    private volatile int mTrafficTimeslot;

    public TetraCall(long timestamp)
    {
        mLastActivity = timestamp;
    }

    public int getCallIdentifier()
    {
        return mCallIdentifier;
    }

    public void setCallIdentifier(int callIdentifier)
    {
        mCallIdentifier = callIdentifier;
    }

    /**
     * Called group or radio SSI, or zero if unknown
     */
    public int getDestination()
    {
        return mDestination;
    }

    public void setDestination(int destination)
    {
        mDestination = destination;
    }

    /**
     * Transmitting radio SSI, or zero if unknown
     */
    public int getSource()
    {
        return mSource;
    }

    public void setSource(int source)
    {
        mSource = source;
    }

    /**
     * Sets the true calling party identity (TPNI) that a DMO DM-INFO carries during a call
     */
    public void setCallingParty(int ssi, int mcc, int mnc)
    {
        mCallingPartySsi = ssi;
        mCallingPartyMcc = mcc;
        mCallingPartyMnc = mnc;
    }

    public boolean hasCallingParty()
    {
        return mCallingPartySsi >= 0;
    }

    /**
     * Indicates if the true calling party identity matches the stored one
     */
    public boolean isCallingParty(int ssi, int mcc, int mnc)
    {
        return mCallingPartySsi == ssi && mCallingPartyMcc == mcc && mCallingPartyMnc == mnc;
    }

    public int getCallingPartySsi()
    {
        return mCallingPartySsi;
    }

    public int getCallingPartyMcc()
    {
        return mCallingPartyMcc;
    }

    public int getCallingPartyMnc()
    {
        return mCallingPartyMnc;
    }

    public boolean isPseudoSource()
    {
        return mPseudoSource;
    }

    public void setPseudoSource(boolean pseudoSource)
    {
        mPseudoSource = pseudoSource;
    }

    public int getUsageMarker()
    {
        return mUsageMarker;
    }

    public void setUsageMarker(int usageMarker)
    {
        mUsageMarker = usageMarker;
    }

    public boolean isGroup()
    {
        return mGroup;
    }

    public void setGroup(boolean group)
    {
        mGroup = group;
    }

    /**
     * Indicates if the call is a speech call (TCH/S), or a circuit mode data call when false.  Calls are assumed to be
     * speech until the call setup indicates otherwise.
     */
    public boolean isSpeech()
    {
        return mSpeech;
    }

    public void setSpeech(boolean speech)
    {
        mSpeech = speech;
    }

    public boolean isEncrypted()
    {
        return mEncrypted;
    }

    public void setEncrypted(boolean encrypted)
    {
        mEncrypted = encrypted;
    }

    public long getLastActivity()
    {
        return mLastActivity;
    }

    public void touch(long timestamp)
    {
        mLastActivity = timestamp;
    }

    /**
     * Traffic carrier that the call was allocated to on another carrier than the control channel, or null
     */
    public TetraChannel getTrafficChannel()
    {
        return mTrafficChannel;
    }

    /**
     * Timeslot (1-4) of the traffic carrier that carries the call, or 0 when the call isn't on another carrier
     */
    public int getTrafficTimeslot()
    {
        return mTrafficTimeslot;
    }

    /**
     * Sets the traffic carrier and timeslot that the call was allocated to
     */
    public void setTrafficChannel(TetraChannel channel, int timeslot)
    {
        mTrafficChannel = channel;
        mTrafficTimeslot = timeslot;
    }

    /**
     * Decode event type for the call
     */
    public DecodeEventType getDecodeEventType()
    {
        if(!isSpeech())
        {
            return isEncrypted() ? DecodeEventType.DATA_CALL_ENCRYPTED : DecodeEventType.DATA_CALL;
        }

        if(isGroup())
        {
            return isEncrypted() ? DecodeEventType.CALL_GROUP_ENCRYPTED : DecodeEventType.CALL_GROUP;
        }

        return isEncrypted() ? DecodeEventType.CALL_UNIT_TO_UNIT_ENCRYPTED : DecodeEventType.CALL_UNIT_TO_UNIT;
    }
}
