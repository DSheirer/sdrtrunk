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

package io.github.dsheirer.module.decode.p25.phase2;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.edac.CRCP25;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.DataUnitID;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.ISCHSequence;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.SuperframeSequence;
import io.github.dsheirer.module.decode.p25.phase2.message.SuperFrameFragment;
import io.github.dsheirer.module.decode.p25.phase2.message.isch.IISCH;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessageFactory;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacPduType;
import io.github.dsheirer.module.decode.p25.phase2.timeslot.AbstractSignalingTimeslot;
import io.github.dsheirer.module.decode.p25.phase2.timeslot.Timeslot;
import io.github.dsheirer.protocol.Protocol;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * JUnit tests for the place in the ultraframe that the message processor gives each MAC message: from a valid voice
 * channel I-ISCH of the fragment, else carried on from the fragment before it in the same superframe
 * (TIA-102.BBAC-A 3.1.2 Figure 2, 5.5.1.4).
 */
public class P25P2MessageProcessorUltraframeTest
{
    private static final int[] PDU_TYPE = {0, 1, 2};
    private static final int[] SACCH_CRC = {168, 169, 170, 171, 172, 173, 174, 175, 176, 177, 178, 179};
    //I-ISCH signaling information (TIA-102.BBAC-A Figure 19), bit 8 first
    private static final IntField LCH_TYPE = IntField.range(0, 1);
    private static final IntField ISCH_LOCATION = IntField.range(4, 5);
    private static final IntField ULTRAFRAME_COUNT = IntField.range(7, 8);
    private static final int VCH = 0;
    private static final int LCCH = 3;

    /**
     * SACCH timeslot carrying the MAC message.
     */
    private static class TestSacch extends AbstractSignalingTimeslot
    {
        private final List<MacMessage> mMacMessages;

        TestSacch(MacMessage macMessage)
        {
            super(new CorrectedBinaryMessage(320), DataUnitID.SCRAMBLED_SACCH, macMessage.getTimeslot(), 0L);
            mMacMessages = List.of(macMessage);
        }

        @Override
        public List<MacMessage> getMacMessages()
        {
            return mMacMessages;
        }
    }

    /**
     * Fragment with the two I-ISCH, the fragment sequence and the timeslots given.
     */
    private static class TestFragment extends SuperFrameFragment
    {
        private final IISCH mIISCH1;
        private final IISCH mIISCH2;
        private final ISCHSequence mIschSequence;
        private final List<Timeslot> mTimeslots;

        TestFragment(IISCH iisch1, IISCH iisch2, ISCHSequence ischSequence, List<Timeslot> timeslots)
        {
            super(new CorrectedBinaryMessage(1440), 0L, null);
            mIISCH1 = iisch1;
            mIISCH2 = iisch2;
            mIschSequence = ischSequence;
            mTimeslots = timeslots;
        }

        @Override
        public IISCH getIISCH1()
        {
            return mIISCH1;
        }

        @Override
        public IISCH getIISCH2()
        {
            return mIISCH2;
        }

        @Override
        public ISCHSequence getIschSequence()
        {
            return mIschSequence;
        }

        @Override
        public List<Timeslot> getTimeslots()
        {
            return mTimeslots;
        }
    }

