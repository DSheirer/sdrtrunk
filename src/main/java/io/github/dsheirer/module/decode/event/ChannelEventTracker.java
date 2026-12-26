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

package io.github.dsheirer.module.decode.event;

import io.github.dsheirer.channel.IChannelDescriptor;
import io.github.dsheirer.health.CallOutcome;
import io.github.dsheirer.health.CallTally;
import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.identifier.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Base channel event tracker
 * @param <T> type of decode event being tracked.
 */
public abstract class ChannelEventTracker<T extends DecodeEvent>
{
    private static final Logger LOGGER = LoggerFactory.getLogger(ChannelEventTracker.class);
    private static final long STALE_EVENT_THRESHOLD_MS = 3000;
    private static final long MAX_TDMA_DATA_CHANNEL_EVENT_DURATION_MS = 15000;
    private boolean mStarted = false;
    private boolean mComplete = false;
    private final T mEvent;
    private CallOutcome mCallOutcome;

    /**
     * Constructs an instance
     * @param event to be tracked
     */
    public ChannelEventTracker(T event)
    {
        mEvent = event;
    }

    /**
     * Access the underlying traffic channel event that is being tracked.
     *
     * @return event.
     */
    public T getEvent()
    {
        return mEvent;
    }

    /**
     * Indicates if this event is stale relative to the provided timestamp.  Staleness is determined by the time delta
     * between the event's end time and timestamp argument.
     *
     * @param timestamp to check for staleness
     * @return true if the delta time exceeds a threshold.
     */
    public boolean isStale(long timestamp)
    {
        if(getEvent().getTimeEnd() > 0)
        {
            return timestamp - getEvent().getTimeEnd() > STALE_EVENT_THRESHOLD_MS;
        }

        return timestamp - getEvent().getTimeStart() > STALE_EVENT_THRESHOLD_MS;
    }

    /**
     * Indicates if the data channel duration exceeds the threshold (15 seconds)
     */
    public boolean exceedsMaxDataDuration()
    {
        return getEvent().getDuration() > MAX_TDMA_DATA_CHANNEL_EVENT_DURATION_MS;
    }

    /**
     * Adds the identifier to the tracked event if the event's identifier collection does not already have it.
     *
     * @param identifier to add
     */
    public void addIdentifierIfMissing(Identifier identifier)
    {
        if(identifier != null && !getEvent().getIdentifierCollection().hasIdentifier(identifier))
        {
            MutableIdentifierCollection mic = new MutableIdentifierCollection(getEvent().getIdentifierCollection().getIdentifiers());
            mic.update(identifier);
            getEvent().setIdentifierCollection(mic);
        }
    }

    /**
     * Adds the additional details to the tracked event if the current event details are null or if they do not contain
     * the additional details.
     *
     * @param additionalDetails for the event
     */
    public void addDetailsIfMissing(String additionalDetails)
    {
        if(additionalDetails != null && !additionalDetails.isEmpty())
        {
            if(getEvent().getDetails() == null)
            {
                getEvent().setDetails(additionalDetails);
            }
            else if(!getEvent().getDetails().endsWith(additionalDetails))
            {
                getEvent().setDetails(getEvent().getDetails() + " " + additionalDetails);
            }
        }
    }

    /**
     * Compares the TO role identifier(s) from the tracked event and the identifier collection argument for equality
     * and also checks this event for staleness.
     *
     * @param toCompare containing a TO identifier
     * @param timestamp to check for staleness
     * @return true if both collections contain a TO identifier and the TO identifiers are the same value
     */
    public boolean isSameCallCheckingToOnly(IdentifierCollection toCompare, long timestamp)
    {
        Identifier currentTO = getEvent().getIdentifierCollection().getToIdentifier();
        Identifier nextTO = toCompare.getToIdentifier();
        return currentTO != null && currentTO.equals(nextTO) && !isDifferentAnyRadio(toCompare) && !isStale(timestamp);
    }

    /**
     * Indicates if the tracked event and the identifier collection argument each have a radio with role ANY and the
     * two radios are different.  A telephone interconnect call carries the radio as the "Source/Target Address" (role
     * ANY) and the same TO identifier for every call, so the radio is what tells one interconnect call from another.
     *
     * @param toCompare against the current event's role ANY radio
     * @return true if both have a role ANY radio and they are different
     */
    private boolean isDifferentAnyRadio(IdentifierCollection toCompare)
    {
        Identifier current = getEvent().getIdentifierCollection().getIdentifier(IdentifierClass.USER, Form.RADIO, Role.ANY);
        Identifier next = toCompare.getIdentifier(IdentifierClass.USER, Form.RADIO, Role.ANY);
        return current != null && next != null && !current.equals(next);
    }

    /**
     * Indicates if the tracked event from identifier is non null and that it is different to the from argument.
     *
     * @param fromToCompare against the current event from identifier.
     * @return true if they are different.
     */
    public boolean isDifferentTalker(Identifier fromToCompare)
    {
        if(fromToCompare == null)
        {
            return false;
        }

        Identifier fromCurrent = getEvent().getIdentifierCollection().getFromIdentifier();
        return fromCurrent != null && !isSameTalker(fromCurrent, fromToCompare);
    }

    /**
     * Indicates if the two FROM identifiers are the same talker.  A radio with role ANY (eg a telephone interconnect
     * call's "Source/Target Address") is the same talker as the same radio with role FROM.
     */
    private static boolean isSameTalker(Identifier a, Identifier b)
    {
        if(a.equals(b))
        {
            return true;
        }

        return b != null && a.getForm() == Form.RADIO && b.getForm() == Form.RADIO &&
            (a.getRole() == Role.ANY || b.getRole() == Role.ANY) && a.getValue().equals(b.getValue());
    }


