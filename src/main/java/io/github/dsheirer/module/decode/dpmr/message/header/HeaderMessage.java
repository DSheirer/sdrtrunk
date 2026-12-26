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

package io.github.dsheirer.module.decode.dpmr.message.header;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.dpmr.identifier.DPMRAddress;
import io.github.dsheirer.module.decode.dpmr.identifier.DPMRRadioIdentifier;
import io.github.dsheirer.module.decode.dpmr.identifier.DPMRTalkgroupIdentifier;
import io.github.dsheirer.module.decode.dpmr.message.CommunicationFormat;
import io.github.dsheirer.module.decode.dpmr.message.CommunicationMode;
import io.github.dsheirer.module.decode.dpmr.message.MessageFrame;
import java.util.ArrayList;
import java.util.List;

/**
 * Message frame with the standard header layout (clause 5.2): message type, called (ID0+1) and calling (ID2+3)
 * addresses, communications mode, version, communications format, emergency priority, preservation and the message
 * information (MI_TYPE and MI_DET).
 */
public abstract class HeaderMessage extends MessageFrame
{
    private static final IntField CALLED_ADDRESS = IntField.length24(4);
    private static final IntField CALLING_ADDRESS = IntField.length24(28);
    private static final IntField COMMUNICATION_MODE = IntField.length3(52);
    private static final IntField VERSION = IntField.length2(55);
    private static final IntField COMMUNICATION_FORMAT = IntField.length2(57);
    private static final int EMERGENCY_PRIORITY = 59;
    private static final int PRESERVATION = 60;
    private static final IntField MESSAGE_INFORMATION_TYPE = IntField.length3(61);
    private static final IntField MESSAGE_DETAIL = IntField.length8(64);
    private static final IntField WAKE_UP_COUNT = IntField.length4(68);
    private static final int MI_TYPE_POWERSAVE = 7;
    private DPMRTalkgroupIdentifier mCalledParty;
    private DPMRRadioIdentifier mCallingParty;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     */
    protected HeaderMessage(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    /**
     * Communications mode (M) field value from the message.
     */
    public static CommunicationMode getCommunicationMode(CorrectedBinaryMessage message)
    {
        return CommunicationMode.fromValue(message.getInt(COMMUNICATION_MODE));
    }

    /**
     * Communications format (F) field value from the message.
     */
    public static CommunicationFormat getCommunicationFormat(CorrectedBinaryMessage message)
    {
        return CommunicationFormat.fromValue(message.getInt(COMMUNICATION_FORMAT));
    }

    /**
     * Message information type (MI_TYPE) field value from the message.
     */
    public static int getMessageInformationType(CorrectedBinaryMessage message)
    {
        return message.getInt(MESSAGE_INFORMATION_TYPE);
    }

    /**
     * Message information detail (MI_DET) field value from the message.
     */
    public static int getMessageDetail(CorrectedBinaryMessage message)
    {
        return message.getInt(MESSAGE_DETAIL);
    }

    /**
     * Calling party (ID2+3) address value from the message.
     */
    public static int getCallingAddress(CorrectedBinaryMessage message)
    {
        return message.getInt(CALLING_ADDRESS);
    }

    /**
     * Preservation (PM) flag from the message.
     */
    public static boolean isPreservation(CorrectedBinaryMessage message)
    {
        return message.get(PRESERVATION);
    }

    /**
     * Called party (ID0+1): the called MS, talkgroup or gateway.
     */
    public DPMRTalkgroupIdentifier getCalledParty()
    {
        if(mCalledParty == null)
        {
            mCalledParty = DPMRTalkgroupIdentifier.createTo(getMessage().getInt(CALLED_ADDRESS));
        }

        return mCalledParty;
    }

    /**
     * Calling party (ID2+3): the calling MS or gateway.
     */
    public DPMRRadioIdentifier getCallingParty()
    {
        if(mCallingParty == null)
        {
            mCallingParty = DPMRRadioIdentifier.createFrom(getMessage().getInt(CALLING_ADDRESS));
        }

        return mCallingParty;
    }

    /**
     * Communications mode (M)
     */
    public CommunicationMode getCommunicationMode()
    {
        return getCommunicationMode(getMessage());
    }

    /**
     * Version (V): 0 is standard TS 102 658 content and 3 is manufacturer specific.
     */
    public int getVersion()
    {
        return getMessage().getInt(VERSION);
    }

    /**
     * Communications format (F)
     */
    public CommunicationFormat getCommunicationFormat()
    {
        return getCommunicationFormat(getMessage());
    }

    /**
     * Emergency priority (EP)
     */
    public boolean isEmergency()
    {
        return getMessage().get(EMERGENCY_PRIORITY);
    }

    /**
     * Preservation message (PM) flag
     */
    public boolean isPreservation()
    {
        return isPreservation(getMessage());
    }

    /**
     * Message information type (MI_TYPE)
     */
    public int getMessageInformationType()
    {
        return getMessageInformationType(getMessage());
    }

    /**
     * Message information detail (MI_DET)
     */
    public int getMessageDetail()
    {
        return getMessage().getInt(MESSAGE_DETAIL);
    }

    /**
     * Indicates if this is a powersave (wake-up) header (MI_TYPE = 7), which precedes the normal header so that
     * sleeping radios can wake up.
     */
    public boolean isPowersave()
    {
        return getMessageInformationType() == MI_TYPE_POWERSAVE;
    }

    /**
     * Count of powersave headers that follow this powersave header (counts down to zero).
     */
    public int getWakeUpCount()
    {
        return getMessage().getInt(WAKE_UP_COUNT);
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            List<Identifier> identifiers = new ArrayList<>();
            identifiers.add(getCalledParty());
            identifiers.add(getCallingParty());
            mIdentifiers = identifiers;
        }

        return mIdentifiers;
    }

    /**
     * Message prefix with the message type and the calling and called parties.
     */
    protected StringBuilder getHeaderBuilder()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" FROM:").append(DPMRAddress.format(getCallingParty().getValue()));
        sb.append(" TO:").append(DPMRAddress.format(getCalledParty().getValue()));
        return sb;
    }

    /**
     * Appends the common fields: mode, format, emergency, version and powersave.
     */
    protected void appendCommon(StringBuilder sb)
    {
        sb.append(" MODE:").append(getCommunicationMode());
        sb.append(" FORMAT:").append(getCommunicationFormat());

        if(isEmergency())
        {
            sb.append(" EMERGENCY");
        }

        if(getVersion() != 0)
        {
            sb.append(" VERSION:").append(getVersion() == 3 ? "MANUFACTURER" : getVersion());
        }

        if(isPowersave())
        {
            sb.append(" POWERSAVE WAKE-UP:").append(getWakeUpCount());
        }
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getHeaderBuilder();
        appendCommon(sb);
        return sb.toString();
    }
}
