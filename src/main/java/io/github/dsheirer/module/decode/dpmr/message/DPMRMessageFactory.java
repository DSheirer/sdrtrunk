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

package io.github.dsheirer.module.decode.dpmr.message;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.dpmr.coding.DPMRChannelCoding;
import io.github.dsheirer.module.decode.dpmr.identifier.DPMRAddress;
import io.github.dsheirer.module.decode.dpmr.message.beacon.SysCastCallTimer;
import io.github.dsheirer.module.decode.dpmr.message.beacon.SysCastCallingParty;
import io.github.dsheirer.module.decode.dpmr.message.beacon.SysCastFrameCounter;
import io.github.dsheirer.module.decode.dpmr.message.beacon.SysCastMessage;
import io.github.dsheirer.module.decode.dpmr.message.beacon.SysCastRealTime;
import io.github.dsheirer.module.decode.dpmr.message.beacon.SysCastSystemIdentity;
import io.github.dsheirer.module.decode.dpmr.message.beacon.SysCastUnknown;
import io.github.dsheirer.module.decode.dpmr.message.broadcast.BroadcastAloha;
import io.github.dsheirer.module.decode.dpmr.message.broadcast.BroadcastAnnouncement;
import io.github.dsheirer.module.decode.dpmr.message.broadcast.BroadcastCallTimers;
import io.github.dsheirer.module.decode.dpmr.message.broadcast.BroadcastGotoChannel;
import io.github.dsheirer.module.decode.dpmr.message.broadcast.BroadcastMassRegistration;
import io.github.dsheirer.module.decode.dpmr.message.broadcast.BroadcastMessage;
import io.github.dsheirer.module.decode.dpmr.message.broadcast.BroadcastMove;
import io.github.dsheirer.module.decode.dpmr.message.broadcast.BroadcastRealTime;
import io.github.dsheirer.module.decode.dpmr.message.broadcast.BroadcastVoteNow;
import io.github.dsheirer.module.decode.dpmr.message.data.AppendedData;
import io.github.dsheirer.module.decode.dpmr.message.header.Acknowledgement;
import io.github.dsheirer.module.decode.dpmr.message.header.Ahoy;
import io.github.dsheirer.module.decode.dpmr.message.header.AmbienceListening;
import io.github.dsheirer.module.decode.dpmr.message.header.BSAccessHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.BSCommandHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.CallDiversionHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.CommunicationsStartHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.ConnectionRequestHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.DisconnectRequestHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.GuardMessage;
import io.github.dsheirer.module.decode.dpmr.message.header.HeaderMessage;
import io.github.dsheirer.module.decode.dpmr.message.header.IdleMessage;
import io.github.dsheirer.module.decode.dpmr.message.header.PacketDataHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.PreservationMessage;
import io.github.dsheirer.module.decode.dpmr.message.header.RandomAccessRequest;
import io.github.dsheirer.module.decode.dpmr.message.header.RepeatLastAckHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.ShortDataDeliveryHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.StatusDeliveryHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.StatusPollingRequestHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.StatusPollingResponseHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.SystemDeliveryHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.SystemRequestAcknowledgement;
import io.github.dsheirer.module.decode.dpmr.message.header.SystemRequestHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.UDTHeader;
import io.github.dsheirer.module.decode.dpmr.message.payload.ControlChannel;
import io.github.dsheirer.module.decode.dpmr.message.payload.DataPayload;
import io.github.dsheirer.module.decode.dpmr.message.payload.EndFrame;
import io.github.dsheirer.module.decode.dpmr.message.payload.PacketData;
import io.github.dsheirer.module.decode.dpmr.message.payload.VoicePayload;
import java.util.ArrayList;
import java.util.List;

/**
 * Creates dPMR messages from the received frame fields: decodes the channel coding and creates the message parser class
 * for the message type.  Tracks the communications mode of the current transmission to identify the payload (voice
 * or data) of superframes where the control channel (CCH) fails error detection.
 */