    /**
     * Checks the call for staleness and verifies that the call event TO identifier is equal to the TO identifier
     * in the provided identifier collection.
     *
     * @param toCompareIC containing a TO and optionally a FROM identifier to compare.
     * @param timestamp to check for staleness
     * @return true if the call identifiers are the same and the call is not stale.
     */
    public boolean isSameCallCheckingToAndFrom(IdentifierCollection toCompareIC, long timestamp)
    {
        if(!isStale(timestamp))
        {
            Identifier currentTO = getEvent().getIdentifierCollection().getToIdentifier();
            Identifier nextTO = toCompareIC.getToIdentifier();

            if(currentTO != null && currentTO.equals(nextTO) && !isDifferentAnyRadio(toCompareIC))
            {
                Identifier existingFROM = getEvent().getIdentifierCollection().getFromIdentifier();

                //If the FROM identifier hasn't yet been established, then this is the same call.  We also ignore the
                //talker alias as a call identifier since on L3Harris systems they can transmit the talker alias before
                //they transmit the radio ID.
                if(existingFROM == null || existingFROM.getForm() == Form.TALKER_ALIAS)
                {
                    return true;
                }

                Identifier nextFROM = toCompareIC.getFromIdentifier();

                //Sometime the GROUP_VOICE_CHANNEL_USER has a zero valued FROM address which is not valid, so if the
                //nextFROM is null, we consider the call to be the same.  Likewise, if the nextFROM is a talker alias,
                //that's also the same call.
                if(nextFROM == null || (nextFROM != null && nextFROM.getForm() == Form.TALKER_ALIAS))
                {
                    return true;
                }

                return isSameTalker(existingFROM, nextFROM);
            }
        }

        return false;
    }

    /**
     * Indicates if the event has been marked as complete by traffic channel signalling.
     *
     * @return complete status.
     */
    public boolean isComplete()
    {
        return mComplete;
    }

    /**
     * Indicates if the event has been marked as started by the traffic channel for HDU or LDU signalling.
     *
     * @return started status.
     */
    public boolean isStarted()
    {
        return mStarted;
    }

    /**
     * Updates the event duration using signalling from the control channel.
     *
     * Note: once the traffic channel starts updating the event timing, attempts to update timing from the control
     * channel are ignored.
     *
     * @param timestamp to use as the current end timestamp for the event.
     * @return true if the timestamp was updated.
     */
    public boolean updateDurationControl(long timestamp)
    {
        if(!isStarted())
        {
            getEvent().update(timestamp);
            return true;
        }

        return false;
    }

    /**
     * Updates the event duration using signalling from the traffic channel.
     *
     * Note: once the event is being updated from the traffic channel, any attempts to update from the control channel
     * are ignored.
     *
     * @param timestamp to assign.
     */
    public void updateDurationTraffic(long timestamp)
    {
        if(!isComplete())
        {
            mStarted = true;
            getEvent().update(timestamp);
        }
        else
        {
            LOGGER.warn("Attempt to update event call event duration from traffic channel against an event that is marked as complete");
        }
    }

    /**
     * Mark the event as complete and assign final end timestamp to the event.
     *
     * Note: further attempts to complete an already complete event are ignored.
     *
     * @param timestamp to assign.
     * @return true if the timestamp was updated
     */
    public boolean completeTraffic(long timestamp)
    {
        if(!isComplete())
        {
            mComplete = true;
            getEvent().end(timestamp);
            return true;
        }

        return false;
    }

    /**
     * Updates the details for the tracked event.
     *
     * @param details to update
     */
    public void setDetails(String details)
    {
        getEvent().setDetails(details);
    }

    /**
     * Prefixes the details the current event details text
     * @param details to prefix
     */
    public void prefixDetails(String details)
    {
        if(getEvent().getDetails() == null)
        {
            getEvent().setDetails(details);
        }
        else
        {
            if(!getEvent().getDetails().contains(details))
            {
                getEvent().setDetails(details + " " + getEvent().getDetails());
            }
        }
    }

    /**
     * Adds the details to the end of the existing event text or sets the event details.
     */
    public void addDetails(String details)
    {
        if(getEvent().getDetails() == null)
        {
            getEvent().setDetails(details);
        }
        else
        {
            if(!getEvent().getDetails().contains(details))
            {
                getEvent().setDetails(getEvent().getDetails() + " " + details);
            }
        }
    }

    /**
     * Updates the channel descriptor for the tracked event.
     *
     * @param channelDescriptor to update.
     */
    public void addChannelDescriptorIfMissing(IChannelDescriptor channelDescriptor)
    {
        if(channelDescriptor != null && getEvent().getChannelDescriptor() == null)
        {
            getEvent().setChannelDescriptor(channelDescriptor);
        }
    }

    /**
     * What became of this call so far, for node health reports, or null when it isn't counted.
     */
    public CallOutcome getCallOutcome()
    {
        return mCallOutcome;
    }

    /**
     * Counts this call in a control channel's call totals (node health reports), as it stands now: the first time
     * as a call started, and each time after as a change of outcome, so the call is counted once, by what finally
     * became of it.
     * @param tally of the control channel, or null to do nothing
     * @param outcome of the call now
     */
    public void tally(CallTally tally, CallOutcome outcome)
    {
        if(tally != null && outcome != null && outcome != mCallOutcome)
        {
            tally.count(mCallOutcome, outcome);
            mCallOutcome = outcome;
        }
    }
}
