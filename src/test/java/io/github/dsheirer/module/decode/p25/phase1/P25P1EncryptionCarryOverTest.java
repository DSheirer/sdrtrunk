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

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.audio.AudioSegment;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.SingleChannelState;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.channel.state.StateMachine;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.audio.P25P1AudioModule;
import io.github.dsheirer.module.decode.p25.phase1.message.hdu.HDUMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.hdu.HeaderData;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.LinkControlOpcode;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.LinkControlWord;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.l3harris.LCHarrisTalkerAliasBlock1;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.l3harris.LCHarrisTalkerAliasComplete;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.standard.LCGroupVoiceChannelUser;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.EncryptionSyncParameters;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.LDU1Message;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.LDU2Message;
import io.github.dsheirer.module.decode.p25.phase1.message.tdu.TDULCMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.tdu.TDUMessage;
import io.github.dsheirer.module.decode.p25.reference.Vendor;
import io.github.dsheirer.sample.Broadcaster;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import jmbe.frame.ICorrectedFrame;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests that the P25 Phase 1 encrypted audio state of one transmission doesn't carry over to the next, including when
 * the terminator or the header is missed.  The decoder state, channel state and audio module are wired together the
 * same as the processing chain.
 */
public class P25P1EncryptionCarryOverTest
{
    private static final int NAC = 0x293;
    private static final int TALKGROUP = 100;
    private static final int RADIO_A = 1001;
    private static final int RADIO_B = 2002;
    private static final int RADIO_C = 3003;
    private static final int CLEAR = 0x80;
    private static final int AES_256 = 0x84;
    //Three superframes of two LDUs with nine IMBE frames each
    private static final int TRANSMISSION_FRAMES = 3 * 2 * 9;

    private P25P1DecoderState mDecoderState;
    private SingleChannelState mChannelState;
    private TestAudioModule mAudioModule;
    private final List<IDecodeEvent> mEvents = new ArrayList<>();
    private final List<AudioSegment> mSegments = new ArrayList<>();
    private long mTimestamp = 1_700_000_000_000L;

    @BeforeEach
    public void setup()
    {
        setup(Channel.ChannelType.STANDARD);
    }

    private void setup(Channel.ChannelType channelType)
    {
        mEvents.clear();
        mSegments.clear();
        Channel channel = new Channel("Test", channelType);
        channel.setDecodeConfiguration(new DecodeConfigP25Phase1());
        P25TrafficChannelManager trafficChannelManager = new P25TrafficChannelManager(channel);
        trafficChannelManager.addDecodeEventListener(event -> {
            if(!mEvents.contains(event))
            {
                mEvents.add(event);
            }
        });
        mDecoderState = new P25P1DecoderState(channel, trafficChannelManager);
        mChannelState = new SingleChannelState(channel, new AliasModel());
        mAudioModule = new TestAudioModule();
        mAudioModule.setAudioSegmentListener(mSegments::add);

        //The processing chain's decoder state event broadcaster
        Broadcaster<DecoderStateEvent> decoderStateEvents = new Broadcaster<>();
        decoderStateEvents.addListener(mChannelState.getDecoderStateListener());
        decoderStateEvents.addListener(mDecoderState.getDecoderStateListener());
        mDecoderState.setDecoderStateListener(decoderStateEvents);
        mChannelState.setDecoderStateListener(decoderStateEvents);

        mChannelState.setSquelchStateListener(mAudioModule.getSquelchStateListener());
        //The audio module mirrors the decoder state's identifiers, the same as in the processing chain
        mDecoderState.setIdentifierUpdateListener(mAudioModule.getIdentifierUpdateListener());

        mDecoderState.start();
        mChannelState.start();
    }

    /**
     * Delivers the message to the decoder state and then the audio module, the same order as the processing chain.
     */
    private void receive(IMessage message)
    {
        mDecoderState.receive(message);
        mAudioModule.receive(message);
        mTimestamp += 180;
    }

    /**
     * A transmission of three superframes (LDU1 + LDU2).
     * @param radio talking
     * @param algorithm ID for the header and the encryption sync (0x80 is clear)
     * @param linkControlEncrypted value of the link control service options encryption bit
     * @param header true to send the header (HDU)
     * @param terminator true to end with a terminator (TDU)
     */
    private void transmission(int radio, int algorithm, boolean linkControlEncrypted, boolean header, boolean terminator)
    {
        if(header)
        {
            receive(new TestHDU(algorithm, mTimestamp));
        }

        for(int superframe = 0; superframe < 3; superframe++)
        {
            receive(new TestLDU1(radio, linkControlEncrypted, mTimestamp));
            receive(new TestLDU2(algorithm, mTimestamp));
        }

        if(terminator)
        {
            receive(new TDUMessage(new CorrectedBinaryMessage(28), NAC, mTimestamp));
        }
    }

