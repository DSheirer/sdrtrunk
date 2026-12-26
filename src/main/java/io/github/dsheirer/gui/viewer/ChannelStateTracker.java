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

package io.github.dsheirer.gui.viewer;

import io.github.dsheirer.channel.state.ChangeChannelTimeoutEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.MultiChannelState;
import io.github.dsheirer.channel.state.SingleChannelState;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.channel.state.StateMachine;
import io.github.dsheirer.sample.Listener;
import java.util.EnumSet;
import java.util.Map;
import java.util.TreeMap;

/**
 * Tracks the channel state of a recording's messages for a message viewer the way the channel state does for a
 * running (standard, non-traffic) channel, so that the viewer shows the state that the Now Playing view would show.
 * The decoder state events are applied to the same state machines with the same fade and reset timing, run on the
 * message timestamps instead of the system clock.
 *
 * The single channel mode follows SingleChannelState and the multiple timeslot mode follows MultiChannelState.  The
 * viewer doesn't send the reset request that SingleChannelState sends to the decoder state when the channel goes idle.
 */
public class ChannelStateTracker implements Listener<DecoderStateEvent>
{
    private final boolean mMultiChannel;
    private final EnumSet<State> mActiveStates;
    private final Map<Integer,StateMachine> mStateMachines = new TreeMap<>();
    private long mTimestamp;

    private ChannelStateTracker(boolean multiChannel, int... timeslots)
    {
        mMultiChannel = multiChannel;
        mActiveStates = multiChannel ? State.MULTI_CHANNEL_ACTIVE_STATES : State.SINGLE_CHANNEL_ACTIVE_STATES;

        for(int timeslot: timeslots)
        {
            StateMachine stateMachine = new StateMachine(timeslot, mActiveStates);
            stateMachine.setClock(() -> mTimestamp);
            stateMachine.setEndTimeoutBufferMilliseconds(multiChannel ? MultiChannelState.RESET_TIMEOUT_DELAY :
                SingleChannelState.RESET_TIMEOUT_DELAY);
            stateMachine.setFadeTimeoutBufferMilliseconds(multiChannel ? MultiChannelState.FADE_TIMEOUT_DELAY :
                SingleChannelState.FADE_TIMEOUT_DELAY);
            stateMachine.addListener((state, ts) -> {
                //A standard channel resets after a teardown, and then it's idle
                if(state == State.TEARDOWN)
                {
                    stateMachine.setState(State.RESET);
                }
                else if(state == State.RESET)
                {
                    stateMachine.setState(State.IDLE);
                }
            });
            mStateMachines.put(timeslot, stateMachine);
        }
    }

    /**
     * Creates a tracker for a single channel (ie P25 Phase 1, NXDN), as SingleChannelState
     */
    public static ChannelStateTracker singleChannel()
    {
        return new ChannelStateTracker(false, 0);
    }

    /**
     * Creates a tracker for a channel with timeslots (ie DMR, P25 Phase 2, TETRA), as MultiChannelState
     * @param timeslots of the channel
     */
    public static ChannelStateTracker multiChannel(int... timeslots)
    {
        return new ChannelStateTracker(true, timeslots);
    }

    /**
     * Advances the clock to the timestamp of the next message and fades or resets the states that weren't refreshed
     * in time, as the channel's processing chain heartbeat does.  Call this before the message is sent to the decoder
     * state(s).
     * @param timestamp of the next message
     */
    public void update(long timestamp)
    {
        //Some messages are stamped when they're assembled, so the clock never runs backwards
        mTimestamp = Math.max(mTimestamp, timestamp);

        for(StateMachine stateMachine: mStateMachines.values())
        {
            stateMachine.checkState();
        }
    }

    /**
     * Channel state of a timeslot
     * @param timeslot of the message, ignored for a single channel
     * @return state, or null when the timeslot isn't tracked
     */
    public State getState(int timeslot)
    {
        StateMachine stateMachine = mMultiChannel ? mStateMachines.get(timeslot) : mStateMachines.get(0);
        return stateMachine != null ? stateMachine.getState() : null;
    }

    /**
     * Applies a decoder state event as the channel state does
     */
    @Override
    public void receive(DecoderStateEvent event)
    {
        StateMachine stateMachine = mMultiChannel ? mStateMachines.get(event.getTimeslot()) : mStateMachines.get(0);

        if(stateMachine == null)
        {
            return;
        }

        switch(event.getEvent())
        {
            case REQUEST_CHANGE_CALL_TIMEOUT ->
            {
                if(event instanceof ChangeChannelTimeoutEvent timeout)
                {
                    stateMachine.setFadeTimeoutBufferMilliseconds(timeout.getCallTimeoutMilliseconds());
                }
            }
            case CONTINUATION, DECODE, START ->
            {
                if(mActiveStates.contains(event.getState()))
                {
                    stateMachine.setState(event.getState());
                }
            }
            //A single channel fades when its decoder state ends, while a timeslot takes the state of the event
            case END -> stateMachine.setState(mMultiChannel ? event.getState() : State.FADE);
            default -> {}
        }
    }
}
