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
import io.github.dsheirer.identifier.patch.PatchGroup;
import io.github.dsheirer.identifier.patch.PatchGroupIdentifier;
import io.github.dsheirer.identifier.radio.RadioIdentifier;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.Opcode;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.TSBKMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.TSBKMessageFactory;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.motorola.osp.MotorolaAcknowledgeResponse;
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
    private static final int SUPERGROUP = 1234;

    /**
     * Encodes the TSBK the way it's sent and decodes it with the TSBK message factory.
     * @param tsbk with the first 80 bits populated
     */
    private static TSBKMessage decode(BitSet tsbk)
    {
        List<Dibit> dibits = P25P1DecoderLSMTest.encodeTSBK(tsbk);
        CorrectedBinaryMessage raw = new CorrectedBinaryMessage(dibits.size() * 2);

        for(int x = 0; x < dibits.size(); x++)
        {
            raw.set(2 * x, dibits.get(x).getBit1());
            raw.set(2 * x + 1, dibits.get(x).getBit2());
        }

        return TSBKMessageFactory.create(Direction.OUTBOUND, P25P1DataUnitID.TRUNKING_SIGNALING_BLOCK_1, raw, NAC, 0L);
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

    @Test
    public void extendedFunctionCommandSupergroupCreate()
    {
        TSBKMessage tsbk = decode(extendedFunction(0x02, 0x00, SUPERGROUP));
        MotorolaExtendedFunctionCommand efc = assertInstanceOf(MotorolaExtendedFunctionCommand.class, tsbk,
            tsbk.toString());
        assertMotorola(tsbk, Opcode.MOTOROLA_OSP_EXTENDED_FUNCTION_COMMAND);
        assertEquals(0x02, efc.getFunctionClass());
        assertEquals(0x00, efc.getFunctionOperand());
        assertEquals(SUPERGROUP, efc.getFunctionArguments());
        assertTrue(efc.isSupergroupCreate());
        assertFalse(efc.isSupergroupCancel());
        assertRadio(efc.getTargetAddress(), TARGET, Role.FROM);

        PatchGroupIdentifier supergroup = assertInstanceOf(PatchGroupIdentifier.class, efc.getSuperGroup());
        PatchGroup patchGroup = supergroup.getValue();
        assertEquals(SUPERGROUP, patchGroup.getPatchGroup().getValue());
        assertEquals(1, patchGroup.getPatchedRadioIdentifiers().size());
        assertRadio(patchGroup.getPatchedRadioIdentifiers().getFirst(), TARGET, Role.FROM);

        assertEquals(List.of(efc.getTargetAddress(), efc.getSuperGroup()), efc.getIdentifiers());
        assertTrue(efc.toString().contains("CREATE SUPERGROUP:"), efc.toString());
        assertTrue(efc.toString().contains("FOR RADIO:" + TARGET), efc.toString());

        List<IDecodeEvent> events = decodeEvents(tsbk);
        assertEquals(1, events.size(), events.toString());
        assertEquals(DecodeEventType.COMMAND, events.getFirst().getEventType());
        assertTrue(events.getFirst().getDetails().startsWith("CREATE SUPERGROUP:"), events.getFirst().getDetails());
    }

    @Test
    public void extendedFunctionCommandSupergroupCancel()
    {
        TSBKMessage tsbk = decode(extendedFunction(0x02, 0x01, SUPERGROUP));
        MotorolaExtendedFunctionCommand efc = assertInstanceOf(MotorolaExtendedFunctionCommand.class, tsbk,
            tsbk.toString());
        assertMotorola(tsbk, Opcode.MOTOROLA_OSP_EXTENDED_FUNCTION_COMMAND);
        assertEquals(0x02, efc.getFunctionClass());
        assertEquals(0x01, efc.getFunctionOperand());
        assertEquals(SUPERGROUP, efc.getFunctionArguments());
        assertFalse(efc.isSupergroupCreate());
        assertTrue(efc.isSupergroupCancel());
        assertRadio(efc.getTargetAddress(), TARGET, Role.FROM);
        assertEquals(SUPERGROUP, efc.getSuperGroup().getValue().getPatchGroup().getValue());
        assertTrue(efc.getSuperGroup().getValue().getPatchedRadioIdentifiers().isEmpty());
        assertTrue(efc.toString().contains("CANCEL SUPERGROUP:"), efc.toString());

        List<IDecodeEvent> events = decodeEvents(tsbk);
        assertEquals(1, events.size(), events.toString());
        assertEquals(DecodeEventType.COMMAND, events.getFirst().getEventType());
        assertTrue(events.getFirst().getDetails().startsWith("CANCEL SUPERGROUP:"), events.getFirst().getDetails());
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
        assertFalse(efc.isSupergroupCreate());
        assertFalse(efc.isSupergroupCancel());
        assertEquals(List.of(efc.getTargetAddress()), efc.getIdentifiers());
        assertRadio(efc.getTargetAddress(), TARGET, Role.FROM);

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
        P25P1DecoderLSMTest.setValue(bits, 18, 6, Opcode.MOTOROLA_OSP_GROUP_REGROUP_ADD.getCode());
        P25P1DecoderLSMTest.setValue(bits, 32, 24, SOURCE);
        P25P1DecoderLSMTest.setValue(bits, 56, 24, TARGET);

        TSBKMessage tsbk = decode(bits);
        MotorolaAcknowledgeResponse ar = assertInstanceOf(MotorolaAcknowledgeResponse.class, tsbk, tsbk.toString());
        assertMotorola(tsbk, Opcode.MOTOROLA_OSP_ACKNOWLEDGE_RESPONSE);
        assertEquals(Opcode.MOTOROLA_OSP_GROUP_REGROUP_ADD, ar.getAcknowledgedService());
        assertRadio(ar.getSourceAddress(), SOURCE, Role.FROM);
        assertRadio(ar.getTargetAddress(), TARGET, Role.TO);
        assertEquals(List.of(ar.getTargetAddress(), ar.getSourceAddress()), ar.getIdentifiers());

        List<IDecodeEvent> events = decodeEvents(tsbk);
        assertEquals(1, events.size(), events.toString());
        assertEquals(DecodeEventType.ACKNOWLEDGE, events.getFirst().getEventType());
        assertEquals("ACKNOWLEDGE " + Opcode.MOTOROLA_OSP_GROUP_REGROUP_ADD.getDescription(),
            events.getFirst().getDetails());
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