    /**
     * FROM radio of the audio segment
     */
    private static Object segmentRadio(AudioSegment segment)
    {
        Identifier<?> radio = segment.getIdentifierCollection().getFromIdentifier();
        return radio != null ? radio.getValue() : null;
    }

    /**
     * Channel state's state machine, to read the state and to expire the fade timeout without waiting for it.
     */
    private StateMachine stateMachine()
    {
        try
        {
            Field field = SingleChannelState.class.getDeclaredField("mStateMachine");
            field.setAccessible(true);
            return (StateMachine)field.get(mChannelState);
        }
        catch(Exception e)
        {
            throw new RuntimeException(e);
        }
    }

    private State state()
    {
        return stateMachine().getState();
    }

    /**
     * Expires the fade timeout and runs the state check, as the channel's heartbeat does.
     */
    private void fade()
    {
        stateMachine().setFadeTimeout(0);
        mChannelState.getHeartbeatListener().receive(null);
    }

    private int frames()
    {
        int frames = mAudioModule.mFrames;
        mAudioModule.mFrames = 0;
        return frames;
    }

    /**
     * Two clear talkers, each with a header and terminator: each produces audio in its own audio segment.
     */
    @Test
    public void clearThenClear()
    {
        transmission(RADIO_A, CLEAR, false, true, true);
        assertEquals(TRANSMISSION_FRAMES, frames(), "A audio");
        transmission(RADIO_B, CLEAR, false, true, true);
        assertEquals(TRANSMISSION_FRAMES, frames(), "B audio");
        assertEquals(2, mSegments.size(), "Audio segments");
    }

    /**
     * An encrypted talker produces no audio.
     */
    @Test
    public void encrypted()
    {
        transmission(RADIO_A, AES_256, true, true, true);
        assertEquals(0, frames(), "A audio");
        assertEquals(0, mSegments.size(), "Audio segments");
    }

    /**
     * Encrypted talker A, then clear talker B, each with a header and terminator.  The channel state stays ENCRYPTED
     * until it fades, which used to leave the audio module's encryption state set for all of B's transmission.
     */
    @Test
    public void encryptedThenClear()
    {
        transmission(RADIO_A, AES_256, true, true, true);
        assertEquals(0, frames(), "A audio");
        receive(new TestHDU(CLEAR, mTimestamp));
        receive(new TestLDU1(RADIO_B, false, mTimestamp));
        assertEquals(State.CALL, state(), "State during B");
        receive(new TestLDU2(CLEAR, mTimestamp));
        transmission(RADIO_B, CLEAR, false, false, true);
        assertEquals(4 * TRANSMISSION_FRAMES / 3, frames(), "B audio");
        assertEquals(1, mSegments.size(), "Audio segments");
        assertFalse(mSegments.get(0).isEncrypted(), "B audio segment encrypted flag");
        assertEquals(RADIO_B, segmentRadio(mSegments.get(0)), "B audio segment radio");
        assertTrue(mSegments.get(0).completeProperty().get(), "B audio segment complete");
        assertFalse(mEvents.get(mEvents.size() - 1).getDetails().contains("ENCRYPTED"), "B call event details: " +
            mEvents.get(mEvents.size() - 1).getDetails());
    }

    /**
     * Talker A whose header says encrypted and whose encryption sync says clear, then clear talker B.  A's header put
     * the channel in the ENCRYPTED state, so A's end still takes the channel out of it.
     */
    @Test
    public void encryptedHeaderClearSyncThenClear()
    {
        receive(new TestHDU(AES_256, mTimestamp));
        receive(new TestLDU1(RADIO_A, false, mTimestamp));
        receive(new TestLDU2(CLEAR, mTimestamp));
        receive(new TDUMessage(new CorrectedBinaryMessage(28), NAC, mTimestamp));
        frames();
        receive(new TestHDU(CLEAR, mTimestamp));
        receive(new TestLDU1(RADIO_B, false, mTimestamp));
        assertEquals(State.CALL, state(), "State during B");
    }

