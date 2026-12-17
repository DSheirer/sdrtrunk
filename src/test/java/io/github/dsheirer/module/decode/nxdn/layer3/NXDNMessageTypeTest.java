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
package io.github.dsheirer.module.decode.nxdn.layer3;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.nxdn.layer2.LICH;
import io.github.dsheirer.module.decode.nxdn.layer3.call.VoiceCallAssignment;
import io.github.dsheirer.module.decode.nxdn.layer3.call.VoiceCallInitializationVector;
import org.junit.jupiter.api.Test;

/**
 * Message type lookups: each message type value maps to the type whose value it is.
 */
public class NXDNMessageTypeTest
{
    /**
     * Creates a layer 3 message with the 6-bit message type value in bits 2-7.
     */
    private static CorrectedBinaryMessage message(int typeValue, int size)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(size);
        message.load(2, 6, typeValue);
        return message;
    }

    /**
     * Message types that the CAI doesn't define for the channel and direction are not looked up: SITE_INFO is BCCH
     * only, FAIL_STAT_INFO is FACCH1/FACCH2 only, and VCALL_REC_RESP is inbound control channel only.
     */
    @Test
    void typesNotDefinedForTheChannel()
    {
        assertEquals(NXDNMessageType.UNKNOWN, NXDNMessageType.getTraffic(message(24, 176), LICH.RTCH_C_OUTBOUND_SINGLE_FACCH2));
        assertEquals(NXDNMessageType.UNKNOWN, NXDNMessageType.getTraffic(message(24, 72), LICH.RTCH_C_OUTBOUND_SUPER_VOICE_VOICE));
        assertEquals(NXDNMessageType.UNKNOWN, NXDNMessageType.getControl(message(28, 144), LICH.RCCH_OUTBOUND_SINGLE_CAC_NORMAL));
        assertEquals(NXDNMessageType.UNKNOWN, NXDNMessageType.getTraffic(message(2, 80), LICH.RTCH_INBOUND_SINGLE_FACCH1_FACCH1));

        //The defined channels for the same values
        assertEquals(NXDNMessageType.CONTROL_OUT_24_BC_SITE_INFORMATION,
                NXDNMessageType.getControl(message(24, 144), LICH.RCCH_OUTBOUND_SINGLE_CAC_NORMAL));
        assertEquals(NXDNMessageType.TRAFFIC_OUT_28_BC_FAILURE_STATUS_INFORMATION,
                NXDNMessageType.getTraffic(message(28, 176), LICH.RTCH_C_OUTBOUND_SINGLE_FACCH2));
        assertEquals(NXDNMessageType.CONTROL_IN_02_CC_VOICE_CALL_RECEPTION_RESPONSE,
                NXDNMessageType.getControl(message(2, 96), LICH.RCCH_INBOUND_SINGLE_CAC_SHORT));
    }

    @Test
    void typeDInitializationVectorAndAssignment()
    {
        LICH lich = LICH.RTCH_2_OUTBOUND_SINGLE_FACCH1_FACCH1;

        NXDNMessageType iv = NXDNMessageType.getTypeD(message(3, 80), lich);
        assertEquals(NXDNMessageType.TYPE_D_OUT_03_CC_VOICE_CALL_INITIALIZATION_VECTOR, iv);
        assertInstanceOf(VoiceCallInitializationVector.class, NXDNMessageFactory.get(iv, message(3, 80), 0, 0, lich));

        NXDNMessageType assignment = NXDNMessageType.getTypeD(message(4, 80), lich);
        assertEquals(NXDNMessageType.TYPE_D_OUT_04_CC_VOICE_CALL_ASSIGNMENT, assignment);
        assertInstanceOf(VoiceCallAssignment.class, NXDNMessageFactory.get(assignment, message(4, 80), 0, 0, lich));

        //Type-D has no outbound message type 2
        assertEquals(NXDNMessageType.TYPE_D_OUT_UNKNOWN, NXDNMessageType.getTypeD(message(2, 80), lich));

        //Inbound uses the same values
        LICH inbound = LICH.RTCH_2_INBOUND_SINGLE_FACCH1_FACCH1;
        assertEquals(NXDNMessageType.TYPE_D_IN_03_CC_VOICE_CALL_INITIALIZATION_VECTOR,
                NXDNMessageType.getTypeD(message(3, 80), inbound));
        assertEquals(NXDNMessageType.TYPE_D_IN_04_CC_VOICE_CALL_REQUEST, NXDNMessageType.getTypeD(message(4, 80), inbound));
    }

    /**
     * Every looked-up type carries the value it was looked up by, for every value 0-62 in every direction.
     */
    @Test
    void lookedUpTypeValueMatches()
    {
        for(int value = 0; value < 63; value++)
        {
            CorrectedBinaryMessage message = message(value, 176);
            check(value, NXDNMessageType.getControl(message, LICH.RCCH_OUTBOUND_SINGLE_CAC_NORMAL));
            check(value, NXDNMessageType.getControl(message, LICH.RCCH_INBOUND_SINGLE_CAC_LONG));
            check(value, NXDNMessageType.getTraffic(message, LICH.RTCH_OUTBOUND_SINGLE_FACCH2));
            check(value, NXDNMessageType.getTraffic(message, LICH.RTCH_INBOUND_SINGLE_FACCH2));
            check(value, NXDNMessageType.getTypeD(message, LICH.RTCH_2_OUTBOUND_SINGLE_FACCH1_FACCH1));
            check(value, NXDNMessageType.getTypeD(message, LICH.RTCH_2_INBOUND_SINGLE_FACCH1_FACCH1));
        }
    }

    private static void check(int value, NXDNMessageType type)
    {
        if(type.getValue() >= 0)
        {
            assertEquals(value, type.getValue(), "Value " + value + " looked up as " + type);
        }
    }
}