public class DPMRMessageFactory
{
    /**
     * Message frame (MI0 + CC + MI1), packet data header (HI0 + CC + HI1) and appended data frame length in bits
     */
    public static final int MESSAGE_FRAME_LENGTH = 264;
    /**
     * Payload frame length in bits: CCH (72) and four TCH (288)
     */
    public static final int PAYLOAD_FRAME_LENGTH = 360;
    /**
     * End frame data length in bits
     */
    public static final int END_FRAME_LENGTH = 72;
    /**
     * SYScast frame length in bits
     */
    public static final int SYSCAST_FRAME_LENGTH = 216;
    private static final int MI1_OFFSET = 144;
    private static final int CHANNEL_CODE_OFFSET = 120;
    private static final int TCH_OFFSET = 72;
    private static final int TCH_LENGTH = 288;
    private static final int TYPE_2_BLOCK_DATA_LENGTH = 40;
    private CommunicationMode mCurrentMode;

    /**
     * Constructs an instance
     */
    public DPMRMessageFactory()
    {
    }

    /**
     * Resets the tracked communications mode at the end of a transmission or on sync loss.
     */
    public void reset()
    {
        mCurrentMode = null;
    }

    /**
     * Creates the message from a message frame: MI0 (120), channel code (24) and MI1 (120).  MI0 and MI1 are copies
     * and the first copy that passes error detection is used.
     * @param frame bits
     * @param timestamp of the frame
     * @param packetHeader true if the frame followed the FS4 sync (packet data header)
     * @param appendedIndex of an appended data frame that follows a header (0 - 3), or -1
     * @return message
     */
    public DPMRMessage createMessageFrame(BinaryMessage frame, long timestamp, boolean packetHeader, int appendedIndex)
    {
        int channelCode = frame.getInt(CHANNEL_CODE_OFFSET, CHANNEL_CODE_OFFSET + 23);
        CorrectedBinaryMessage message = DPMRChannelCoding.decodeMessageBlock(frame, 0);

        if(message == null)
        {
            message = DPMRChannelCoding.decodeMessageBlock(frame, MI1_OFFSET);
        }

        if(message == null)
        {
            return new UnknownMessage(new CorrectedBinaryMessage(frame), timestamp, false,
                packetHeader ? "PACKET DATA HEADER" : (appendedIndex >= 0 ? "APPENDED DATA" : "MESSAGE FRAME"));
        }

        if(packetHeader)
        {
            return new PacketDataHeader(message, timestamp, true, channelCode);
        }

        int messageType = MessageFrame.getMessageTypeCode(message);

        if(appendedIndex >= 0 && messageType == MessageFrame.MT_APPENDED_DATA)
        {
            return new AppendedData(message, timestamp, true, channelCode, appendedIndex);
        }

        DPMRMessage created = switch(messageType)
        {
            case MessageFrame.MT_COMMUNICATIONS_START -> createCommunicationsStart(message, timestamp, channelCode);
            case MessageFrame.MT_CONNECTION_REQUEST -> createConnectionRequest(message, timestamp, channelCode);
            case MessageFrame.MT_DISCONNECT_REQUEST -> new DisconnectRequestHeader(message, timestamp, true,
                channelCode);
            case MessageFrame.MT_ACKNOWLEDGEMENT -> new Acknowledgement(message, timestamp, true, channelCode);
            case MessageFrame.MT_MAINTENANCE_SYSTEM_REQUEST -> createMaintenance(message, timestamp, channelCode);
            case MessageFrame.MT_SYSTEM_REQUEST_ACKNOWLEDGEMENT -> new SystemRequestAcknowledgement(message,
                timestamp, true, channelCode);
            case MessageFrame.MT_SYSTEM_DELIVERY -> new SystemDeliveryHeader(message, timestamp, true, channelCode);
            case MessageFrame.MT_STATUS_POLLING_RESPONSE -> new StatusPollingResponseHeader(message, timestamp, true,
                channelCode);
            case MessageFrame.MT_STATUS_POLLING_REQUEST -> new StatusPollingRequestHeader(message, timestamp, true,
                channelCode);
            case MessageFrame.MT_BS_COMMAND -> new BSCommandHeader(message, timestamp, true, channelCode);
            case MessageFrame.MT_BS_ACCESS -> new BSAccessHeader(message, timestamp, true, channelCode);
            case MessageFrame.MT_BROADCAST -> createBroadcast(message, timestamp, channelCode);
            case MessageFrame.MT_AHOY_RANDOM_ACCESS ->
                HeaderMessage.getCommunicationFormat(message) == CommunicationFormat.DOWNLINK ?
                    new Ahoy(message, timestamp, true, channelCode) :
                    new RandomAccessRequest(message, timestamp, true, channelCode);
            case MessageFrame.MT_UDT_HEADER -> new UDTHeader(message, timestamp, true, channelCode);
            case MessageFrame.MT_APPENDED_DATA -> new AppendedData(message, timestamp, true, channelCode, 0);
            default -> new UnknownMessage(message, timestamp, true, "RESERVED MESSAGE TYPE:" + messageType,
                UnknownMessage.MESSAGE_TYPE, messageType);
        };

        //Communications start headers announce the payload of the superframes that follow
        if(created instanceof CommunicationsStartHeader || created instanceof SystemRequestAcknowledgement ||
            created instanceof SystemDeliveryHeader)
        {
            mCurrentMode = HeaderMessage.getCommunicationMode(message);
        }

        return created;
    }

