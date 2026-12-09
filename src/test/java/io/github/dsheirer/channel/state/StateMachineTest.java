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

package io.github.dsheirer.channel.state;

import io.github.dsheirer.controller.channel.Channel;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class StateMachineTest
{
    private long mTime = 1_000_000;
    private final List<State> mStates = new ArrayList<>();

    /**
     * Creates a timeslot state machine that resets after a teardown, as MultiChannelState does for a standard channel
     */
    private StateMachine create(Channel.ChannelType channelType)
    {
        StateMachine stateMachine = new StateMachine(1, State.MULTI_CHANNEL_ACTIVE_STATES);
        stateMachine.setClock(() -> mTime);
        stateMachine.setChannelType(channelType);
        stateMachine.setEndTimeoutBufferMilliseconds(MultiChannelState.RESET_TIMEOUT_DELAY);
        stateMachine.setFadeTimeoutBufferMilliseconds(MultiChannelState.FADE_TIMEOUT_DELAY);
        stateMachine.addListener((state, timeslot) -> {
            mStates.add(state);

            if(channelType == Channel.ChannelType.STANDARD)
            {
                if(state == State.TEARDOWN)
                {
                    stateMachine.setState(State.RESET);
                }
                else if(state == State.RESET)
                {
                    stateMachine.setState(State.IDLE);
                }
            }
        });
        return stateMachine;
    }

    /**
     * Advances the clock in heartbeat steps, checking the state at each step
     */
    private void advance(StateMachine stateMachine, long millis)
    {
        for(long elapsed = 0; elapsed < millis; elapsed += 100)
        {
            mTime += 100;
            stateMachine.checkState();
        }
    }

    @Test
    void fadeLastsForTheEndTimeout()
    {
        StateMachine stateMachine = create(Channel.ChannelType.STANDARD);
        advance(stateMachine, 60_000);
        stateMachine.setState(State.CALL);
        advance(stateMachine, MultiChannelState.FADE_TIMEOUT_DELAY + 100);
        assertEquals(State.FADE, stateMachine.getState());

        //Fade is measured from the start of the fade, not from when the end timeout was configured
        advance(stateMachine, MultiChannelState.RESET_TIMEOUT_DELAY - 200);
        assertEquals(State.FADE, stateMachine.getState());
        advance(stateMachine, 300);
        assertEquals(State.IDLE, stateMachine.getState());
        assertEquals(List.of(State.CALL, State.FADE, State.TEARDOWN, State.RESET, State.IDLE), mStates);
    }

    @Test
    void idleStandardTimeslotDoesNotFade()
    {
        StateMachine stateMachine = create(Channel.ChannelType.STANDARD);
        advance(stateMachine, 60_000);
        assertEquals(State.IDLE, stateMachine.getState());
        assertEquals(List.of(), mStates);
    }

    @Test
    void idleTrafficTimeslotFadesToTeardown()
    {
        StateMachine stateMachine = create(Channel.ChannelType.TRAFFIC);
        advance(stateMachine, MultiChannelState.FADE_TIMEOUT_DELAY + MultiChannelState.RESET_TIMEOUT_DELAY + 200);
        assertEquals(State.TEARDOWN, stateMachine.getState());
        assertEquals(List.of(State.FADE, State.TEARDOWN), mStates);
    }
}
