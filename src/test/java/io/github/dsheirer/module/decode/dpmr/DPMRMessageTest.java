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

package io.github.dsheirer.module.decode.dpmr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.dpmr.identifier.DPMRAddress;
import io.github.dsheirer.module.decode.dpmr.message.CommunicationFormat;
import io.github.dsheirer.module.decode.dpmr.message.CommunicationMode;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessage;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageFactory;
import io.github.dsheirer.module.decode.dpmr.message.UDTFormat;
import io.github.dsheirer.module.decode.dpmr.message.broadcast.BroadcastAloha;
import io.github.dsheirer.module.decode.dpmr.message.broadcast.BroadcastGotoChannel;
import io.github.dsheirer.module.decode.dpmr.message.broadcast.BroadcastRealTime;
import io.github.dsheirer.module.decode.dpmr.message.data.AppendedData;
import io.github.dsheirer.module.decode.dpmr.message.data.ShortData;
import io.github.dsheirer.module.decode.dpmr.message.header.Acknowledgement;
import io.github.dsheirer.module.decode.dpmr.message.header.Ahoy;
import io.github.dsheirer.module.decode.dpmr.message.header.CommunicationsStartHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.GuardMessage;
import io.github.dsheirer.module.decode.dpmr.message.header.IdleMessage;
import io.github.dsheirer.module.decode.dpmr.message.header.PreservationMessage;
import io.github.dsheirer.module.decode.dpmr.message.header.RandomAccessRequest;
import io.github.dsheirer.module.decode.dpmr.message.header.RepeatLastAckHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.ShortDataDeliveryHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.StatusDeliveryHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.UDTHeader;
import io.github.dsheirer.module.decode.dpmr.message.payload.CallAddressTracker;
import io.github.dsheirer.module.decode.dpmr.message.payload.ControlChannel;
import io.github.dsheirer.module.decode.dpmr.message.payload.EndFrame;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * dPMR message parsing: the message factory selects the message class from the field content and the message classes
 * parse the fields.
 */
public class DPMRMessageTest
{
    private static final int CALLED = 0x123456;
    private static final int CALLING = 0x654321;

    /**
     * Message information field with the standard layout.
     */
    private static BinaryMessage information(int messageType, int called, int calling, int mode, int format,
                                             boolean emergency, int miType, int miDetail)
    {
        BinaryMessage mi = new BinaryMessage(72);
        mi.load(0, 4, messageType);
        mi.load(4, 24, called);
        mi.load(28, 24, calling);
        mi.load(52, 3, mode);
        mi.load(55, 2, 0);
        mi.load(57, 2, format);

        if(emergency)
        {
            mi.set(59);
        }

        mi.load(61, 3, miType);
        mi.load(64, 8, miDetail);
        return mi;
    }

    /**
     * Creates the message through the channel coding and the factory, as received.
     */
    private static DPMRMessage create(BinaryMessage information)
    {
        return new DPMRMessageFactory().createMessageFrame(DPMRTestEncoder.encodeMessageFrame(information, 7), 1L,
            false, -1);
    }

    @Test
    void communicationsStartHeader()
    {
        DPMRMessage message = create(information(0, CALLED, CALLING, 0, 1, true, 0, 0));
        CommunicationsStartHeader header = assertInstanceOf(CommunicationsStartHeader.class, message);
        assertTrue(header.isValid());
        assertEquals(7, header.getChannelCode());
        assertEquals(CALLED, header.getCalledParty().getValue());
        assertEquals(CALLING, header.getCallingParty().getValue());
        assertEquals(CommunicationMode.VOICE, header.getCommunicationMode());
        assertEquals(CommunicationFormat.PEER_TO_PEER, header.getCommunicationFormat());
        assertTrue(header.isEmergency());
        assertFalse(header.isPowersave());
    }