    /**
     * Encrypted talker A ending with a TDULC, then clear talker B.
     */
    @Test
    public void encryptedTerminatorWithLinkControlThenClear()
    {
        transmission(RADIO_A, AES_256, true, true, false);
        receive(new TestTDULC(RADIO_A, mTimestamp));
        assertEquals(0, frames(), "A audio");
        transmission(RADIO_B, CLEAR, false, true, true);
        assertEquals(TRANSMISSION_FRAMES, frames(), "B audio");
        assertFalse(mSegments.get(0).isEncrypted(), "B audio segment encrypted flag");
    }

    /**
     * Encrypted talker A, then a short clear transmission from B whose terminator is missed: B's audio segment
     * completes when the channel fades.
     */
    @Test
    public void encryptedThenShortClearMissedTerminator()
    {
        transmission(RADIO_A, AES_256, true, true, true);
        receive(new TestHDU(CLEAR, mTimestamp));
        receive(new TestLDU1(RADIO_B, false, mTimestamp));
        receive(new TestLDU2(CLEAR, mTimestamp));
        assertEquals(2 * TRANSMISSION_FRAMES / 6, frames(), "B audio");
        fade();
        assertEquals(1, mSegments.size(), "Audio segments");
        assertTrue(mSegments.get(0).completeProperty().get(), "B audio segment complete after the fade");
    }

    /**
     * Encrypted talker A without its terminator, then clear talker B with a header.  B's header ends A's call, so the
     * header doesn't open a call for A.
     */
    @Test
    public void encryptedThenClearMissedTerminator()
    {
        transmission(RADIO_A, AES_256, true, true, false);
        assertEquals(0, frames(), "A audio");
        transmission(RADIO_B, CLEAR, false, true, true);
        assertEquals(TRANSMISSION_FRAMES, frames(), "B audio");
        assertEquals(List.of("Encrypted Group Call(1001)", "Group Call(2002)"), eventTypes(), "Call events");
    }

    /**
     * Encrypted talker A without its terminator, then clear talker B without a header (late entry).  B's audio waits
     * for B's first LDU2 to know it's clear.
     */
    @Test
    public void encryptedThenClearMissedTerminatorAndHeader()
    {
        transmission(RADIO_A, AES_256, true, true, false);
        assertEquals(0, frames(), "A audio");
        transmission(RADIO_B, CLEAR, false, false, true);
        assertEquals(TRANSMISSION_FRAMES, frames(), "B audio");
    }

    /**
     * Encrypted talker A, the channel fades, then clear talker C.  The encrypted call never unsquelched, so the fade
     * sends no squelch event to reset the audio module.
     */
    @Test
    public void encryptedThenFadeThenClear()
    {
        transmission(RADIO_A, AES_256, true, true, true);
        assertEquals(0, frames(), "A audio");
        fade();
        transmission(RADIO_C, CLEAR, false, true, true);
        assertEquals(TRANSMISSION_FRAMES, frames(), "C audio");
    }

    /**
     * Traffic channel: encrypted talker A, then clear talker B on the same, still allocated, traffic channel.
     */
    @Test
    public void trafficChannelEncryptedThenClear()
    {
        setup(Channel.ChannelType.TRAFFIC);
        transmission(RADIO_A, AES_256, true, true, true);
        assertEquals(0, frames(), "A audio");
        transmission(RADIO_B, CLEAR, false, true, true);
        assertEquals(TRANSMISSION_FRAMES, frames(), "B audio");
    }

    /**
     * Clear talker A without its terminator, then clear talker B with a header: each talker gets its own audio
     * segment.
     */
    @Test
    public void clearThenClearMissedTerminator()
    {
        transmission(RADIO_A, CLEAR, false, true, false);
        transmission(RADIO_B, CLEAR, false, true, true);
        assertEquals(2 * TRANSMISSION_FRAMES, frames(), "A and B audio");
        assertEquals(2, mSegments.size(), "Audio segments");
        assertEquals(RADIO_A, segmentRadio(mSegments.get(0)), "A audio segment radio");
        assertEquals(RADIO_B, segmentRadio(mSegments.get(1)), "B audio segment radio");
    }

