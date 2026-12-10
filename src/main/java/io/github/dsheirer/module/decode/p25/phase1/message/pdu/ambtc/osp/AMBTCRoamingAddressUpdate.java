/*
 * *****************************************************************************
 * Copyright (C) 2014-2024 Dennis Sheirer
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


package io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.osp;

import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.p25.identifier.radio.APCO25FullyQualifiedRadioIdentifier;
import io.github.dsheirer.module.decode.p25.identifier.radio.APCO25RadioIdentifier;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.PDUSequence;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.AMBTCMessage;
import java.util.ArrayList;
import java.util.List;

/**
 * Roaming address update (ROAM_ADDR_UPDT) message.  Lists the WACN and SYSTEM combinations of the source SU's roaming
 * address stack to a target address.
 *
 * TIA-102.AABC-D 6.2.26, Figures 6.2.26-1 to 6.2.26-3: the number of data blocks gives the format.  WACN A starts in
 * the header and the source ID is in the last data block.
 *  Extended Format 1 (1 data block): A
 *  Extended Format 2 (2 data blocks): A, B, C, D
 *  Extended Format 3 (3 data blocks): A, B, C, D, E, F, G
 */
public class AMBTCRoamingAddressUpdate extends AMBTCMessage
{
    private static final int LAST_MESSAGE_FLAG = 64;
    private static final int[] HEADER_MSN = {68, 69, 70, 71};
    private static final int[] HEADER_WACN_A = {72, 73, 74, 75, 76, 77, 78, 79};
    private static final int[] BLOCK_0_WACN_A = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11};
    private static final int[] BLOCK_0_SYSTEM_A = {12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23};
    private static final int[] BLOCK_0_WACN_B = {24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 37, 38, 39, 40, 41,
            42, 43};
    private static final int[] BLOCK_0_SYSTEM_B = {44, 45, 46, 47, 48, 49, 50, 51, 52, 53, 54, 55};
    private static final int[] BLOCK_0_WACN_C = {56, 57, 58, 59, 60, 61, 62, 63, 64, 65, 66, 67, 68, 69, 70, 71, 72, 73,
            74, 75};
    private static final int[] BLOCK_0_SYSTEM_C = {76, 77, 78, 79, 80, 81, 82, 83, 84, 85, 86, 87};
    private static final int[] BLOCK_0_WACN_D = {88, 89, 90, 91, 92, 93, 94, 95};
    private static final int[] BLOCK_1_WACN_D = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11};
    private static final int[] BLOCK_1_SYSTEM_D = {12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23};
    private static final int[] BLOCK_1_WACN_E = {24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 37, 38, 39, 40, 41,
            42, 43};
    private static final int[] BLOCK_1_SYSTEM_E = {44, 45, 46, 47, 48, 49, 50, 51, 52, 53, 54, 55};
    private static final int[] BLOCK_1_WACN_F = {56, 57, 58, 59, 60, 61, 62, 63, 64, 65, 66, 67, 68, 69, 70, 71, 72, 73,
            74, 75};
    private static final int[] BLOCK_1_SYSTEM_F = {76, 77, 78, 79, 80, 81, 82, 83, 84, 85, 86, 87};
    private static final int[] BLOCK_1_WACN_G = {88, 89, 90, 91, 92, 93, 94, 95};
    private static final int[] BLOCK_2_WACN_G = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11};
    private static final int[] BLOCK_2_SYSTEM_G = {12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23};

    //Source ID is in the same location in the last data block of each format
    private static final int[] SOURCE_ID = {24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 37, 38, 39, 40, 41, 42,
            43, 44, 45, 46, 47};

    private Identifier mTargetAddress;
    private APCO25FullyQualifiedRadioIdentifier mRoamingAddressA;
    private APCO25FullyQualifiedRadioIdentifier mRoamingAddressB;
    private APCO25FullyQualifiedRadioIdentifier mRoamingAddressC;
    private APCO25FullyQualifiedRadioIdentifier mRoamingAddressD;
    private APCO25FullyQualifiedRadioIdentifier mRoamingAddressE;
    private APCO25FullyQualifiedRadioIdentifier mRoamingAddressF;
    private APCO25FullyQualifiedRadioIdentifier mRoamingAddressG;
    private List<Identifier> mIdentifiers;

    public AMBTCRoamingAddressUpdate(PDUSequence PDUSequence, int nac, long timestamp)
    {
        super(PDUSequence, nac, timestamp);
    }

    public String toString()
    {
        StringBuilder sb = new StringBuilder();
        sb.append(getMessageStub());
        if(getTargetAddress() != null)
        {
            sb.append(" TO:").append(getTargetAddress());
        }
        sb.append(" ROAMING ADDRESSES");
        appendAddresses(sb);
        sb.append(" MSN:").append(getMessageSequenceNumber());
        if(isLastMessage())
        {
            sb.append(" (FINAL)");
        }

        return sb.toString();
    }

    public boolean isLastMessage()
    {
        return getHeader().getMessage().get(LAST_MESSAGE_FLAG);
    }

    private int getMessageSequenceNumber()
    {
        return getHeader().getMessage().getInt(HEADER_MSN);
    }

    public Identifier getTargetAddress()
    {
        if(mTargetAddress == null)
        {
            mTargetAddress = APCO25RadioIdentifier.createTo(getHeader().getMessage().getInt(HEADER_ADDRESS));
        }

        return mTargetAddress;
    }

    /**
     * Extended format number (1-3), which is the number of data blocks indicated by the header.
     */
    private int getFormat()
    {
        return getHeader().getBlocksToFollowCount();
    }

    /**
     * Indicates if this is extended format 1-3 and at least the specified format.
     */
    private boolean isFormat(int minimum)
    {
        return getFormat() >= minimum && getFormat() <= 3;
    }

    /**
     * Indicates if the source ID in the last data block of this format was received.
     */
    private boolean hasSourceId()
    {
        return isFormat(1) && hasDataBlock(getFormat() - 1);
    }

    private int getSourceId()
    {
        return getDataBlock(getFormat() - 1).getMessage().getInt(SOURCE_ID);
    }

    private APCO25FullyQualifiedRadioIdentifier create(int wacn, int system)
    {
        int id = getSourceId();
        return APCO25FullyQualifiedRadioIdentifier.createFrom(id, wacn, system, id);
    }

    public APCO25FullyQualifiedRadioIdentifier getRoamingAddressA()
    {
        if(mRoamingAddressA == null && hasSourceId() && hasDataBlock(0))
        {
            int wacn = getHeader().getMessage().getInt(HEADER_WACN_A) << 12;
            wacn += getDataBlock(0).getMessage().getInt(BLOCK_0_WACN_A);
            mRoamingAddressA = create(wacn, getDataBlock(0).getMessage().getInt(BLOCK_0_SYSTEM_A));
        }

        return mRoamingAddressA;
    }

    public APCO25FullyQualifiedRadioIdentifier getRoamingAddressB()
    {
        if(mRoamingAddressB == null && isFormat(2) && hasSourceId() && hasDataBlock(0))
        {
            mRoamingAddressB = create(getDataBlock(0).getMessage().getInt(BLOCK_0_WACN_B),
                    getDataBlock(0).getMessage().getInt(BLOCK_0_SYSTEM_B));
        }

        return mRoamingAddressB;
    }

    public APCO25FullyQualifiedRadioIdentifier getRoamingAddressC()
    {
        if(mRoamingAddressC == null && isFormat(2) && hasSourceId() && hasDataBlock(0))
        {
            mRoamingAddressC = create(getDataBlock(0).getMessage().getInt(BLOCK_0_WACN_C),
                    getDataBlock(0).getMessage().getInt(BLOCK_0_SYSTEM_C));
        }

        return mRoamingAddressC;
    }

    public APCO25FullyQualifiedRadioIdentifier getRoamingAddressD()
    {
        if(mRoamingAddressD == null && isFormat(2) && hasSourceId() && hasDataBlock(0) && hasDataBlock(1))
        {
            int wacn = getDataBlock(0).getMessage().getInt(BLOCK_0_WACN_D) << 12;
            wacn += getDataBlock(1).getMessage().getInt(BLOCK_1_WACN_D);
            mRoamingAddressD = create(wacn, getDataBlock(1).getMessage().getInt(BLOCK_1_SYSTEM_D));
        }

        return mRoamingAddressD;
    }

    public APCO25FullyQualifiedRadioIdentifier getRoamingAddressE()
    {
        if(mRoamingAddressE == null && isFormat(3) && hasSourceId() && hasDataBlock(1))
        {
            mRoamingAddressE = create(getDataBlock(1).getMessage().getInt(BLOCK_1_WACN_E),
                    getDataBlock(1).getMessage().getInt(BLOCK_1_SYSTEM_E));
        }

        return mRoamingAddressE;
    }

    public APCO25FullyQualifiedRadioIdentifier getRoamingAddressF()
    {
        if(mRoamingAddressF == null && isFormat(3) && hasSourceId() && hasDataBlock(1))
        {
            mRoamingAddressF = create(getDataBlock(1).getMessage().getInt(BLOCK_1_WACN_F),
                    getDataBlock(1).getMessage().getInt(BLOCK_1_SYSTEM_F));
        }

        return mRoamingAddressF;
    }

    public APCO25FullyQualifiedRadioIdentifier getRoamingAddressG()
    {
        if(mRoamingAddressG == null && isFormat(3) && hasSourceId() && hasDataBlock(1) && hasDataBlock(2))
        {
            int wacn = getDataBlock(1).getMessage().getInt(BLOCK_1_WACN_G) << 12;
            wacn += getDataBlock(2).getMessage().getInt(BLOCK_2_WACN_G);
            mRoamingAddressG = create(wacn, getDataBlock(2).getMessage().getInt(BLOCK_2_SYSTEM_G));
        }

        return mRoamingAddressG;
    }

    /**
     * Roaming addresses carried by this message, in stack order A to G.  Entries that are not in this format or not
     * received are null.
     */
    private APCO25FullyQualifiedRadioIdentifier[] getRoamingAddressArray()
    {
        return new APCO25FullyQualifiedRadioIdentifier[]{getRoamingAddressA(), getRoamingAddressB(),
                getRoamingAddressC(), getRoamingAddressD(), getRoamingAddressE(), getRoamingAddressF(),
                getRoamingAddressG()};
    }

    private void appendAddresses(StringBuilder sb)
    {
        APCO25FullyQualifiedRadioIdentifier[] addresses = getRoamingAddressArray();

        for(int x = 0; x < addresses.length; x++)
        {
            if(addresses[x] != null)
            {
                sb.append(" ").append((char)('A' + x)).append(":").append(addresses[x]);
            }
        }
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = new ArrayList<>();

            for(APCO25FullyQualifiedRadioIdentifier address: getRoamingAddressArray())
            {
                if(address != null)
                {
                    mIdentifiers.add(address);
                }
            }
        }

        return mIdentifiers;
    }
}
