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

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.MultiChannelState;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.channel.state.StateMachine;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraAddress;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.TetraMessageFactory;
import io.github.dsheirer.module.decode.tetra.message.mac.AccessAssign;
import io.github.dsheirer.module.decode.tetra.message.mac.MacTraffic;
import io.github.dsheirer.module.decode.tetra.phy.TetraLogicalChannel;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Timeslot state from the ACCESS-ASSIGN downlink usage marker, run through a channel state machine the way the
 * channel's MultiChannelState applies decoder state events, so that the test sees the state that the user sees.
 */
public class TetraDecoderStateRoleTest
{
    private static final int TIMESLOT = 2;
    private static final int USAGE_MARKER = 10;
    private static final long FRAME_MILLIS = 57;
    //ACCESS-ASSIGN for frames 1-17: header (2 bits), field 1 (6 bits), field 2 (6 bits)
    private static final int COMMON_CONTROL = 0;
    private static final int UNALLOCATED = 2 << 12;
    private static final int ASSIGNED_CONTROL = (2 << 12) | (AccessAssign.USAGE_ASSIGNED_CONTROL << 6);
    private static final int TRAFFIC = (2 << 12) | (USAGE_MARKER << 6);
    private static final String SYSINFO = new TetraBits().add(2, 2).add(0, 2).add(466, 12).add(4, 4).add(3, 2)
        .pad(124);

    private final TetraDecoderState mDecoderState = new TetraDecoderState(TIMESLOT, new TetraNetworkState());
    private final StateMachine mStateMachine = new StateMachine(TIMESLOT, State.MULTI_CHANNEL_ACTIVE_STATES);
    private final List<State> mStates = new ArrayList<>();
    private long mTimestamp = 1_000_000;
    private int mFrame;

    public TetraDecoderStateRoleTest()
    {
        mStateMachine.setClock(() -> mTimestamp);
        mStateMachine.setEndTimeoutBufferMilliseconds(MultiChannelState.RESET_TIMEOUT_DELAY);
        mStateMachine.setFadeTimeoutBufferMilliseconds(MultiChannelState.FADE_TIMEOUT_DELAY);
        mStateMachine.addListener((state, timeslot) -> mStates.add(state));
        mDecoderState.setDecoderStateListener(this::apply);
        mDecoderState.start();
    }

    /**
     * Applies a decoder state event as MultiChannelState does
     */
    private void apply(DecoderStateEvent event)
    {
        switch(event.getEvent())
        {
            case CONTINUATION, DECODE, START ->
            {
                if(State.MULTI_CHANNEL_ACTIVE_STATES.contains(event.getState()))
                {
                    mStateMachine.setState(event.getState());
                }
            }
            case END -> mStateMachine.setState(event.getState());
            default -> {}
        }
    }

    /**
     * Starts the next frame (1-17) with its access assignment, when it's given
     * @param accessAssign bits, or null for a frame whose access assignment didn't change
     */
    private void frame(Integer accessAssign)
    {
        mFrame = mFrame % 17 + 1;
        mTimestamp += FRAME_MILLIS;
        mStateMachine.checkState();

        if(accessAssign != null)
        {
            receive(TetraMessageFactory.createAccessAssign(bits(accessAssign, 14), context(0)));
        }
    }

    private void sysinfo()
    {
        receive(TetraMessageFactory.createDownlinkMac(CorrectedBinaryMessage.load(SYSINFO), context(0), false));
    }

    private void traffic()
    {
        receive(new MacTraffic(new CorrectedBinaryMessage(432), context(0), false, new float[432]));
    }

    /**
     * Encrypted (air interface encryption) MAC-RESOURCE addressed to a group with the usage marker
     */
    private void encryptedResource()
    {
        String resource = new TetraBits().add(0, 2).add(0, 1).add(0, 1).add(1, 2).add(0, 1).add(7, 6).add(6, 3)
            .add(1234, 24).add(USAGE_MARKER, 6).add(0, 3).pad(268);
        receive(TetraMessageFactory.createDownlinkMac(CorrectedBinaryMessage.load(resource), context(0), false));
    }

    private void receive(IMessage message)
    {
        mDecoderState.receive(message);
    }

    private TetraContext context(int encryption)
    {
        return new TetraContext(mTimestamp, TIMESLOT, mFrame, 1, TetraLogicalChannel.SCH_F, TetraAddress.NONE,
            encryption);
    }

    private static CorrectedBinaryMessage bits(int value, int width)
    {
        return new TetraBits().add(value, width).message();
    }

    @Test
    void controlChangesToCallAndBackWithoutFading()
    {
        frame(ASSIGNED_CONTROL);
        sysinfo();
        frame(null);
        sysinfo();
        assertEquals(State.CONTROL, mStateMachine.getState());

        frame(TRAFFIC);
        traffic();

        for(int x = 0; x < 4; x++)
        {
            frame(null);
            traffic();
        }

        //The call is confirmed by traffic in the next frame, well before CONTROL would fade
        assertEquals(State.CALL, mStateMachine.getState(), mStates.toString());

        frame(ASSIGNED_CONTROL);
        sysinfo();
        assertEquals(State.CONTROL, mStateMachine.getState(), mStates.toString());
        assertFalse(mStates.contains(State.FADE), mStates.toString());
        //CONTROL needs the IDLE step to change to CALL, but CALL can change to CONTROL
        assertEquals(List.of(State.CONTROL, State.IDLE, State.CALL, State.CONTROL), mStates);
    }

    @Test
    void encryptedCallChangesToControlWithoutFading()
    {
        frame(ASSIGNED_CONTROL);
        sysinfo();
        encryptedResource();
        frame(TRAFFIC);
        traffic();

        for(int x = 0; x < 4; x++)
        {
            frame(null);
            traffic();
        }

        assertEquals(State.ENCRYPTED, mStateMachine.getState(), mStates.toString());
        int encrypted = mStates.size();

        frame(ASSIGNED_CONTROL);
        sysinfo();
        assertEquals(State.CONTROL, mStateMachine.getState(), mStates.toString());
        assertFalse(mStates.contains(State.FADE), mStates.toString());
        //ENCRYPTED changes to CONTROL through IDLE
        assertEquals(List.of(State.IDLE, State.CONTROL), mStates.subList(encrypted, mStates.size()));
    }

    @Test
    void singleFrameChangeFromCommonControlIsIgnored()
    {
        frame(COMMON_CONTROL);
        sysinfo();
        frame(null);
        sysinfo();

        //A reception error marks one frame unallocated, and the next frame's access assignment changes it back
        frame(UNALLOCATED);
        sysinfo();
        frame(COMMON_CONTROL);
        sysinfo();
        frame(null);
        sysinfo();
        assertEquals(List.of(State.CONTROL), mStates);

        //A change that a later frame confirms is applied
        frame(UNALLOCATED);
        sysinfo();
        assertEquals(State.CONTROL, mStateMachine.getState());
        frame(null);
        sysinfo();
        assertEquals(State.ACTIVE, mStateMachine.getState(), mStates.toString());
        assertTrue(mStates.containsAll(List.of(State.IDLE, State.ACTIVE)), mStates.toString());
    }
}