    /**
     * Clear talker A without its terminator, then clear talker B without its header: A's audio segment completes
     * with A as its radio, before B's link control names B.
     */
    @Test
    public void clearThenClearMissedTerminatorAndHeader()
    {
        transmission(RADIO_A, CLEAR, false, true, false);
        transmission(RADIO_B, CLEAR, false, false, true);
        assertEquals(2 * TRANSMISSION_FRAMES, frames(), "A and B audio");
        assertEquals(2, mSegments.size(), "Audio segments");
        assertEquals(RADIO_A, segmentRadio(mSegments.get(0)), "A audio segment radio");
        assertEquals(RADIO_B, segmentRadio(mSegments.get(1)), "B audio segment radio");
        assertEquals(List.of("Group Call(1001)", "Group Call(2002)"), eventTypes(), "Call events");
    }

    /**
     * Link control with a source address of zero doesn't end the transmission.
     */
    @Test
    public void sourceZeroIsNotATalkerChange()
    {
        transmission(RADIO_A, CLEAR, false, true, false);
        transmission(0, CLEAR, false, false, true);
        assertEquals(2 * TRANSMISSION_FRAMES, frames(), "Audio");
        assertEquals(1, mSegments.size(), "Audio segments");
    }

    /**
     * Clear talker A without its terminator, then encrypted talker B without a header (late entry).  A's clear
     * algorithm ID doesn't apply to B, so B's call event keeps the encryption flag from B's link control service
     * options, and B's first LDU1 isn't played as audio.
     */
    @Test
    public void clearThenEncryptedMissedTerminatorAndHeader()
    {
        transmission(RADIO_A, CLEAR, false, true, false);
        assertEquals(TRANSMISSION_FRAMES, frames(), "A audio");

        receive(new TestLDU1(RADIO_B, true, mTimestamp));
        IDecodeEvent bEvent = mEvents.get(mEvents.size() - 1);
        assertEquals(RADIO_B, bEvent.getIdentifierCollection().getFromIdentifier().getValue(), "B call event radio");
        assertTrue(bEvent.getDetails().contains("ENCRYPTED"), "B call event service options: " + bEvent.getDetails());
        receive(new TestLDU2(AES_256, mTimestamp));
        assertEquals(State.ENCRYPTED, state(), "State after B's LDU2");
        assertEquals(0, frames(), "B audio");
    }

    /**
     * The channel heartbeat, without expiring the fade timeout.  The end timeout is expired, since it's only set when
     * the channel starts, so a channel that has run for more than 2 s resets at the first heartbeat in the FADE state.
     */
    private void heartbeat()
    {
        stateMachine().setEndTimeout(0);
        mChannelState.getHeartbeatListener().receive(null);
    }

    /**
     * L3Harris talker alias block 1 link control
     */
    private static LinkControlWord harrisTalkerAliasBlock1()
    {
        CorrectedBinaryMessage lc = new CorrectedBinaryMessage(72);
        lc.set(1); //Not the standard vendor
        lc.load(2, 6, LinkControlOpcode.L3HARRIS_TALKER_ALIAS_BLOCK_1.getCode());
        lc.load(8, 8, Vendor.HARRIS.getValue());
        return new LCHarrisTalkerAliasBlock1(lc);
    }

    /**
     * Reassembled L3Harris talker alias, as the message processor sends it after the last alias block.
     */
    private LCHarrisTalkerAliasComplete harrisTalkerAlias(String alias)
    {
        CorrectedBinaryMessage lc = new CorrectedBinaryMessage(72);
        byte[] bytes = alias.getBytes();

        for(int x = 0; x < 7; x++)
        {
            lc.load(16 + x * 8, 8, x < bytes.length ? bytes[x] : ' ');
        }

        return new LCHarrisTalkerAliasComplete(lc, null, null, null, mTimestamp);
    }

    /**
     * Talker alias of the last call event for the radio, or null
     */
    private Object eventTalkerAlias(int radio)
    {
        Object alias = null;

        for(IDecodeEvent event: mEvents)
        {
            Identifier<?> from = event.getIdentifierCollection().getFromIdentifier();

            if(from != null && from.getValue().equals(radio))
            {
                Identifier<?> talkerAlias = event.getIdentifierCollection().getIdentifier(IdentifierClass.USER,
                    Form.TALKER_ALIAS, Role.FROM);
                alias = talkerAlias != null ? talkerAlias.getValue() : null;
            }
        }

        return alias;
    }