    /**
     * Creates a communications start (MT = 0) message: a status delivery header or a communications start header.
     */
    private static DPMRMessage createCommunicationsStart(CorrectedBinaryMessage message, long timestamp,
                                                         int channelCode)
    {
        CommunicationMode mode = HeaderMessage.getCommunicationMode(message);

        if((mode == CommunicationMode.DATA_TYPE_1 || mode == CommunicationMode.DATA_TYPE_2) &&
            HeaderMessage.getMessageInformationType(message) == 1 && HeaderMessage.getMessageDetail(message) == 0)
        {
            return new StatusDeliveryHeader(message, timestamp, true, channelCode);
        }

        return new CommunicationsStartHeader(message, timestamp, true, channelCode);
    }

    /**
     * Creates a connection request (MT = 1) message.
     */
    private static DPMRMessage createConnectionRequest(CorrectedBinaryMessage message, long timestamp,
                                                       int channelCode)
    {
        if(HeaderMessage.getCallingAddress(message) == DPMRAddress.RLAI)
        {
            return new RepeatLastAckHeader(message, timestamp, true, channelCode);
        }

        if(HeaderMessage.getCommunicationMode(message) == CommunicationMode.MESSAGE_INFORMATION_SERVICE)
        {
            int service = HeaderMessage.getMessageInformationType(message);

            if(service == 0)
            {
                return new ShortDataDeliveryHeader(message, timestamp, true, channelCode);
            }
            else if(service == 3)
            {
                return new CallDiversionHeader(message, timestamp, true, channelCode);
            }
        }

        return new ConnectionRequestHeader(message, timestamp, true, channelCode);
    }

    /**
     * Creates a maintenance (BS downlink) or system request (MS uplink) message (MT = 4).
     */
    private static DPMRMessage createMaintenance(CorrectedBinaryMessage message, long timestamp, int channelCode)
    {
        if(HeaderMessage.getCommunicationFormat(message) != CommunicationFormat.DOWNLINK)
        {
            return new SystemRequestHeader(message, timestamp, true, channelCode);
        }

        if(HeaderMessage.isPreservation(message))
        {
            return new PreservationMessage(message, timestamp, true, channelCode);
        }
        else if(HeaderMessage.getMessageInformationType(message) == 1)
        {
            return new GuardMessage(message, timestamp, true, channelCode);
        }

        return new IdleMessage(message, timestamp, true, channelCode);
    }

