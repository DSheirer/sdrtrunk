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

package io.github.dsheirer.module.decode.dmr.message.data.csbk;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.edac.CRCDMR;
import io.github.dsheirer.module.decode.dmr.message.data.SlotType;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.standard.announcement.AnnounceWithdrawTSCC;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.standard.grant.PrivateDataChannelGrant;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.standard.grant.TalkgroupDataChannelGrant;
import io.github.dsheirer.module.decode.dmr.message.type.DataType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Field layouts of the data channel grant CSBKs and the C_BCAST Announce/Withdraw TSCC CSBK, from
 * ETSI TS 102 361-4 V1.12.1 tables 7.13 and 7.15 (PD_GRANT, TD_GRANT), table 7.20 (C_BCAST) and
 * table 7.69 (Announce/Withdraw TSCC).
 */
public class CSBKDataGrantAndTSCCFieldTest
{
    private static final int CSBK_CRC_MASK = 0xA5A5;
    private static final int OPCODE_PRIVATE_DATA_GRANT = 0x33;
    private static final int OPCODE_TALKGROUP_DATA_GRANT = 0x34;
    private static final int OPCODE_ANNOUNCEMENT = 0x28;
    private static final int ANNOUNCEMENT_ANNOUNCE_WITHDRAW_TSCC = 0;

    /**
     * Creates a single block CSBK: LB = 1, PF = 0, opcode, FID = 0 (standard).
     */
    private static CorrectedBinaryMessage csbk(int opcode)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(96);
        message.set(0);
        message.load(2, 6, opcode);
        message.load(8, 8, 0);
        return message;
    }

    /**
     * Sets the CSBK CRC (bits 80-95) and decodes the message with a CSBK slot type.
     */
    private static CSBKMessage decode(CorrectedBinaryMessage message)
    {
        int crc = CSBK_CRC_MASK ^ 0xFFFF;

        for(int x = 0; x < 80; x++)
        {
            if(message.get(x))
            {
                crc ^= CRCDMR.CCITT_80_CHECKSUMS[x];
            }
        }

        message.load(80, 16, crc);

        CorrectedBinaryMessage slotTypeBits = new CorrectedBinaryMessage(24);
        slotTypeBits.load(8, 4, DataType.CSBK.getValue());
        CSBKMessage csbk = CSBKMessageFactory.create(null, message, null, new SlotType(slotTypeBits), 0L, 1);
        assertTrue(csbk.isValid());
        return csbk;
    }

    /**
     * Creates a data channel grant (tables 7.13 and 7.15) with only one of the HI_RATE (bit 29) and Offset (bit 31)
     * flags set.
     */
    private static CSBKMessage dataGrant(int opcode, boolean hiRate, boolean offset)
    {
        CorrectedBinaryMessage message = csbk(opcode);
        message.load(16, 12, 0x123);                //Logical Physical Channel Number
        message.load(28, 1, 1);                     //Logical Channel Number: TDMA channel 2
        message.load(29, 1, hiRate ? 1 : 0);        //HI_RATE
        message.load(30, 1, 0);                     //Emergency
        message.load(31, 1, offset ? 1 : 0);        //Offset
        message.load(32, 24, 0x00ABCD);             //Destination
        message.load(56, 24, 0x001234);             //Source
        return decode(message);
    }

    @Test
    void privateDataGrantHiRateIsBit29()
    {
        PrivateDataChannelGrant dualSlot = assertInstanceOf(PrivateDataChannelGrant.class,
                dataGrant(OPCODE_PRIVATE_DATA_GRANT, true, false));
        assertTrue(dualSlot.isHighRatePacketChannel());

        PrivateDataChannelGrant offset = assertInstanceOf(PrivateDataChannelGrant.class,
                dataGrant(OPCODE_PRIVATE_DATA_GRANT, false, true));
        assertFalse(offset.isHighRatePacketChannel());
    }

    @Test
    void talkgroupDataGrantHiRateIsBit29()
    {
        TalkgroupDataChannelGrant dualSlot = assertInstanceOf(TalkgroupDataChannelGrant.class,
                dataGrant(OPCODE_TALKGROUP_DATA_GRANT, true, false));
        assertTrue(dualSlot.isHighRatePacketChannel());

        TalkgroupDataChannelGrant offset = assertInstanceOf(TalkgroupDataChannelGrant.class,
                dataGrant(OPCODE_TALKGROUP_DATA_GRANT, false, true));
        assertFalse(offset.isHighRatePacketChannel());
    }

    /**
     * Creates an Announce/Withdraw TSCC C_BCAST (tables 7.20 and 7.69) for two logical channels.
     */
    private static AnnounceWithdrawTSCC announceWithdraw(boolean withdraw1, boolean withdraw2)
    {
        CorrectedBinaryMessage message = csbk(OPCODE_ANNOUNCEMENT);
        message.load(16, 5, ANNOUNCEMENT_ANNOUNCE_WITHDRAW_TSCC);
        message.load(21, 4, 0);                     //Reserved
        message.load(25, 4, 5);                     //Colour code CH_1
        message.load(29, 4, 9);                     //Colour code CH_2
        message.load(33, 1, withdraw1 ? 1 : 0);     //AW_FLAG1: 0 add, 1 withdraw
        message.load(34, 1, withdraw2 ? 1 : 0);     //AW_FLAG2: 0 add, 1 withdraw
        message.load(35, 1, 0);                     //Reg
        message.load(36, 4, 0);                     //Backoff
        message.load(40, 16, 0x1234);               //System Identity Code
        message.load(56, 12, 0x011);                //BCAST_CH1
        message.load(68, 12, 0x022);                //BCAST_CH2
        return assertInstanceOf(AnnounceWithdrawTSCC.class, decode(message));
    }

    @Test
    void announceWithdrawFlagZeroAddsAndOneWithdraws()
    {
        AnnounceWithdrawTSCC add = announceWithdraw(false, false);
        assertTrue(add.isChannel1Add());
        assertTrue(add.isChannel2Add());
        assertEquals(5, add.getChannel1ColorCode());
        assertEquals(9, add.getChannel2ColorCode());

        AnnounceWithdrawTSCC mixed = announceWithdraw(true, false);
        assertFalse(mixed.isChannel1Add());
        assertTrue(mixed.isChannel2Add());

        mixed = announceWithdraw(false, true);
        assertTrue(mixed.isChannel1Add());
        assertFalse(mixed.isChannel2Add());
    }
}
