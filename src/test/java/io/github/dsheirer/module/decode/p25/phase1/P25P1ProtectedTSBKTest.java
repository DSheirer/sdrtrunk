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

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.channel.IBandChannelDescriptor;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.phase1.message.IFrequencyBand;
import io.github.dsheirer.module.decode.p25.phase1.message.IFrequencyBandReceiver;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.Opcode;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.ProtectedTSBKMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.TSBKMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.TSBKMessageFactory;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.standard.isp.EmergencyAlarmRequest;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.standard.osp.GroupVoiceChannelGrant;
import io.github.dsheirer.module.decode.p25.reference.Direction;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A TSBK sent in protected mode (TIA-102.AABC-D 2.1, octet 0 bit 6) has encrypted arguments, so it's not parsed or
 * acted on.
 */
public class P25P1ProtectedTSBKTest
{
    private static final int NAC = 0x293;
    private static final int BAND = 1;
    private static final long BASE_FREQUENCY = 851_006_250L;
    private static final long CHANNEL_SPACING = 6_250L;

    /**
     * Encodes the TSBK the way it's sent and decodes it with the TSBK message factory.
     * @param tsbk with the first 80 bits populated
     */
    private static TSBKMessage decode(Direction direction, BitSet tsbk)
    {
        List<Dibit> dibits = P25P1DecoderLSMTest.encodeTSBK(tsbk);
        CorrectedBinaryMessage raw = new CorrectedBinaryMessage(dibits.size() * 2);

        for(int x = 0; x < dibits.size(); x++)
        {
            raw.set(2 * x, dibits.get(x).getBit1());
            raw.set(2 * x + 1, dibits.get(x).getBit2());
        }

        return TSBKMessageFactory.create(direction, P25P1DataUnitID.TRUNKING_SIGNALING_BLOCK_1, raw, NAC, 0L);
    }

    /**
     * Single block TSBK with the opcode and protected flag.
     */
    private static BitSet tsbk(int opcode, boolean protect)
    {
        BitSet tsbk = new BitSet();
        tsbk.set(0); //Last block
        tsbk.set(1, protect);
        P25P1DecoderLSMTest.setValue(tsbk, 2, 6, opcode);
        return tsbk;
    }

    /**
     * Group voice channel grant: channel 100 in band 1, group 1001, source 123456.
     */
    private static BitSet grant(boolean protect)
    {
        BitSet tsbk = tsbk(Opcode.OSP_GROUP_VOICE_CHANNEL_GRANT.getCode(), protect);
        P25P1DecoderLSMTest.setValue(tsbk, 24, 4, BAND);
        P25P1DecoderLSMTest.setValue(tsbk, 28, 12, 100);
        P25P1DecoderLSMTest.setValue(tsbk, 40, 16, 1001);
        P25P1DecoderLSMTest.setValue(tsbk, 56, 24, 123456);
        return tsbk;
    }

    /**
     * Emergency alarm request from radio 123456 for group 1001.
     */
    private static BitSet emergencyAlarm(boolean protect)
    {
        BitSet tsbk = tsbk(Opcode.ISP_EMERGENCY_ALARM_REQUEST.getCode(), protect);
        P25P1DecoderLSMTest.setValue(tsbk, 40, 16, 1001);
        P25P1DecoderLSMTest.setValue(tsbk, 56, 24, 123456);
        return tsbk;
    }

    /**
     * Processes the TSBK with a decoder state and traffic channel manager and returns the decode events.
     */
    private static List<IDecodeEvent> decodeEvents(TSBKMessage tsbk)
    {
        //The message processor provides the frequency band for each channel from the band identifier messages
        if(tsbk instanceof IFrequencyBandReceiver receiver)
        {
            for(IBandChannelDescriptor channel : receiver.getChannels())
            {
                channel.setFrequencyBand(band());
            }
        }

        List<IDecodeEvent> events = new ArrayList<>();
        Channel control = new Channel("Test");
        control.setDecodeConfiguration(new DecodeConfigP25Phase1());
        P25TrafficChannelManager trafficChannelManager = new P25TrafficChannelManager(control);
        trafficChannelManager.addDecodeEventListener(events::add);
        P25P1DecoderState decoderState = new P25P1DecoderState(control, trafficChannelManager);
        decoderState.setDecoderStateListener(event -> {});
        decoderState.addDecodeEventListener(events::add);
        decoderState.start();
        decoderState.receive(tsbk);
        return events;
    }

    private static IFrequencyBand band()
    {
        return new IFrequencyBand()
        {
            @Override public boolean isValid() {return true;}
            @Override public int getIdentifier() {return BAND;}
            @Override public long getChannelSpacing() {return CHANNEL_SPACING;}
            @Override public long getBaseFrequency() {return BASE_FREQUENCY;}
            @Override public int getBandwidth() {return 12500;}
            @Override public long getTransmitOffset() {return -45_000_000L;}
            @Override public long getDownlinkFrequency(int channelNumber) {return BASE_FREQUENCY + channelNumber * CHANNEL_SPACING;}
            @Override public long getUplinkFrequency(int channelNumber) {return getDownlinkFrequency(channelNumber) + getTransmitOffset();}
            @Override public boolean isTDMA() {return false;}
            @Override public int getTimeslotCount() {return 1;}
        };
    }

    @Test
    public void clearGrantIsDecoded()
    {
        TSBKMessage tsbk = decode(Direction.OUTBOUND, grant(false));
        assertInstanceOf(GroupVoiceChannelGrant.class, tsbk, tsbk.toString());
        assertTrue(tsbk.isValid(), tsbk.toString());
        assertFalse(decodeEvents(tsbk).isEmpty(), "Clear grant produced no decode event");
    }

    @Test
    public void protectedGrantIsNotParsed()
    {
        TSBKMessage tsbk = decode(Direction.OUTBOUND, grant(true));
        assertInstanceOf(ProtectedTSBKMessage.class, tsbk, tsbk.toString());
        assertTrue(tsbk.isValid(), "A protected TSBK with a good CRC is still a valid message: " + tsbk);
        assertEquals(Opcode.OSP_UNKNOWN, tsbk.getOpcode());
        assertEquals(Opcode.OSP_GROUP_VOICE_CHANNEL_GRANT.getCode(), tsbk.getOpcodeNumber());
        assertTrue(tsbk.getIdentifiers().isEmpty(), tsbk.getIdentifiers().toString());
        assertTrue(tsbk.toString().contains("PROTECTED"), tsbk.toString());
    }

    @Test
    public void protectedGrantIsNotActedOn()
    {
        assertTrue(decodeEvents(decode(Direction.OUTBOUND, grant(true))).isEmpty(),
            "Protected grant produced a decode event");
    }

    @Test
    public void clearEmergencyAlarmIsDecoded()
    {
        TSBKMessage tsbk = decode(Direction.INBOUND, emergencyAlarm(false));
        assertInstanceOf(EmergencyAlarmRequest.class, tsbk, tsbk.toString());
        assertFalse(decodeEvents(tsbk).isEmpty(), "Clear emergency alarm request produced no decode event");
    }

    @Test
    public void protectedEmergencyAlarmIsNotActedOn()
    {
        TSBKMessage tsbk = decode(Direction.INBOUND, emergencyAlarm(true));
        assertTrue(decodeEvents(tsbk).isEmpty(), "Protected emergency alarm request produced a decode event");
        assertInstanceOf(ProtectedTSBKMessage.class, tsbk, tsbk.toString());
        assertEquals(Opcode.ISP_UNKNOWN, tsbk.getOpcode());
    }
}
