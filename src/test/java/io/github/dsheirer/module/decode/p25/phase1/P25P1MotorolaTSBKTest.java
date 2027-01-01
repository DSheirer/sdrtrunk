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
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.radio.RadioIdentifier;
import io.github.dsheirer.identifier.talkgroup.TalkgroupIdentifier;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.Opcode;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.TSBKMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.TSBKMessageFactory;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.motorola.isp.MotorolaExtendedFunctionResponse;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.motorola.osp.MotorolaAcknowledgeResponse;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.motorola.osp.MotorolaDenyResponse;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.motorola.osp.MotorolaExtendedFunctionCommand;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.motorola.osp.MotorolaQueuedResponse;
import io.github.dsheirer.module.decode.p25.reference.Direction;
import io.github.dsheirer.module.decode.p25.reference.QueuedResponseReason;
import io.github.dsheirer.module.decode.p25.reference.Vendor;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Motorola (MFID $90) outbound TSBK opcodes $04 extended function command, $06 queued response and $08 acknowledge
 * response are decoded by their parsers.
 */
public class P25P1MotorolaTSBKTest
{
    private static final int NAC = 0x293;
    private static final int MOTOROLA_MFID = 0x90;
    private static final int TARGET = 123456;
    private static final int SOURCE = 654321;
    private static final int DYNAMIC_TALKGROUP = 1234;

    /**
     * Encodes the TSBK the way it's sent and decodes it with the TSBK message factory.
     * @param tsbk with the first 80 bits populated
     */
    private static TSBKMessage decode(BitSet tsbk)
    {
        return decode(tsbk, Direction.OUTBOUND);
    }

    /**
     * Encodes the TSBK the way it's sent and decodes it with the TSBK message factory.
     * @param tsbk with the first 80 bits populated
     * @param direction inbound or outbound
     */
    private static TSBKMessage decode(BitSet tsbk, Direction direction)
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
     * Single block Motorola TSBK with the opcode.
     */
    private static BitSet motorola(int opcode)
    {
        BitSet tsbk = new BitSet();
        tsbk.set(0); //Last block
        P25P1DecoderLSMTest.setValue(tsbk, 2, 6, opcode);
        P25P1DecoderLSMTest.setValue(tsbk, 8, 8, MOTOROLA_MFID);
        return tsbk;
    }

    /**
     * Extended function command: class, operand, 24-bit arguments, 24-bit target radio.
     */
    private static BitSet extendedFunction(int functionClass, int operand, int arguments)
    {
        BitSet tsbk = motorola(0x04);
        P25P1DecoderLSMTest.setValue(tsbk, 16, 8, functionClass);
        P25P1DecoderLSMTest.setValue(tsbk, 24, 8, operand);
        P25P1DecoderLSMTest.setValue(tsbk, 32, 24, arguments);
        P25P1DecoderLSMTest.setValue(tsbk, 56, 24, TARGET);
        return tsbk;
    }

    /**
     * Processes the TSBK with a decoder state and returns the decode events.
     */
    private static List<IDecodeEvent> decodeEvents(TSBKMessage tsbk)
    {
        List<IDecodeEvent> events = new ArrayList<>();
        decoderState(tsbk, events);
        return events;
    }

    /**
     * Processes the TSBK with a decoder state and returns the activity summary, which lists the active patch groups.
     */
    private static String activitySummary(TSBKMessage tsbk)
    {
        return decoderState(tsbk, new ArrayList<>()).getActivitySummary();
    }

    /**
     * Activity summary of a decoder state that hasn't processed any messages.
     */
    private static String emptyActivitySummary()
    {
        return decoderState(null, new ArrayList<>()).getActivitySummary();
    }