    /**
     * An L3Harris talker alias that completes in the terminators after a call is added to that call's event.
     */
    private void talkerAliasAfterTerminator(int algorithm, boolean linkControlEncrypted)
    {
        transmission(RADIO_A, algorithm, linkControlEncrypted, true, false);
        receive(new TestTDULC(RADIO_A, mTimestamp));
        heartbeat();
        //The terminators that follow carry the alias blocks, not the talker
        receive(new TestTDULC(harrisTalkerAliasBlock1(), mTimestamp));
        heartbeat();
        receive(harrisTalkerAlias("MEDIC12"));
        assertEquals("MEDIC12", eventTalkerAlias(RADIO_A), "A call event talker alias, events: " + eventTypes());
    }

    @Test
    public void encryptedTalkerAliasAfterTerminator()
    {
        talkerAliasAfterTerminator(AES_256, true);
    }

    @Test
    public void clearTalkerAliasAfterTerminator()
    {
        talkerAliasAfterTerminator(CLEAR, false);
    }

    @Test
    public void trafficChannelEncryptedTalkerAliasAfterTerminator()
    {
        setup(Channel.ChannelType.TRAFFIC);
        talkerAliasAfterTerminator(AES_256, true);
    }

    /**
     * Encrypted talker A, then the terminators, then clear talker B: B's audio plays and B's call isn't encrypted.
     */
    @Test
    public void encryptedTerminatorsThenClear()
    {
        transmission(RADIO_A, AES_256, true, true, false);
        receive(new TestTDULC(RADIO_A, mTimestamp));
        heartbeat();
        receive(new TestTDULC(RADIO_A, mTimestamp));
        assertEquals(0, frames(), "A audio");
        transmission(RADIO_B, CLEAR, false, true, true);
        assertEquals(TRANSMISSION_FRAMES, frames(), "B audio");
        assertFalse(mSegments.get(mSegments.size() - 1).isEncrypted(), "B audio segment encrypted flag");
    }

    /**
     * Encrypted talker A, then clear talker B without a header, whose first LDU1 carries no channel user link control:
     * the channel doesn't fade (and reset at the heartbeat) until B's state is known, and B's audio plays.
     */
    @Test
    public void encryptedThenClearFirstLinkControlNotChannelUser()
    {
        transmission(RADIO_A, AES_256, true, true, false);
        receive(new TestTDULC(RADIO_A, mTimestamp));
        assertEquals(0, frames(), "A audio");
        receive(new TestLDU1(harrisTalkerAliasBlock1(), mTimestamp));
        heartbeat();
        assertEquals(State.ENCRYPTED, state(), "State before B's state is known");
        receive(new TestLDU2(CLEAR, mTimestamp));
        transmission(RADIO_B, CLEAR, false, false, true);
        assertEquals(2 * 9 + TRANSMISSION_FRAMES, frames(), "B audio, including the first LDU1 and LDU2");
    }

    /**
     * Encrypted talker A, then the channel fades on its timeout during the terminators, a terminator returns it to
     * ACTIVE, and clear talker B follows: B's audio plays, with or without a header.
     */
    private void encryptedFadeTimeoutDuringTerminatorsThenClear(boolean header)
    {
        transmission(RADIO_A, AES_256, true, true, false);
        receive(new TestTDULC(RADIO_A, mTimestamp));
        fade();
        receive(new TestTDULC(RADIO_A, mTimestamp));
        heartbeat();
        assertEquals(State.ACTIVE, state(), "State after the terminators");
        assertEquals(0, frames(), "A audio");
        transmission(RADIO_B, CLEAR, false, header, true);
        assertEquals(TRANSMISSION_FRAMES, frames(), "B audio");
        assertFalse(mSegments.get(mSegments.size() - 1).isEncrypted(), "B audio segment encrypted flag");
    }

    @Test
    public void encryptedFadeTimeoutDuringTerminatorsThenClear()
    {
        encryptedFadeTimeoutDuringTerminatorsThenClear(true);
    }

    @Test
    public void encryptedFadeTimeoutDuringTerminatorsThenClearWithoutHeader()
    {
        encryptedFadeTimeoutDuringTerminatorsThenClear(false);
    }

    /**
     * Call event types, each with its FROM radio
     */
    private List<String> eventTypes()
    {
        List<String> types = new ArrayList<>();

        for(IDecodeEvent event: mEvents)
        {
            types.add(event.getEventType() + "(" + event.getIdentifierCollection().getFromIdentifier() + ")");
        }

        return types;
    }

    /**
     * Header with the algorithm ID.
     */
    private static class TestHDU extends HDUMessage
    {
        private final HeaderData mTestHeaderData;

