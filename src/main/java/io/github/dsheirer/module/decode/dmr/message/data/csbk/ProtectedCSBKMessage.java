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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.dmr.message.CACH;
import io.github.dsheirer.module.decode.dmr.message.data.SlotType;
import io.github.dsheirer.module.decode.dmr.message.data.header.MBCHeader;
import io.github.dsheirer.module.decode.dmr.message.data.mbc.MBCContinuationBlock;
import io.github.dsheirer.module.decode.dmr.message.type.Vendor;
import io.github.dsheirer.module.decode.dmr.sync.DMRSyncPattern;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * CSBK or multi-block CSBK with the Protect Flag (PF) set.  TS 102 361-1 9.3.10 reserves PF and sets it to 0, so a
 * transmitter that sets it is protecting the contents, which can't be read.  The message isn't parsed: it reports the
 * unknown opcode so that nothing acts on the opcode it carries, and it has no identifiers.
 */
public class ProtectedCSBKMessage extends CSBKMessage
{
    private final List<MBCContinuationBlock> mBlocks;
    private final boolean mMultiBlock;

    /**
     * Constructs a protected single block CSBK.
     *
     * @param syncPattern for the CSBK
     * @param message bits
     * @param cach for the DMR burst
     * @param slotType for this message
     * @param timestamp of the message
     * @param timeslot the message was transmitted on
     */
    public ProtectedCSBKMessage(DMRSyncPattern syncPattern, CorrectedBinaryMessage message, CACH cach,
                                SlotType slotType, long timestamp, int timeslot)
    {
        super(syncPattern, message, cach, slotType, timestamp, timeslot);
        mBlocks = Collections.emptyList();
        mMultiBlock = false;
    }

    /**
     * Constructs a protected multi-block CSBK.
     *
     * @param header for the multi-block CSBK
     * @param continuationBlocks of the message
     */
    public ProtectedCSBKMessage(MBCHeader header, List<MBCContinuationBlock> continuationBlocks)
    {
        super(header.getSyncPattern(), header.getMessage(), header.getCACH(), header.getSlotType(),
            header.getTimestamp(), header.getTimeslot());
        mBlocks = continuationBlocks != null ? new ArrayList<>(continuationBlocks) : new ArrayList<>();
        mMultiBlock = true;
    }

    /**
     * Indicates if this is a multi-block CSBK.
     */
    public boolean isMultiBlock()
    {
        return mMultiBlock;
    }

    /**
     * Checks the CRC: the CSBK CRC for a single block, or the header and last block CRCs for a multi-block CSBK.
     */
    @Override
    public void checkCRC()
    {
        if(isMultiBlock())
        {
            int headerCorrectedBitCount = CRCDMR.correctCCITT80(getMessage(), 0, 80, MBC_HEADER_CRC_MASK);
            int lastBlockCorrectedBitCount = mBlocks.isEmpty() ? 2 :
                CRCDMR.correctCCITT80(mBlocks.get(mBlocks.size() - 1).getMessage(), 0, 80, MBC_LAST_BLOCK_CRC_MASK);
            setValid(headerCorrectedBitCount < 2 && lastBlockCorrectedBitCount < 2);
        }
        else
        {
            super.checkCRC();
        }
    }

    @Override
    public Opcode getOpcode()
    {
        return Opcode.UNKNOWN;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();

        if(!isValid())
        {
            sb.append("[CRC-ERROR] ");
        }

        sb.append("CC:").append(getSlotType().getColorCode());
        if(hasRAS())
        {
            sb.append(" RAS:").append(getBPTCReservedBits());
        }
        sb.append(isMultiBlock() ? " MULTI-BLOCK CSBK PROTECTED" : " CSBK PROTECTED");
        sb.append(" RAW OPCODE:").append(getOpcodeValue());

        Vendor vendor = getVendor();

        if(vendor == Vendor.UNKNOWN)
        {
            sb.append(" VENDOR:").append(getVendorID());
        }
        else if(vendor != Vendor.STANDARD)
        {
            sb.append(" ").append(vendor);
        }

        sb.append(" MSG:").append(getMessage().toHexString());

        for(MBCContinuationBlock block: mBlocks)
        {
            sb.append(block.getMessage().toHexString());
        }

        return sb.toString();
    }
}