    /**
     * Creates a broadcast (MT = 11) message.
     */
    private static DPMRMessage createBroadcast(CorrectedBinaryMessage message, long timestamp, int channelCode)
    {
        return switch(BroadcastMessage.getBroadcastType(message))
        {
            case BroadcastMessage.TYPE_ALOHA -> new BroadcastAloha(message, timestamp, true, channelCode);
            case BroadcastMessage.TYPE_ANNOUNCEMENT -> switch(BroadcastAnnouncement.getAnnouncementType(message))
            {
                case BroadcastAnnouncement.ANNOUNCEMENT_CALL_TIMERS -> new BroadcastCallTimers(message, timestamp,
                    true, channelCode);
                case BroadcastAnnouncement.ANNOUNCEMENT_VOTE_NOW -> new BroadcastVoteNow(message, timestamp, true,
                    channelCode);
                case BroadcastAnnouncement.ANNOUNCEMENT_MASS_REGISTRATION -> new BroadcastMassRegistration(message,
                    timestamp, true, channelCode);
                case BroadcastAnnouncement.ANNOUNCEMENT_REAL_TIME -> new BroadcastRealTime(message, timestamp, true,
                    channelCode);
                default -> new BroadcastAnnouncement(message, timestamp, true, channelCode);
            };
            case BroadcastMessage.TYPE_MOVE -> new BroadcastMove(message, timestamp, true, channelCode);
            case BroadcastMessage.TYPE_GOTO_CHANNEL -> new BroadcastGotoChannel(message, timestamp, true, channelCode);
            case BroadcastMessage.TYPE_AMBIENCE_LISTENING -> new AmbienceListening(message, timestamp, true,
                channelCode);
            default -> new UnknownMessage(message, timestamp, true, "RESERVED BROADCAST TYPE:" +
                BroadcastMessage.getBroadcastType(message), UnknownMessage.BROADCAST_TYPE,
                BroadcastMessage.getBroadcastType(message));
        };
    }

    /**
     * Creates the control channel and payload messages from a superframe payload frame: CCH (72 bits) followed by the
     * four TCH (288 bits).
     * @param frame bits
     * @param timestamp of the frame
     * @param expectedFrameNumber of the payload frame in the superframe, used when the CCH fails error detection
     * @return control channel message and the voice or data payload message
     */
    public List<DPMRMessage> createPayloadFrame(BinaryMessage frame, long timestamp, int expectedFrameNumber)
    {
        List<DPMRMessage> messages = new ArrayList<>();
        CorrectedBinaryMessage cch = DPMRChannelCoding.decodeControlBlock(frame, 0, 0);
        ControlChannel controlChannel = null;
        int frameNumber = expectedFrameNumber;

        if(cch != null)
        {
            controlChannel = new ControlChannel(cch, timestamp, true);
            mCurrentMode = ControlChannel.getCommunicationMode(cch);
            frameNumber = ControlChannel.getFrameNumber(cch);
            messages.add(controlChannel);
        }

        //The payload belongs to an established call when a header or a previous control channel set the mode
        boolean established = mCurrentMode != null;
        CommunicationMode mode = established ? mCurrentMode : CommunicationMode.VOICE;
        boolean attachedData = mode == CommunicationMode.VOICE_ATTACHED_DATA && controlChannel != null &&
            controlChannel.isDataPosition();

        if(mode.isVoice() && !attachedData)
        {
            CorrectedBinaryMessage tch = new CorrectedBinaryMessage(frame.getSubMessage(TCH_OFFSET,
                TCH_OFFSET + TCH_LENGTH));
            messages.add(new VoicePayload(tch, timestamp, established, frameNumber));
        }
        else if(mode == CommunicationMode.DATA_TYPE_2 || attachedData)
        {
            CorrectedBinaryMessage data = new CorrectedBinaryMessage(TYPE_2_BLOCK_DATA_LENGTH * 4);
            boolean valid = true;
            int corrected = 0;

            for(int x = 0; x < 4; x++)
            {
                int offset = TCH_OFFSET + x * DPMRChannelCoding.CCH_BLOCK_LENGTH;
                CorrectedBinaryMessage block = DPMRChannelCoding.decodeControlBlock(frame, offset, offset);

                if(block != null)
                {
                    data.load(x * TYPE_2_BLOCK_DATA_LENGTH, block.getSubMessage(0, TYPE_2_BLOCK_DATA_LENGTH));
                    corrected += block.getCorrectedBitCount();
                }
                else
                {
                    valid = false;
                }
            }

            data.setCorrectedBitCount(corrected);
            messages.add(new DataPayload(data, timestamp, valid, mode, frameNumber));
        }
        else
        {
            //Type 1 data: scrambling continues from the CCH across the uncoded payload
            CorrectedBinaryMessage data = new CorrectedBinaryMessage(frame.getSubMessage(TCH_OFFSET,
                TCH_OFFSET + TCH_LENGTH));
            DPMRChannelCoding.descramble(data, 0, TCH_LENGTH, TCH_OFFSET);
            messages.add(new DataPayload(data, timestamp, controlChannel != null, mode, frameNumber));
        }

        return messages;
    }