    private static P25P1DecoderState decoderState(TSBKMessage tsbk, List<IDecodeEvent> events)
    {
        Channel control = new Channel("Test");
        control.setDecodeConfiguration(new DecodeConfigP25Phase1());
        P25TrafficChannelManager trafficChannelManager = new P25TrafficChannelManager(control);
        trafficChannelManager.addDecodeEventListener(events::add);
        P25P1DecoderState decoderState = new P25P1DecoderState(control, trafficChannelManager);
        decoderState.setDecoderStateListener(event -> {});
        decoderState.addDecodeEventListener(events::add);
        decoderState.start();

        if(tsbk != null)
        {
            decoderState.receive(tsbk);
        }

        return decoderState;
    }

    private static void assertMotorola(TSBKMessage tsbk, Opcode opcode)
    {
        assertTrue(tsbk.isValid(), tsbk.toString());
        assertFalse(tsbk.isProtected(), tsbk.toString());
        assertEquals(Vendor.MOTOROLA, tsbk.getVendor());
        assertEquals(opcode, tsbk.getOpcode());
        assertEquals(opcode.getCode(), tsbk.getOpcodeNumber());
    }

    private static void assertRadio(Identifier identifier, int value, Role role)
    {
        RadioIdentifier radio = assertInstanceOf(RadioIdentifier.class, identifier);
        assertEquals(value, radio.getValue());
        assertEquals(role, radio.getRole());
    }

    /**
     * Class $02 operand $00 moves the target radio onto a dynamic talkgroup (AABH 3.5.2, Table 4-2).  It isn't a
     * patch: no patch group is created.
     */
    @Test
    public void extendedFunctionCommandIndividualRegroup()
    {
        TSBKMessage tsbk = decode(extendedFunction(0x02, 0x00, DYNAMIC_TALKGROUP));
        MotorolaExtendedFunctionCommand efc = assertInstanceOf(MotorolaExtendedFunctionCommand.class, tsbk,
            tsbk.toString());
        assertMotorola(tsbk, Opcode.MOTOROLA_OSP_EXTENDED_FUNCTION_COMMAND);
        assertEquals(0x02, efc.getFunctionClass());
        assertEquals(0x00, efc.getFunctionOperand());
        assertEquals(DYNAMIC_TALKGROUP, efc.getFunctionArguments());
        assertTrue(efc.isIndividualRegroup());
        assertFalse(efc.isIndividualRegroupCancel());
        assertRadio(efc.getTargetAddress(), TARGET, Role.TO);

        TalkgroupIdentifier talkgroup = assertInstanceOf(TalkgroupIdentifier.class, efc.getDynamicTalkgroup());
        assertEquals(DYNAMIC_TALKGROUP, talkgroup.getValue());
        //The regrouped radio is the only identifier and carries role TO, so the event TO field shows the radio, not
        //the dynamic talkgroup, which the identifier collection would otherwise prefer.  The talkgroup stays in the
        //description text.
        assertEquals(List.of(efc.getTargetAddress()), efc.getIdentifiers());
        assertTrue(efc.toString().contains("INDIVIDUAL REGROUP TO TALKGROUP:" + DYNAMIC_TALKGROUP), efc.toString());
        assertTrue(efc.toString().contains("FOR RADIO:" + TARGET), efc.toString());

        List<IDecodeEvent> events = decodeEvents(tsbk);
        assertEquals(1, events.size(), events.toString());
        assertEquals(DecodeEventType.COMMAND, events.getFirst().getEventType());
        assertEquals("INDIVIDUAL REGROUP RADIO:" + TARGET + " TO TALKGROUP:" + DYNAMIC_TALKGROUP,
            events.getFirst().getDetails());
        assertRadio(events.getFirst().getIdentifierCollection().getToIdentifier(), TARGET, Role.TO);

        assertEquals(emptyActivitySummary(), activitySummary(tsbk));
    }

