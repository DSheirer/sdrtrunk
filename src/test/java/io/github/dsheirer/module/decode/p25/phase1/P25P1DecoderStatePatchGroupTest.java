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
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.identifier.radio.APCO25RadioIdentifier;
import io.github.dsheirer.module.decode.p25.identifier.talkgroup.APCO25Talkgroup;
import io.github.dsheirer.module.decode.p25.phase1.message.P25P1Message;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.motorola.LCMotorolaGroupRegroupVoiceChannelUser;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.standard.LCGroupVoiceChannelUser;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.standard.LCUnitToUnitVoiceChannelUser;
import io.github.dsheirer.module.decode.p25.phase1.message.tdu.TDUMessage;
import io.github.dsheirer.protocol.Protocol;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A traffic channel that carries a patched (supergroup) call and then a call to another group or radio: the link
 * control of the next call replaces the supergroup as the TO, though the TO outlives each transmission's terminator.
 */
public class P25P1DecoderStatePatchGroupTest
{
    private static final int NAC = 0x293;
    private static final int SUPERGROUP = 5000;
    private static final int GROUP = 200;
    private static final int RADIO_A = 1001;
    private static final int RADIO_B = 1002;
    private P25P1DecoderState mDecoderState;
    private final MutableIdentifierCollection mIdentifiers = new MutableIdentifierCollection();
    private long mTimestamp = 1_700_000_000_000L;

    @BeforeEach
    public void setup()
    {
        Channel channel = new Channel("Test");
        channel.setDecodeConfiguration(new DecodeConfigP25Phase1());
        mDecoderState = new P25P1DecoderState(channel, new P25TrafficChannelManager(channel));
        mDecoderState.setDecoderStateListener(event -> {});
        //Mirrors the decoder state identifier collection, the same as the channel metadata and audio modules
        mDecoderState.setIdentifierUpdateListener(mIdentifiers);
        mDecoderState.start();
    }

    private static class SupergroupUser extends LCMotorolaGroupRegroupVoiceChannelUser implements IMessage
    {
        private final long mMessageTimestamp;

        SupergroupUser(CorrectedBinaryMessage message, long timestamp)
        {
            super(message);
            mMessageTimestamp = timestamp;
        }

        @Override public long getTimestamp() {return mMessageTimestamp;}
        @Override public Protocol getProtocol() {return Protocol.APCO25;}
        @Override public int getTimeslot() {return P25P1Message.TIMESLOT_1;}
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

    private static class UnitToUnitUser extends LCUnitToUnitVoiceChannelUser implements IMessage
    {
        private final long mMessageTimestamp;

        UnitToUnitUser(CorrectedBinaryMessage message, long timestamp)
        {
            super(message);
            mMessageTimestamp = timestamp;
        }

        @Override public long getTimestamp() {return mMessageTimestamp;}
        @Override public Protocol getProtocol() {return Protocol.APCO25;}
        @Override public int getTimeslot() {return P25P1Message.TIMESLOT_1;}
    }

    private void receive(IMessage message)
    {
        mDecoderState.receive(message);
        mTimestamp += 360;
    }

    /**
     * Motorola group regroup voice channel user (MFID 0x90, LCO 0): supergroup octets 4-5, source address octets 6-8.
     */
    private void supergroupCall(int radio)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(72);
        message.load(8, 8, 0x90);
        message.load(32, 16, SUPERGROUP);
        message.load(48, 24, radio);
        SupergroupUser lcw = new SupergroupUser(message, mTimestamp);
        lcw.setValid(true);
        receive(lcw);
    }

    /**
     * Group voice channel user (AABF-D 7.3.1, LCO 0): group address octets 4-5, source address octets 6-8.
     */
    private void groupCall(int radio)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(72);
        message.load(32, 16, GROUP);
        message.load(48, 24, radio);
        GroupUser lcw = new GroupUser(message, mTimestamp);
        lcw.setValid(true);
        receive(lcw);
    }

    /**
     * Unit-to-unit voice channel user (AABF-D 7.3.3, LCO 3): target address octets 3-5, source address octets 6-8.
     */
    private void unitToUnitCall(int target, int source)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(72);
        message.load(2, 6, 0x03);
        message.load(24, 24, target);
        message.load(48, 24, source);
        UnitToUnitUser lcw = new UnitToUnitUser(message, mTimestamp);
        lcw.setValid(true);
        receive(lcw);
    }

    private void endTransmission()
    {
        receive(new TDUMessage(new CorrectedBinaryMessage(28), NAC, mTimestamp));
    }

    private void assertSupergroup()
    {
        Identifier to = mIdentifiers.getToIdentifier();
        assertEquals(Form.PATCH_GROUP, to.getForm(), "patch group: " + to);
    }

    private void assertNoSupergroup()
    {
        assertTrue(mIdentifiers.getIdentifiers(Form.PATCH_GROUP).isEmpty(), "the supergroup is gone: " + mIdentifiers);
    }

    @Test
    void eachTransmissionOfAPatchedCallIsTheSupergroup()
    {
        supergroupCall(RADIO_A);
        endTransmission();
        assertSupergroup();
        supergroupCall(RADIO_B);
        assertSupergroup();
        assertEquals(1, mIdentifiers.getIdentifiers(Form.PATCH_GROUP).size());
    }

    @Test
    void aGroupCallAfterAPatchedCallIsTheGroup()
    {
        supergroupCall(RADIO_A);
        endTransmission();
        assertSupergroup();

        groupCall(RADIO_B);
        assertEquals(APCO25Talkgroup.create(GROUP), mIdentifiers.getToIdentifier());
        assertNoSupergroup();
    }

    @Test
    void aUnitToUnitCallAfterAPatchedCallIsTheTargetRadio()
    {
        supergroupCall(RADIO_A);
        endTransmission();

        unitToUnitCall(RADIO_A, RADIO_B);
        assertEquals(APCO25RadioIdentifier.createTo(RADIO_A), mIdentifiers.getToIdentifier());
        assertNoSupergroup();
    }
}