    /**
     * Decoded I-ISCH for the LCH type, fragment sequence (0-2) and ultraframe count (0-3).
     */
    private static IISCH iisch(int lchType, int fragment, int ultraframeCount)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(9);
        message.setInt(lchType, LCH_TYPE);
        message.setInt(fragment, ISCH_LOCATION);
        message.setInt(ultraframeCount, ULTRAFRAME_COUNT);
        return new IISCH(message, 0, 1, 0L);
    }

    /**
     * I-ISCH that failed to decode.
     */
    private static IISCH invalid()
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(9);
        message.setCorrectedBitCount(8);
        return new IISCH(message, 0, 1, 0L);
    }

    /**
     * SACCH MAC message: a MAC IDLE PDU with a null information message.
     */
    private static MacMessage sacch()
    {
        CorrectedBinaryMessage pdu = new CorrectedBinaryMessage(180);
        pdu.setInt(MacPduType.MAC_3_IDLE.ordinal(), PDU_TYPE);

        for(int crc = 0; crc < 4096; crc++)
        {
            pdu.setInt(crc, SACCH_CRC);

            if(CRCP25.crc12_SACCH(pdu))
            {
                break;
            }
        }

        return MacMessageFactory.create(1, DataUnitID.SCRAMBLED_SACCH, pdu, 0L, 168).get(0);
    }

    /**
     * Processes the fragments and gives the place in the ultraframe of the SACCH message in each, in order.
     */
    private static List<SuperframeSequence> places(IMessage... messages)
    {
        P25P2MessageProcessor processor = new P25P2MessageProcessor();
        processor.setMessageListener(message -> {});
        List<SuperframeSequence> places = new ArrayList<>();

        for(IMessage message : messages)
        {
            if(message instanceof TestFragment fragment)
            {
                processor.receive(fragment);
                MacMessage macMessage = ((TestSacch)fragment.getTimeslots().get(0)).getMacMessages().get(0);
                places.add(macMessage.getSuperframeSequence());
            }
            else
            {
                processor.receive(message);
            }
        }

        return places;
    }

    private static TestFragment fragment(IISCH iisch1, IISCH iisch2, ISCHSequence ischSequence)
    {
        return new TestFragment(iisch1, iisch2, ischSequence, List.of(new TestSacch(sacch())));
    }

    private static SyncLossMessage syncLoss()
    {
        return new SyncLossMessage(0L, 1440, Protocol.APCO25_PHASE2);
    }

    @Test
    public void placeFromTheFragmentsIisch()
    {
        assertEquals(List.of(SuperframeSequence.SUPERFRAME_4, SuperframeSequence.SUPERFRAME_1), places(
            fragment(iisch(VCH, 2, 3), iisch(VCH, 2, 3), ISCHSequence.ISCH_3),
            fragment(invalid(), iisch(VCH, 0, 0), ISCHSequence.ISCH_1)));
    }

    @Test
    public void placeCarriedOnToTheFinalFragment()
    {
        assertEquals(List.of(SuperframeSequence.SUPERFRAME_4, SuperframeSequence.SUPERFRAME_4,
            SuperframeSequence.SUPERFRAME_4), places(
            fragment(iisch(VCH, 0, 3), invalid(), ISCHSequence.ISCH_1),
            fragment(invalid(), invalid(), ISCHSequence.ISCH_2),
            fragment(invalid(), invalid(), ISCHSequence.ISCH_3)));
    }

    @Test
    public void placeNotCarriedIntoTheNextSuperframe()
    {
        assertEquals(List.of(SuperframeSequence.SUPERFRAME_3, SuperframeSequence.UNKNOWN,
            SuperframeSequence.UNKNOWN), places(
            fragment(invalid(), iisch(VCH, 2, 2), ISCHSequence.ISCH_3),
            fragment(invalid(), invalid(), ISCHSequence.ISCH_1),
            fragment(invalid(), invalid(), ISCHSequence.ISCH_2)));
    }

    @Test
    public void placeNotCarriedOverASyncLossOrAGap()
    {
        assertEquals(List.of(SuperframeSequence.SUPERFRAME_2, SuperframeSequence.UNKNOWN,
            SuperframeSequence.SUPERFRAME_2, SuperframeSequence.UNKNOWN), places(
            fragment(iisch(VCH, 0, 1), invalid(), ISCHSequence.ISCH_1),
            syncLoss(),
            fragment(invalid(), invalid(), ISCHSequence.ISCH_2),
            fragment(iisch(VCH, 0, 1), invalid(), ISCHSequence.ISCH_1),
            fragment(invalid(), invalid(), ISCHSequence.ISCH_3)));
    }

    @Test
    public void placeOnlyFromAVoiceChannelIisch()
    {
        assertEquals(List.of(SuperframeSequence.UNKNOWN, SuperframeSequence.SUPERFRAME_3), places(
            fragment(iisch(LCCH, 2, 3), invalid(), ISCHSequence.ISCH_3),
            fragment(iisch(LCCH, 0, 3), iisch(VCH, 0, 2), ISCHSequence.ISCH_1)));
    }
}