    /**
     * Class $02 operand $01 returns the target radio to its own talkgroup; the arguments are null (AABH 3.5.3).  It
     * doesn't end a patch.
     */
    @Test
    public void extendedFunctionCommandIndividualRegroupCancel()
    {
        TSBKMessage tsbk = decode(extendedFunction(0x02, 0x01, 0));
        MotorolaExtendedFunctionCommand efc = assertInstanceOf(MotorolaExtendedFunctionCommand.class, tsbk,
            tsbk.toString());
        assertMotorola(tsbk, Opcode.MOTOROLA_OSP_EXTENDED_FUNCTION_COMMAND);
        assertEquals(0x02, efc.getFunctionClass());
        assertEquals(0x01, efc.getFunctionOperand());
        assertFalse(efc.isIndividualRegroup());
        assertTrue(efc.isIndividualRegroupCancel());
        assertNull(efc.getDynamicTalkgroup());
        assertRadio(efc.getTargetAddress(), TARGET, Role.TO);
        assertEquals(List.of(efc.getTargetAddress()), efc.getIdentifiers());
        assertTrue(efc.toString().contains("INDIVIDUAL REGROUP CANCEL"), efc.toString());

        List<IDecodeEvent> events = decodeEvents(tsbk);
        assertEquals(1, events.size(), events.toString());
        assertEquals(DecodeEventType.COMMAND, events.getFirst().getEventType());
        assertEquals("INDIVIDUAL REGROUP CANCEL RADIO:" + TARGET, events.getFirst().getDetails());

        assertEquals(emptyActivitySummary(), activitySummary(tsbk));
    }

    /**
     * The SU's acknowledgement of an individual regroup carries the new dynamic talkgroup (AABH 4.2.2).
     */
    @Test
    public void extendedFunctionResponseIndividualRegroupAck()
    {
        BitSet bits = motorola(0x01);
        P25P1DecoderLSMTest.setValue(bits, 16, 8, 0x02);
        P25P1DecoderLSMTest.setValue(bits, 24, 8, 0x80);
        P25P1DecoderLSMTest.setValue(bits, 32, 24, DYNAMIC_TALKGROUP);
        P25P1DecoderLSMTest.setValue(bits, 56, 24, SOURCE);

        TSBKMessage tsbk = decode(bits, Direction.INBOUND);
        MotorolaExtendedFunctionResponse efr = assertInstanceOf(MotorolaExtendedFunctionResponse.class, tsbk,
            tsbk.toString());
        assertTrue(efr.isAcknowledgeIndividualRegroup());
        assertFalse(efr.isAcknowledgeIndividualRegroupCancel());
        assertEquals(DYNAMIC_TALKGROUP, efr.getDynamicTalkgroup().getValue());
        assertRadio(efr.getSourceAddress(), SOURCE, Role.FROM);
        assertEquals(List.of(efr.getSourceAddress(), efr.getDynamicTalkgroup()), efr.getIdentifiers());
        assertTrue(efr.toString().contains("ACKNOWLEDGE INDIVIDUAL REGROUP TALKGROUP:" + DYNAMIC_TALKGROUP),
            efr.toString());
        assertTrue(efr.toString().contains("FROM RADIO:" + SOURCE), efr.toString());
    }

    @Test
    public void extendedFunctionCommandOtherClass()
    {
        TSBKMessage tsbk = decode(extendedFunction(0x01, 0x05, 0xABCDEF));
        MotorolaExtendedFunctionCommand efc = assertInstanceOf(MotorolaExtendedFunctionCommand.class, tsbk,
            tsbk.toString());
        assertMotorola(tsbk, Opcode.MOTOROLA_OSP_EXTENDED_FUNCTION_COMMAND);
        assertEquals(0x01, efc.getFunctionClass());
        assertEquals(0x05, efc.getFunctionOperand());
        assertEquals(0xABCDEF, efc.getFunctionArguments());
        assertFalse(efc.isIndividualRegroup());
        assertFalse(efc.isIndividualRegroupCancel());
        assertNull(efc.getDynamicTalkgroup());
        assertEquals(List.of(efc.getTargetAddress()), efc.getIdentifiers());
        assertRadio(efc.getTargetAddress(), TARGET, Role.TO);

        List<IDecodeEvent> events = decodeEvents(tsbk);
        assertEquals(1, events.size(), events.toString());
        assertEquals(DecodeEventType.COMMAND, events.getFirst().getEventType());
        assertEquals("FUNCTION CLASS: 1 OPERAND:5 ARGUMENTS:" + 0xABCDEF, events.getFirst().getDetails());
    }