    @Test
    void receivedPowersaveHeader()
    {
        DPMRMessage message = create(DPMRTestEncoder.fromHex(DPMRCodingTest.RECEIVED_HEADER_INFORMATION));
        CommunicationsStartHeader header = assertInstanceOf(CommunicationsStartHeader.class, message);
        assertTrue(header.isPowersave());
        assertEquals(8, header.getWakeUpCount());
        assertEquals(0x57FFFF, header.getCalledParty().getValue());
        assertEquals(0x57FFFF, header.getCallingParty().getValue());
    }

    @Test
    void factorySelectsMessageClass()
    {
        assertInstanceOf(StatusDeliveryHeader.class, create(information(0, CALLED, CALLING, 2, 1, false, 1, 0)));
        assertInstanceOf(ShortDataDeliveryHeader.class, create(information(1, CALLED, CALLING, 6, 1, false, 0, 0x45)));
        assertInstanceOf(RepeatLastAckHeader.class, create(information(1, CALLED, DPMRAddress.RLAI, 0, 1, false, 0, 0)));
        assertInstanceOf(Acknowledgement.class, create(information(3, CALLED, CALLING, 0, 1, false, 1, 0x70)));
        assertInstanceOf(IdleMessage.class, create(information(4, CALLED, CALLING, 0, 3, false, 0, 0)));
        assertInstanceOf(GuardMessage.class, create(information(4, CALLED, CALLING, 0, 3, false, 1, 0)));
        assertInstanceOf(UDTHeader.class, create(information(14, CALLED, CALLING, 4, 1, false, 0, 0x40)));
        assertInstanceOf(Ahoy.class, create(information(12, CALLED, CALLING, 0, 3, false, 0, 0)));
        assertInstanceOf(RandomAccessRequest.class, create(information(12, CALLED, CALLING, 0, 2, false, 0, 0)));

        BinaryMessage preservation = information(4, CALLED, CALLING, 0, 3, false, 0, 0);
        preservation.set(60);
        assertInstanceOf(PreservationMessage.class, create(preservation));
    }

    @Test
    void acknowledgementReason()
    {
        Acknowledgement ack = (Acknowledgement)create(information(3, CALLED, CALLING, 0, 1, false, 3, 0x5E));
        assertEquals("NACK DENIED", ack.getAcknowledgementType());
        assertEquals("CALLED PARTY BUSY/NOT QUEUED", ack.getReason());
        assertFalse(ack.isPositive());
    }

    @Test
    void gotoChannelFrequency()
    {
        BinaryMessage mi = new BinaryMessage(72);
        mi.load(0, 4, 11);
        mi.load(4, 24, CALLED);
        mi.load(28, 15, 1000);          //FT: transmit channel 1000
        int receiveChannel = 1001;
        mi.load(43, 9, receiveChannel >> 6);
        mi.load(55, 6, receiveChannel & 0x3F);
        mi.load(52, 3, 0);              //Voice
        mi.load(61, 3, 3);              //Goto channel
        mi.set(64);                     //5.0 kHz separation
        mi.load(65, 4, 5);              //400 MHz band
        BroadcastGotoChannel gotoChannel = assertInstanceOf(BroadcastGotoChannel.class, create(mi));
        assertEquals(405_000_000L, gotoChannel.getTransmitFrequency());
        assertEquals(405_005_000L, gotoChannel.getReceiveFrequency());
        assertEquals(CALLED, gotoChannel.getCalledParty().getValue());
    }