    /**
     * Creates the end frame message from the 72-bit end data.
     */
    public DPMRMessage createEndFrame(BinaryMessage frame, long timestamp)
    {
        mCurrentMode = null;
        CorrectedBinaryMessage end = DPMRChannelCoding.decodeEndBlock(frame, 0);

        if(end == null)
        {
            return new UnknownMessage(new CorrectedBinaryMessage(frame), timestamp, false, "END FRAME");
        }

        return new EndFrame(end, timestamp, true);
    }

    /**
     * Creates a packet data frame message: packet parameters (72 bits) followed by the data bits.  The scrambling
     * continues from the parameters across the data.
     */
    public DPMRMessage createPacketData(BinaryMessage frame, long timestamp)
    {
        CorrectedBinaryMessage parameters = DPMRChannelCoding.decodeControlBlock(frame, 0, 0);
        int dataLength = frame.size() - DPMRChannelCoding.CCH_BLOCK_LENGTH;
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(DPMRChannelCoding.CCH_DATA_LENGTH + dataLength);

        if(parameters != null)
        {
            message.load(0, parameters);
            message.setCorrectedBitCount(parameters.getCorrectedBitCount());
        }

        BinaryMessage data = frame.getSubMessage(DPMRChannelCoding.CCH_BLOCK_LENGTH, frame.size());
        DPMRChannelCoding.descramble(data, 0, dataLength, DPMRChannelCoding.CCH_BLOCK_LENGTH);
        message.load(DPMRChannelCoding.CCH_DATA_LENGTH, data);
        return new PacketData(message, timestamp, parameters != null);
    }

    /**
     * Creates the three SYScast messages from a beacon SYScast frame.
     */
    public List<DPMRMessage> createSysCast(BinaryMessage frame, long timestamp)
    {
        List<DPMRMessage> messages = new ArrayList<>();

        for(int x = 0; x < 3; x++)
        {
            CorrectedBinaryMessage field = DPMRChannelCoding.decodeSysCastBlock(frame, 0, x);

            if(field == null)
            {
                continue;
            }

            if(x == 0)
            {
                messages.add(new SysCastSystemIdentity(field, timestamp, true, x));
            }
            else
            {
                messages.add(switch(SysCastMessage.getSysCastType(field))
                {
                    case SysCastMessage.TYPE_CALL_TIMER_MS_TO_MS, SysCastMessage.TYPE_CALL_TIMER_LINE_AND_DATA ->
                        new SysCastCallTimer(field, timestamp, true, x);
                    case SysCastMessage.TYPE_REAL_TIME -> new SysCastRealTime(field, timestamp, true, x);
                    case SysCastMessage.TYPE_CALLING_PARTY_MSB, SysCastMessage.TYPE_CALLING_PARTY_LSB ->
                        new SysCastCallingParty(field, timestamp, true, x);
                    case SysCastMessage.TYPE_COMMON_FRAME_COUNTER -> new SysCastFrameCounter(field, timestamp, true, x);
                    default -> new SysCastUnknown(field, timestamp, true, x);
                });
            }
        }

        return messages;
    }
}