    @Test
    public void queuedResponse()
    {
        BitSet bits = motorola(0x06);
        bits.set(16); //Additional information valid
        bits.set(17); //Standard (non-Motorola) service type
        P25P1DecoderLSMTest.setValue(bits, 18, 6, Opcode.ISP_UNIT_TO_UNIT_VOICE_SERVICE_REQUEST.getCode());
        P25P1DecoderLSMTest.setValue(bits, 24, 8, 0x40); //Channel resources unavailable
        P25P1DecoderLSMTest.setValue(bits, 32, 24, 0xABCDEF);
        P25P1DecoderLSMTest.setValue(bits, 56, 24, TARGET);

        TSBKMessage tsbk = decode(bits);
        MotorolaQueuedResponse qr = assertInstanceOf(MotorolaQueuedResponse.class, tsbk, tsbk.toString());
        assertMotorola(tsbk, Opcode.MOTOROLA_OSP_QUEUED_RESPONSE);
        assertEquals(Opcode.ISP_UNIT_TO_UNIT_VOICE_SERVICE_REQUEST, qr.getQueuedServiceType());
        assertEquals(QueuedResponseReason.CHANNEL_RESOURCES_UNAVAILABLE, qr.getQueuedResponseReason());
        assertEquals("ABCDEF", qr.getAdditionalInfo());
        assertRadio(qr.getTargetAddress(), TARGET, Role.TO);
        assertEquals(List.of(qr.getTargetAddress()), qr.getIdentifiers());
        assertTrue(qr.toString().contains("INFO:ABCDEF"), qr.toString());

        List<IDecodeEvent> events = decodeEvents(tsbk);
        assertEquals(1, events.size(), events.toString());
        assertEquals(DecodeEventType.RESPONSE, events.getFirst().getEventType());
        assertEquals("QUEUED: " + Opcode.ISP_UNIT_TO_UNIT_VOICE_SERVICE_REQUEST.getDescription() + " REASON: " +
            QueuedResponseReason.CHANNEL_RESOURCES_UNAVAILABLE + " INFO: ABCDEF", events.getFirst().getDetails());
    }

    @Test
    public void acknowledgeResponse()
    {
        BitSet bits = motorola(0x08);
        //Service type 0x00: the acknowledged service is the inbound group regroup voice request the radio sent, not
        //the outbound group regroup add, so it resolves in the inbound direction.
        P25P1DecoderLSMTest.setValue(bits, 18, 6, Opcode.MOTOROLA_ISP_GROUP_REGROUP_VOICE_REQUEST.getCode());
        P25P1DecoderLSMTest.setValue(bits, 32, 24, SOURCE);
        P25P1DecoderLSMTest.setValue(bits, 56, 24, TARGET);

        TSBKMessage tsbk = decode(bits);
        MotorolaAcknowledgeResponse ar = assertInstanceOf(MotorolaAcknowledgeResponse.class, tsbk, tsbk.toString());
        assertMotorola(tsbk, Opcode.MOTOROLA_OSP_ACKNOWLEDGE_RESPONSE);
        assertEquals(Opcode.MOTOROLA_ISP_GROUP_REGROUP_VOICE_REQUEST, ar.getAcknowledgedService());
        assertRadio(ar.getSourceAddress(), SOURCE, Role.FROM);
        assertRadio(ar.getTargetAddress(), TARGET, Role.TO);
        assertEquals(List.of(ar.getTargetAddress(), ar.getSourceAddress()), ar.getIdentifiers());

        List<IDecodeEvent> events = decodeEvents(tsbk);
        assertEquals(1, events.size(), events.toString());
        assertEquals(DecodeEventType.ACKNOWLEDGE, events.getFirst().getEventType());
        assertEquals("ACKNOWLEDGE " + Opcode.MOTOROLA_ISP_GROUP_REGROUP_VOICE_REQUEST.getDescription(),
            events.getFirst().getDetails());
    }

