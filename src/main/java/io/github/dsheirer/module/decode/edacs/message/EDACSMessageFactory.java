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

package io.github.dsheirer.module.decode.edacs.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.edacs.message.ea.AdjacentSite;
import io.github.dsheirer.module.decode.edacs.message.ea.AllCall;
import io.github.dsheirer.module.decode.edacs.message.ea.AnalogGroupCall;
import io.github.dsheirer.module.decode.edacs.message.ea.ChannelAssignment;
import io.github.dsheirer.module.decode.edacs.message.ea.DataGroupCall;
import io.github.dsheirer.module.decode.edacs.message.ea.DigitalGroupCall;
import io.github.dsheirer.module.decode.edacs.message.ea.DynamicRegroupDetail;
import io.github.dsheirer.module.decode.edacs.message.ea.DynamicRegroupPlan;
import io.github.dsheirer.module.decode.edacs.message.ea.EDACSExtendedAddressingMessage;
import io.github.dsheirer.module.decode.edacs.message.ea.IndividualCall;
import io.github.dsheirer.module.decode.edacs.message.ea.InitiateTestCall;
import io.github.dsheirer.module.decode.edacs.message.ea.Login;
import io.github.dsheirer.module.decode.edacs.message.ea.SiteId;
import io.github.dsheirer.module.decode.edacs.message.ea.StatusMessage;
import io.github.dsheirer.module.decode.edacs.message.ea.SystemInformation;
import io.github.dsheirer.module.decode.edacs.message.ea.TDMAGroupCall;
import io.github.dsheirer.module.decode.edacs.message.ea.UnitEnableDisable;
import io.github.dsheirer.module.decode.edacs.message.ea.UnknownMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.EDACSProVoiceMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.SignallingMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.VoiceMessage;

/**
 * Message factory for creating EDACS messages
 */
public class EDACSMessageFactory
{
    /**
     * Creates an Extended Addressing control channel message.
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     * @return message
     */
    public static EDACSExtendedAddressingMessage create(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        switch(EDACSExtendedAddressingMessage.getMessageType(frame, esk))
        {
            case TDMA_GROUP_CALL:
                return new TDMAGroupCall(frame, esk, timestamp);
            case DATA_GROUP_CALL:
                return new DataGroupCall(frame, esk, timestamp);
            case DIGITAL_GROUP_CALL:
                return new DigitalGroupCall(frame, esk, timestamp);
            case ANALOG_GROUP_CALL:
                return new AnalogGroupCall(frame, esk, timestamp);
            case INDIVIDUAL_CALL:
                return new IndividualCall(frame, esk, timestamp);
            case CHANNEL_ASSIGNMENT:
                return new ChannelAssignment(frame, esk, timestamp);
            case ALL_CALL:
                return new AllCall(frame, esk, timestamp);
            case LOGIN:
                return new Login(frame, esk, timestamp);
            case INITIATE_TEST_CALL:
                return new InitiateTestCall(frame, esk, timestamp);
            case ADJACENT_SITE:
                return new AdjacentSite(frame, esk, timestamp);
            case STATUS_MESSAGE:
                return new StatusMessage(frame, esk, timestamp);
            case UNIT_ENABLE_DISABLE:
                return new UnitEnableDisable(frame, esk, timestamp);
            case SYSTEM_INFORMATION:
                return new SystemInformation(frame, esk, timestamp);
            case SITE_ID:
                return new SiteId(frame, esk, timestamp);
            case DYNAMIC_REGROUP_PLAN:
                return new DynamicRegroupPlan(frame, esk, timestamp);
            case DYNAMIC_REGROUP_DETAIL:
                return new DynamicRegroupDetail(frame, esk, timestamp);
            case UNKNOWN:
            default:
                return new UnknownMessage(frame, esk, timestamp);
        }
    }

    /**
     * Creates a ProVoice working channel message.
     * @param frame bits, starting at the sync pattern, with the polarity corrected
     * @param voiceMarker that voice frames carry on the system, or EDACSProVoiceMessage.VOICE_MARKER_NONE to treat
     * every frame as voice
     * @param timestamp for the message
     * @return message
     */
    public static EDACSProVoiceMessage createProVoice(CorrectedBinaryMessage frame, int voiceMarker, long timestamp)
    {
        if(EDACSProVoiceMessage.isVoice(frame, voiceMarker))
        {
            return new VoiceMessage(frame, timestamp);
        }

        return new SignallingMessage(frame, timestamp);
    }
}
