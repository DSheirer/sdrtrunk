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
package io.github.dsheirer.module.decode.dmr;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.dmr.message.data.DataMessage;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.CSBKMessage;
import io.github.dsheirer.module.decode.dmr.message.data.header.PiHeader;
import io.github.dsheirer.module.decode.dmr.message.data.header.UnconfirmedDataHeader;
import io.github.dsheirer.module.decode.dmr.message.data.lc.full.EncryptionParameters;
import io.github.dsheirer.module.decode.dmr.message.data.usb.USBData;
import io.github.dsheirer.module.decode.dmr.message.type.DataType;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static io.github.dsheirer.module.decode.dmr.DMRBurstTestUtility.createBurst;
import static io.github.dsheirer.module.decode.dmr.DMRBurstTestUtility.createInterleavedBPTC;
import static io.github.dsheirer.module.decode.dmr.DMRBurstTestUtility.frame;
import static io.github.dsheirer.module.decode.dmr.DMRBurstTestUtility.toSoftSymbols;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CRC-CCITT data type CRC masks (ETSI TS 102 361-1 B.3.12) as applied by the DMR message classes.
 */
public class DMRDataTypeCRCMaskTest
{
    private static final int COLOR_CODE = 1;
    private static final int PI_HEADER_MASK = 0x6969;
    private static final int DATA_HEADER_MASK = 0xCCCC;
    private static final int USBD_MASK = 0x3333;

    /**
     * Motorola Capacity Plus CSBK received from a DMR control channel.
     */
    private static final String RECEIVED_CSBK = "BE10C2800100000000001351";

    /**
     * Places the inverted CRC-CCITT remainder XOR the mask in bits 80-95, computed bit by bit.
     */
    private static void setCRC(BinaryMessage payload, int mask)
    {
        int register = 0;

        for(int x = 0; x < 80; x++)
        {
            boolean feedback = ((register & 0x8000) != 0) ^ payload.get(x);
            register = (register << 1) & 0xFFFF;

            if(feedback)
            {
                register ^= 0x1021;
            }
        }

        payload.load(80, 16, register ^ 0xFFFF ^ mask);
    }

    private static BinaryMessage randomPayload(Random random)
    {
        BinaryMessage payload = new BinaryMessage(96);

        for(int x = 0; x < 80; x++)
        {
            if(random.nextBoolean())
            {
                payload.set(x);
            }
        }

        return payload;
    }

    /**
     * Unconfirmed data header payload: data packet format 2 in bits 4-7.
     */
    private static BinaryMessage dataHeaderPayload(Random random, int mask)
    {
        BinaryMessage payload = randomPayload(random);
        payload.load(4, 4, 2);
        setCRC(payload, mask);
        return payload;
    }

    private static DataMessage decode(BinaryMessage payload, DataType dataType)
    {
        List<IMessage> messages = frame(toSoftSymbols(createBurst(createInterleavedBPTC(payload), COLOR_CODE,
            dataType)));
        DataMessage dataMessage = null;

        for(IMessage message : messages)
        {
            if(message instanceof DataMessage data)
            {
                dataMessage = data;
            }
        }

        assertEquals(dataType, dataMessage.getSlotType().getDataType());
        assertEquals(COLOR_CODE, dataMessage.getSlotType().getColorCode());
        return dataMessage;
    }

    @Test
    void receivedCSBK()
    {
        DataMessage csbk = decode(BinaryMessage.loadHex(RECEIVED_CSBK), DataType.CSBK);
        assertInstanceOf(CSBKMessage.class, csbk);
        assertTrue(csbk.isValid());
        assertEquals(RECEIVED_CSBK, csbk.getMessage().toHexString());
        assertEquals(0, csbk.getMessage().getCorrectedBitCount());
    }

    @Test
    void receivedCSBKSingleBitErrorsAreCorrected()
    {
        for(int x = 0; x < 96; x++)
        {
            BinaryMessage payload = BinaryMessage.loadHex(RECEIVED_CSBK);
            payload.flip(x);
            DataMessage csbk = decode(payload, DataType.CSBK);
            assertInstanceOf(CSBKMessage.class, csbk, "Bit " + x);
            assertTrue(csbk.isValid(), "Bit " + x);
            assertEquals(RECEIVED_CSBK, csbk.getMessage().toHexString(), "Bit " + x);
            assertEquals(1, csbk.getMessage().getCorrectedBitCount(), "Bit " + x);
        }
    }

    @Test
    void piHeader()
    {
        Random random = new Random(1);

        for(int x = 0; x < 20; x++)
        {
            BinaryMessage payload = randomPayload(random);
            setCRC(payload, PI_HEADER_MASK);
            String hex = payload.toHexString();

            EncryptionParameters parameters = new EncryptionParameters(CorrectedBinaryMessage.loadHex(hex), 0, 1);
            assertTrue(parameters.isValid(), hex);
            assertEquals(hex, parameters.getMessage().toHexString(), hex);

            DataMessage pi = decode(payload, DataType.PI_HEADER);
            assertInstanceOf(PiHeader.class, pi, hex);
            assertTrue(((PiHeader)pi).getLCMessage().isValid(), hex);

            //The inverted mask
            BinaryMessage inverted = BinaryMessage.loadHex(hex);
            setCRC(inverted, PI_HEADER_MASK ^ 0xFFFF);
            assertFalse(new EncryptionParameters(new CorrectedBinaryMessage(inverted), 0, 1).isValid(), hex);
        }
    }

    @Test
    void dataHeaderAndUnifiedSingleBlockData()
    {
        Random random = new Random(2);

        for(int x = 0; x < 20; x++)
        {
            BinaryMessage header = dataHeaderPayload(random, DATA_HEADER_MASK);
            DataMessage dataHeader = decode(header, DataType.DATA_HEADER);
            assertInstanceOf(UnconfirmedDataHeader.class, dataHeader, header.toHexString());
            assertTrue(dataHeader.isValid(), header.toHexString());

            //A data header sent with the USBD mask (its inverse) fails
            BinaryMessage usbdMasked = dataHeaderPayload(random, USBD_MASK);
            DataMessage aliased = decode(usbdMasked, DataType.DATA_HEADER);
            assertInstanceOf(UnconfirmedDataHeader.class, aliased, usbdMasked.toHexString());
            assertFalse(aliased.isValid(), usbdMasked.toHexString());

            BinaryMessage usbd = randomPayload(random);
            setCRC(usbd, USBD_MASK);
            DataMessage usbData = decode(usbd, DataType.USB_DATA);
            assertInstanceOf(USBData.class, usbData, usbd.toHexString());
            assertTrue(usbData.isValid(), usbd.toHexString());

            BinaryMessage headerMasked = randomPayload(random);
            setCRC(headerMasked, DATA_HEADER_MASK);
            DataMessage usbAliased = decode(headerMasked, DataType.USB_DATA);
            assertInstanceOf(USBData.class, usbAliased, headerMasked.toHexString());
            assertFalse(usbAliased.isValid(), headerMasked.toHexString());
        }
    }
}