        TestHDU(int algorithm, long timestamp)
        {
            super(new CorrectedBinaryMessage(648), NAC, timestamp);
            CorrectedBinaryMessage header = new CorrectedBinaryMessage(120);
            header.load(80, 8, algorithm);
            header.load(88, 16, algorithm == CLEAR ? 0 : 1);
            header.load(104, 16, TALKGROUP);
            mTestHeaderData = new HeaderData(header);
            mTestHeaderData.setValid(true);
        }

        @Override
        public HeaderData getHeaderData()
        {
            return mTestHeaderData;
        }

        @Override
        public boolean isValid()
        {
            return true;
        }
    }

    /**
     * TDULC with a group voice channel user link control.
     */
    private static class TestTDULC extends TDULCMessage
    {
        private final LinkControlWord mLinkControlWord;

        TestTDULC(int radio, long timestamp)
        {
            super(new CorrectedBinaryMessage(288), NAC, timestamp);
            CorrectedBinaryMessage lc = new CorrectedBinaryMessage(72);
            lc.load(32, 16, TALKGROUP);
            lc.load(48, 24, radio);
            mLinkControlWord = new LCGroupVoiceChannelUser(lc, timestamp, true);
            mLinkControlWord.setValid(true);
        }

        /**
         * Terminator with the link control
         */
        TestTDULC(LinkControlWord linkControlWord, long timestamp)
        {
            super(new CorrectedBinaryMessage(288), NAC, timestamp);
            mLinkControlWord = linkControlWord;
            mLinkControlWord.setValid(true);
        }

        @Override
        public LinkControlWord getLinkControlWord()
        {
            return mLinkControlWord;
        }

        @Override
        public boolean isValid()
        {
            return true;
        }
    }

    /**
     * LDU1 with a group voice channel user link control.
     */
    private static class TestLDU1 extends LDU1Message
    {
        private final LinkControlWord mLinkControlWord;

        TestLDU1(int radio, boolean encrypted, long timestamp)
        {
            super(new CorrectedBinaryMessage(1568), NAC, timestamp);
            CorrectedBinaryMessage lc = new CorrectedBinaryMessage(72);

            if(encrypted)
            {
                lc.set(17); //Service options encryption flag (0x40)
            }

            lc.load(32, 16, TALKGROUP);
            lc.load(48, 24, radio);
            mLinkControlWord = new LCGroupVoiceChannelUser(lc, timestamp, false);
            mLinkControlWord.setValid(true);
        }

        /**
         * LDU1 with the link control
         */
        TestLDU1(LinkControlWord linkControlWord, long timestamp)
        {
            super(new CorrectedBinaryMessage(1568), NAC, timestamp);
            mLinkControlWord = linkControlWord;
            mLinkControlWord.setValid(true);
        }

        @Override
        public LinkControlWord getLinkControlWord()
        {
            return mLinkControlWord;
        }

        @Override
        public boolean isValid()
        {
            return true;
        }
    }

    /**
     * LDU2 with the encryption sync algorithm ID.
     */
    private static class TestLDU2 extends LDU2Message
    {
        private final EncryptionSyncParameters mEncryptionSyncParameters;

        TestLDU2(int algorithm, long timestamp)
        {
            super(new CorrectedBinaryMessage(1568), NAC, timestamp);
            CorrectedBinaryMessage esp = new CorrectedBinaryMessage(96);
            esp.load(72, 8, algorithm);
            esp.load(80, 16, algorithm == CLEAR ? 0 : 1);
            mEncryptionSyncParameters = new EncryptionSyncParameters(esp);
            mEncryptionSyncParameters.setValid(true);
        }

        @Override
        public EncryptionSyncParameters getEncryptionSyncParameters()
        {
            return mEncryptionSyncParameters;
        }

        @Override
        public boolean isValid()
        {
            return true;
        }
    }

    /**
     * P25 Phase 1 audio module with a stub audio codec that counts the synthesized voice frames.
     */
    private static class TestAudioModule extends P25P1AudioModule
    {
        private int mFrames = 0;

        TestAudioModule()
        {
            super(null, new AliasList("test"));
        }

        @Override
        protected void loadConverter()
        {
            //No JMBE library for unit tests
        }

        @Override
        protected boolean hasAudioCodec()
        {
            return true;
        }

        @Override
        protected float[] getAudio(byte[] frame, ICorrectedFrame correctedFrame)
        {
            mFrames++;
            return new float[160];
        }
    }
}