    @Test
    void alohaAndRealTime()
    {
        BinaryMessage aloha = new BinaryMessage(72);
        aloha.load(0, 4, 11);
        aloha.load(28, 14, 0x1234);
        aloha.set(70);
        BroadcastAloha broadcastAloha = assertInstanceOf(BroadcastAloha.class, create(aloha));
        assertEquals(0x1234, broadcastAloha.getSystemIdentityCode());
        assertTrue(broadcastAloha.isNetworkConnected());

        BinaryMessage time = new BinaryMessage(72);
        time.load(0, 4, 11);
        time.load(4, 4, 3);             //Real time announcement
        time.load(8, 4, 12);            //December
        time.load(12, 5, 12);           //12th
        time.load(17, 3, 7);            //Saturday
        time.load(20, 5, 13);
        time.load(25, 6, 45);
        time.load(31, 6, 30);
        time.load(61, 3, 1);            //Announcement
        BroadcastRealTime realTime = assertInstanceOf(BroadcastRealTime.class, create(time));
        assertEquals("12/12 SAT 13:45:30 UTC", realTime.getDateTime());
    }

    @Test
    void controlChannelAddressAssembly()
    {
        CallAddressTracker tracker = new CallAddressTracker();
        int[] fragments = {CALLED >> 12, CALLED & 0xFFF, CALLING >> 12, CALLING & 0xFFF};

        for(int frame = 0; frame < 4; frame++)
        {
            CorrectedBinaryMessage cch = new CorrectedBinaryMessage(41);
            cch.load(0, 2, frame);
            cch.load(2, 12, fragments[frame]);
            cch.load(19, 2, 1);
            ControlChannel controlChannel = new ControlChannel(cch, 1L, true);
            assertEquals(frame < 2, controlChannel.isCalledPartyFragment());
            tracker.update(controlChannel);
        }

        assertEquals(CALLED, tracker.getCalledParty());
        assertEquals(CALLING, tracker.getCallingParty());
    }

    @Test
    void endFrameStatus()
    {
        CorrectedBinaryMessage end = new CorrectedBinaryMessage(17);
        end.load(0, 2, 1);              //Status message
        end.load(2, 2, 1);              //Acknowledgement requested
        end.load(4, 4, 2);              //80 ms
        end.load(8, 5, 17);
        EndFrame endFrame = new EndFrame(end, 1L, true);
        assertTrue(endFrame.hasStatus());
        assertEquals(17, endFrame.getStatus());
        assertTrue(endFrame.isAcknowledgementRequested());
        assertEquals(80, endFrame.getTransmitWait());
    }

    @Test
    void shortDataReassembly()
    {
        List<IMessage> messages = new ArrayList<>();
        DPMRMessageProcessor processor = new DPMRMessageProcessor();
        processor.setMessageListener(messages::add);
        DPMRMessageFactory factory = new DPMRMessageFactory();

        //UDT header: ISO 8 bit text (format 4), 2 appended data frames (UAD = 1), 11 symbols
        BinaryMessage header = information(14, CALLED, CALLING, 4, 1, false, 0, (1 << 6) | 11);
        DPMRMessage udt = factory.createMessageFrame(DPMRTestEncoder.encodeMessageFrame(header, 1), 1L, false, -1);
        assertEquals(2, ((UDTHeader)udt).getAppendedDataCount());
        assertEquals(UDTFormat.ISO_8, ((UDTHeader)udt).getUDTFormat());
        processor.receive(udt);

        String[] blocks = {"HELLO WO", "RLD     "};

        for(int index = 0; index < blocks.length; index++)
        {
            BinaryMessage appended = new BinaryMessage(72);
            appended.load(0, 4, 15);
            appended.load(5, 3, 4);

            for(int x = 0; x < 8; x++)
            {
                appended.load(8 + x * 8, 8, blocks[index].charAt(x));
            }

            DPMRMessage message = factory.createMessageFrame(DPMRTestEncoder.encodeMessageFrame(appended, 1), 2L,
                false, index);
            AppendedData appendedData = assertInstanceOf(AppendedData.class, message);
            assertEquals(blocks[index], appendedData.getText());
            processor.receive(message);
        }

        ShortData shortData = messages.stream().filter(ShortData.class::isInstance).map(ShortData.class::cast)
            .findFirst().orElseThrow();
        assertEquals("HELLO WORLD", shortData.getText());
        assertEquals(2, shortData.getIdentifiers().size());
    }
}
