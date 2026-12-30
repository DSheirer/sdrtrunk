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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.tetra.identifier.TetraRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.identifier.TetraTalkgroupIdentifier;
import io.github.dsheirer.module.decode.tetra.message.TetraAddress;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.TetraMessageFactory;
import io.github.dsheirer.module.decode.tetra.message.cmce.DSetup;
import io.github.dsheirer.module.decode.tetra.message.cmce.DTxGranted;
import io.github.dsheirer.module.decode.tetra.message.mac.MacTraffic;
import io.github.dsheirer.module.decode.tetra.phy.TetraLogicalChannel;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Calls whose first call setup wasn't received: the called address is a talkgroup only when it's known to be one, so
 * that a private call isn't reported (and streamed) as a group call to the called radio's ID.
 */
public class TetraMissedSetupTest
{
    private static final int TIMESLOT = 2;
    private static final int USAGE_MARKER = 10;
    private static final int CALL = 99;
    private static final int CALLED = 5_004_001;
    private static final int CALLER = 5_004_002;
    private static final int TRAFFIC = (2 << 12) | (USAGE_MARKER << 6);
    private static final int GROUP_SPEECH = 0x04;
    private static final int PRIVATE_SPEECH = 0x00;

    private final TetraNetworkState mNetworkState = new TetraNetworkState();
    private final TetraDecoderState mDecoderState = new TetraDecoderState(TIMESLOT, mNetworkState);
    private final List<IDecodeEvent> mEvents = new ArrayList<>();
    private long mTimestamp = 1_000_000;
    private int mFrame;

    public TetraMissedSetupTest()
    {
        mDecoderState.addDecodeEventListener(mEvents::add);
        mDecoderState.start();
    }

    private void receive(IMessage message)
    {
        mDecoderState.receive(message);
    }

    private TetraContext context(TetraAddress address)
    {
        return new TetraContext(mTimestamp, TIMESLOT, mFrame, 1, TetraLogicalChannel.SCH_F, address, 0);
    }

    private TetraContext toCalled()
    {
        return context(new TetraAddress(TetraAddress.AddressType.SSI_AND_USAGE_MARKER, CALLED, -1, USAGE_MARKER));
    }

    /**
     * D-TX GRANTED to the called address, naming the caller as the transmitting radio
     */
    private void transmissionGranted()
    {
        receive(new DTxGranted(new TetraBits().add(11, 5).add(CALL, 14).add(0, 2).add(0, 1).add(0, 1).add(0, 1)
            .add(1, 1).add(0, 1).add(1, 1).add(1, 2).add(CALLER, 24).add(0, 1).message(), toCalled()));
    }

    private void setup(int basicServiceInformation)
    {
        receive(new DSetup(new TetraBits().add(7, 5).add(CALL, 14).add(3, 4).add(0, 2).add(basicServiceInformation, 8)
            .add(1, 2).add(0, 1).add(0, 4).add(1, 1).add(0, 2).add(1, 1).add(1, 2).add(CALLER, 24).add(0, 1)
            .message(), toCalled()));
    }

    private void traffic(int frames)
    {
        for(int x = 0; x < frames; x++)
        {
            mFrame = mFrame % 17 + 1;
            mTimestamp += 57;

            if(x == 0)
            {
                receive(TetraMessageFactory.createAccessAssign(new TetraBits().add(TRAFFIC, 14).message(),
                    context(TetraAddress.NONE)));
            }

            receive(new MacTraffic(new CorrectedBinaryMessage(432), context(TetraAddress.NONE), false, new float[432]));
        }
    }

    /**
     * Asserts the current call's type, and its one TO identifier
     */
    private void assertCall(DecodeEventType type, boolean group)
    {
        IDecodeEvent event = mEvents.getLast();
        assertEquals(type, event.getEventType(), mEvents.toString());
        List<Identifier> to = event.getIdentifierCollection().getIdentifiers(Role.TO);
        assertEquals(1, to.size(), to.toString());
        assertEquals(CALLED, to.getFirst().getValue());
        assertTrue(group ? to.getFirst() instanceof TetraTalkgroupIdentifier :
            to.getFirst() instanceof TetraRadioIdentifier, to.toString());
    }

    @Test
    void calledRadioIsNotATalkgroup()
    {
        transmissionGranted();
        traffic(4);
        assertCall(DecodeEventType.CALL_UNIT_TO_UNIT, false);
        //Late entry agrees
        setup(PRIVATE_SPEECH);
        traffic(2);
        assertCall(DecodeEventType.CALL_UNIT_TO_UNIT, false);
    }

    @Test
    void knownGroupIsAGroupCall()
    {
        mNetworkState.addGroup(CALLED);
        transmissionGranted();
        traffic(4);
        assertCall(DecodeEventType.CALL_GROUP, true);
    }

    @Test
    void lateEntrySetupCorrectsAnUnknownGroupDuringTheCall()
    {
        transmissionGranted();
        traffic(4);
        assertCall(DecodeEventType.CALL_UNIT_TO_UNIT, false);
        setup(GROUP_SPEECH);
        traffic(2);
        assertCall(DecodeEventType.CALL_GROUP, true);
    }
}