    /**
     * Queued and deny responses carry the inbound service the radio requested.  The STP flag (bit 17) selects the
     * service type vendor: clear is a Motorola service type, so service type 0x00 is the group regroup voice request
     * and not the standard group voice service request it would otherwise read.
     */
    @Test
    public void queuedResponseMotorolaService()
    {
        BitSet bits = motorola(0x06);
        //STP (bit 17) left clear: Motorola service type.
        P25P1DecoderLSMTest.setValue(bits, 18, 6, Opcode.MOTOROLA_ISP_GROUP_REGROUP_VOICE_REQUEST.getCode());
        P25P1DecoderLSMTest.setValue(bits, 56, 24, TARGET);

        TSBKMessage tsbk = decode(bits);
        MotorolaQueuedResponse qr = assertInstanceOf(MotorolaQueuedResponse.class, tsbk, tsbk.toString());
        assertEquals(Opcode.MOTOROLA_ISP_GROUP_REGROUP_VOICE_REQUEST, qr.getQueuedServiceType());
    }

    @Test
    public void denyResponseServiceTypeVendor()
    {
        //STP clear: Motorola service type, so 0x00 is the group regroup voice request.
        BitSet motorolaBits = motorola(0x07);
        P25P1DecoderLSMTest.setValue(motorolaBits, 18, 6, Opcode.MOTOROLA_ISP_GROUP_REGROUP_VOICE_REQUEST.getCode());
        P25P1DecoderLSMTest.setValue(motorolaBits, 56, 24, TARGET);
        MotorolaDenyResponse motorolaDeny = assertInstanceOf(MotorolaDenyResponse.class, decode(motorolaBits));
        assertEquals(Opcode.MOTOROLA_ISP_GROUP_REGROUP_VOICE_REQUEST, motorolaDeny.getDeniedServiceType());

        //STP set: standard (non-Motorola) service type.
        BitSet standardBits = motorola(0x07);
        standardBits.set(17);
        P25P1DecoderLSMTest.setValue(standardBits, 18, 6, Opcode.ISP_UNIT_TO_UNIT_VOICE_SERVICE_REQUEST.getCode());
        P25P1DecoderLSMTest.setValue(standardBits, 56, 24, TARGET);
        MotorolaDenyResponse standardDeny = assertInstanceOf(MotorolaDenyResponse.class, decode(standardBits));
        assertEquals(Opcode.ISP_UNIT_TO_UNIT_VOICE_SERVICE_REQUEST, standardDeny.getDeniedServiceType());
    }

    /**
     * Every vendor and standard opcode with a code resolves back to itself, and every Motorola opcode is in the
     * Motorola message filter group.
     */
    @Test
    public void everyOpcodeResolves()
    {
        for(Opcode opcode : Opcode.values())
        {
            if(opcode.getCode() < 0)
            {
                continue;
            }

            String name = opcode.name();
            Vendor vendor = name.startsWith("MOTOROLA_") ? Vendor.MOTOROLA :
                (name.startsWith("HARRIS_") ? Vendor.HARRIS : Vendor.STANDARD);
            Direction direction = name.contains("ISP_") ? Direction.INBOUND : Direction.OUTBOUND;
            assertEquals(opcode, Opcode.fromValue(opcode.getCode(), direction, vendor), name);
        }

        for(Opcode opcode : Opcode.values())
        {
            if(opcode.name().startsWith("MOTOROLA_"))
            {
                assertTrue(Opcode.MOTOROLA.contains(opcode), opcode.name());
            }
        }
    }
}
