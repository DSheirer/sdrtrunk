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

package io.github.dsheirer.module.decode.p25.phase1;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.identifier.radio.APCO25RadioIdentifier;
import io.github.dsheirer.module.decode.p25.identifier.telephone.APCO25TelephoneNumber;
import io.github.dsheirer.module.decode.p25.phase1.message.P25P1Message;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.standard.LCGroupVoiceChannelUser;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.standard.LCTelephoneInterconnectVoiceChannelUser;
import io.github.dsheirer.module.decode.p25.phase1.message.tdu.TDUMessage;
import io.github.dsheirer.protocol.Protocol;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A traffic channel that carries a telephone interconnect call before or after a group call: the previous call's
 * target (talkgroup, or "TEL:" and the interconnect radio) doesn't carry over to the next call.
 */
public class P25P1DecoderStateInterconnectTest
{
    private static final int NAC = 0x293;
    private static final int TALKGROUP = 100;
    private static final int RADIO_A = 1001;
    private static final int PHONE_RADIO = 0x123456;
    private P25P1DecoderState mDecoderState;
    private final MutableIdentifierCollection mIdentifiers = new MutableIdentifierCollection();
    private final List<IDecodeEvent> mEvents = new ArrayList<>();
    private long mTimestamp = 1_700_000_000_000L;

    @BeforeEach
    public void setup()
    {
        Channel channel = new Channel("Test");
        channel.setDecodeConfiguration(new DecodeConfigP25Phase1());
        P25TrafficChannelManager manager = new P25TrafficChannelManager(channel);
        manager.addDecodeEventListener(event -> {
            if(!mEvents.contains(event))
            {
                mEvents.add(event);
            }
        });
        mDecoderState = new P25P1DecoderState(channel, manager);
        mDecoderState.setDecoderStateListener(event -> {});
        //Mirrors the decoder state identifier collection, the same as the channel metadata and audio modules
        mDecoderState.setIdentifierUpdateListener(mIdentifiers);
        mDecoderState.start();
    }

    private static class GroupUser extends LCGroupVoiceChannelUser implements IMessage
    {
        private final long mMessageTimestamp;

        GroupUser(CorrectedBinaryMessage message, long timestamp)
        {
            super(message, timestamp, false);
            mMessageTimestamp = timestamp;
        }

        @Override public long getTimestamp() {return mMessageTimestamp;}
        @Override public Protocol getProtocol() {return Protocol.APCO25;}
        @Override public int getTimeslot() {return P25P1Message.TIMESLOT_1;}
    }

    private static class InterconnectUser extends LCTelephoneInterconnectVoiceChannelUser implements IMessage
    {
        private final long mMessageTimestamp;

        InterconnectUser(CorrectedBinaryMessage message, long timestamp)
        {
            super(message);
            mMessageTimestamp = timestamp;
        }

        @Override public long getTimestamp() {return mMessageTimestamp;}
        @Override public Protocol getProtocol() {return Protocol.APCO25;}
        @Override public int getTimeslot() {return P25P1Message.TIMESLOT_1;}
    }

    private void groupCall(int radio)
    {
        for(int x = 0; x < 3; x++)
        {
            //AABF-D 7.3.1, LCO 0: group address octets 4-5, source address octets 6-8
            CorrectedBinaryMessage message = new CorrectedBinaryMessage(72);
            message.load(32, 16, TALKGROUP);
            message.load(48, 24, radio);
            GroupUser lcw = new GroupUser(message, mTimestamp);
            lcw.setValid(true);
            mDecoderState.receive(lcw);
            mTimestamp += 360;
        }
    }

    private void interconnectCall(int radio)
    {
        for(int x = 0; x < 3; x++)
        {
            //AABF-D 7.3.6, LCO 6: call timer octets 4-5, source/target address octets 6-8
            CorrectedBinaryMessage message = new CorrectedBinaryMessage(72);
            message.load(2, 6, 0x06);
            message.load(32, 16, 100);
            message.load(48, 24, radio);
            InterconnectUser lcw = new InterconnectUser(message, mTimestamp);
            lcw.setValid(true);
            mDecoderState.receive(lcw);
            mTimestamp += 360;
        }
    }

    private void endTransmission()
    {
        mDecoderState.receive(new TDUMessage(new CorrectedBinaryMessage(28), NAC, mTimestamp));
        mTimestamp += 500;
    }

    private boolean hasAnyRadio()
    {
        return mIdentifiers.getIdentifier(IdentifierClass.USER, Form.RADIO, Role.ANY) != null;
    }

    @Test
    void anInterconnectCallAfterAGroupCallIsNotTheTalkgroup()
    {
        groupCall(RADIO_A);
        endTransmission();
        assertEquals(TALKGROUP, mIdentifiers.getToIdentifier().getValue(), "the talkgroup outlives the transmission");

        interconnectCall(PHONE_RADIO);
        assertEquals(APCO25TelephoneNumber.createInterconnectTo(), mIdentifiers.getToIdentifier(),
            "TEL:, not the previous talkgroup");
        assertTrue(mIdentifiers.isTelephoneInterconnect());
        assertTrue(mIdentifiers.getIdentifiers(Form.TALKGROUP).isEmpty(), "the previous talkgroup is gone");
        assertEquals(APCO25RadioIdentifier.createAny(PHONE_RADIO), mIdentifiers.getFromIdentifier());

        IDecodeEvent last = mEvents.get(mEvents.size() - 1);
        assertTrue(last.getIdentifierCollection().isTelephoneInterconnect(), "the interconnect call's event");
    }

    @Test
    void theInterconnectRadioDoesNotCarryOverToTheNextCall()
    {
        interconnectCall(PHONE_RADIO);
        endTransmission();
        assertFalse(hasAnyRadio(), "the interconnect radio goes at the end of the transmission, like a FROM radio");
        assertNull(mIdentifiers.getFromIdentifier(), "so an HDU that starts the next call has no talker yet");
        assertTrue(mIdentifiers.isTelephoneInterconnect(), "the call's TO stays for its next transmission");

        groupCall(RADIO_A);
        assertEquals(TALKGROUP, mIdentifiers.getToIdentifier().getValue());
        assertTrue(mIdentifiers.getIdentifiers(Form.TELEPHONE_NUMBER).isEmpty(), "TEL: is gone");
        assertEquals(APCO25RadioIdentifier.createFrom(RADIO_A), mIdentifiers.getFromIdentifier());
        assertFalse(mIdentifiers.isTelephoneInterconnect());
    }

    /**
     * Each transmission ends with a TDU, which completes its event, the same as a group call's transmissions.  Within
     * a transmission, the repeated link control is one event.  (These transmissions have no HDU.  An HDU, which has no
     * talkgroup for an interconnect call, starts its own event, the same as for a unit-to-unit call.)
     */
    @Test
    void eachTransmissionOfAnInterconnectCallIsOneEventLikeAGroupCall()
    {
        groupCall(RADIO_A);
        endTransmission();
        groupCall(RADIO_A);
        endTransmission();
        int groupEvents = mEvents.size();
        assertEquals(2, groupEvents);

        interconnectCall(PHONE_RADIO);
        endTransmission();
        interconnectCall(PHONE_RADIO);
        endTransmission();
        assertEquals(groupEvents + 2, mEvents.size(), "one event per transmission: " + mEvents);
    }
}
