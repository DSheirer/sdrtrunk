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

package io.github.dsheirer.module.decode.p25.phase1.message.tsbk.motorola.osp;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.radio.RadioIdentifier;
import io.github.dsheirer.identifier.talkgroup.TalkgroupIdentifier;
import io.github.dsheirer.module.decode.p25.identifier.radio.APCO25RadioIdentifier;
import io.github.dsheirer.module.decode.p25.identifier.talkgroup.APCO25Talkgroup;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DataUnitID;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.VendorOSPMessage;
import java.util.ArrayList;
import java.util.List;

/**
 * Motorola extended function command (MOT_EXT_FNCT_CMD).
 *
 * Class $02 is individual regrouping (AABH 3.5, Table 4-2): operand $00 moves the target radio onto the dynamic
 * talkgroup in the arguments and operand $01 returns it to its own selected talkgroup.  Neither creates, changes or
 * cancels a patch or supergroup.
 */
public class MotorolaExtendedFunctionCommand extends VendorOSPMessage
{
    private static final IntField CLASS = IntField.length8(OCTET_2_BIT_16);
    private static final IntField OPERAND = IntField.length8(OCTET_3_BIT_24);
    private static final IntField ARGUMENTS = IntField.length24(OCTET_4_BIT_32);
    private static final IntField TARGET_ADDRESS = IntField.length24(OCTET_7_BIT_56);

    private TalkgroupIdentifier mDynamicTalkgroup;
    private RadioIdentifier mTargetAddress;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an outbound (OSP) TSBK from the binary message sequence.
     *
     * @param dataUnitID TSBK1/2/3
     * @param message binary sequence
     * @param nac decoded from the NID
     * @param timestamp for the message
     */
    public MotorolaExtendedFunctionCommand(P25P1DataUnitID dataUnitID, CorrectedBinaryMessage message, int nac, long timestamp)
    {
        super(dataUnitID, message, nac, timestamp);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();
        sb.append(getMessageStub());
        sb.append(" ").append(getDescription());
        sb.append(" FOR RADIO:").append(getTargetAddress());
        return sb.toString();
    }

    public String getDescription()
    {
        if(isIndividualRegroupCancel())
        {
            return "INDIVIDUAL REGROUP CANCEL";
        }
        else if(isIndividualRegroup())
        {
            return "INDIVIDUAL REGROUP TO TALKGROUP:" + getDynamicTalkgroup();
        }
        else
        {
            return "UNRECOGNIZED EXTENDED FUNCTION CLASS:" + getFunctionClass() + " OPERAND:" + getFunctionOperand() +
                    " ARGUMENTS:" + getFunctionArguments();
        }
    }

    /**
     * Indicates if this is an individual regroup command that moves the target radio onto a dynamic talkgroup.
     */
    public boolean isIndividualRegroup()
    {
        return getFunctionClass() == 0x02 && getFunctionOperand() == 0x00;
    }

    /**
     * Indicates if this is an individual regroup cancel command that returns the target radio to its own talkgroup.
     */
    public boolean isIndividualRegroupCancel()
    {
        return getFunctionClass() == 0x02 && getFunctionOperand() == 0x01;
    }

    /**
     * Dynamic talkgroup for an individual regroup command.
     * @return talkgroup or null if this is not an individual regroup command.
     */
    public TalkgroupIdentifier getDynamicTalkgroup()
    {
        if(mDynamicTalkgroup == null && isIndividualRegroup())
        {
            mDynamicTalkgroup = APCO25Talkgroup.create(getInt(ARGUMENTS));
        }

        return mDynamicTalkgroup;
    }

    /**
     * Class
     */
    public int getFunctionClass()
    {
        return getInt(CLASS);
    }

    /**
     * Operand
     */
    public int getFunctionOperand()
    {
        return getInt(OPERAND);
    }

    /**
     * Arguments
     */
    public int getFunctionArguments()
    {
        return getInt(ARGUMENTS);
    }

    /**
     * Radio this command is sent to.
     */
    public RadioIdentifier getTargetAddress()
    {
        if(mTargetAddress == null)
        {
            mTargetAddress = APCO25RadioIdentifier.createTo(getInt(TARGET_ADDRESS));
        }

        return mTargetAddress;
    }

    /**
     * Collective identifiers available in this message.
     */
    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            //Only the target radio is exposed as an identifier, with role TO, so the event TO field shows the radio
            //being regrouped and not the dynamic talkgroup, which getToIdentifier() would otherwise prefer.  This
            //matches the Phase 2 individual regroup (MotorolaGroupRegroupExtendedFunctionCommand).  The dynamic
            //talkgroup remains in the description text.
            mIdentifiers = new ArrayList<>();
            mIdentifiers.add(getTargetAddress());
        }

        return mIdentifiers;
    }
}
