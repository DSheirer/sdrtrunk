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

package io.github.dsheirer.module.decode.tetrapol;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.module.decode.tetrapol.coding.TetrapolCRC;
import io.github.dsheirer.module.decode.tetrapol.message.PagingMessage;
import io.github.dsheirer.module.decode.tetrapol.message.RandomAccessAnswer;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolMessage;
import io.github.dsheirer.module.decode.tetrapol.message.VoiceFrame;
import io.github.dsheirer.module.decode.tetrapol.message.link.CircuitDataSignalling;
import io.github.dsheirer.module.decode.tetrapol.message.link.HdlcCommand;
import io.github.dsheirer.module.decode.tetrapol.message.link.HdlcFrame;
import io.github.dsheirer.module.decode.tetrapol.message.link.LinkControlFrame;
import io.github.dsheirer.module.decode.tetrapol.message.link.StuffingFrame;
import io.github.dsheirer.module.decode.tetrapol.message.link.TransportFrame;
import io.github.dsheirer.module.decode.tetrapol.message.link.VoiceChannelSignalling;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.SystemInfo;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.Tsdu;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.TsduFactory;
import io.github.dsheirer.module.decode.tetrapol.phy.Frame;
import io.github.dsheirer.sample.Listener;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * TETRAPOL logical channel processor.  Routes decoded frames to the logical channels, assembles the data units and
 * creates the messages.
 *
 * Channel type detection: a control channel (CCH) is identified by the reception of D_SYSTEM_INFO on the broadcast
 * channel (BCH), which also establishes the frame number within the 200-frame superframe.  The CCH frames are then
 * routed by frame number (PAS 0001-3-3 5.1.3): BCH (frames 0-3, 100-103), PCH (98, 99, 198, 199 plus 48, 49, 148, 149
 * for multiplexing type 2), RCH (14 + 25n) and SDCH (all others).  A traffic channel (TCH) is identified by voice frames
 * or voice channel signalling, where data frames are routed by the associated signalling bit X to the SCH or SCH_TI.
 *
 * Data units on the BCH, SDCH, SCH and SCH_TI are HDLC frames that carry link layer signalling, transport layer
 * datagrams (UI) or transport protocol data units (I) that in turn carry the TSDU application messages.
 */
public class ChannelProcessor
{
    private static final int SUPERFRAME_LENGTH = 200;
    private static final int BCH_TIMEOUT_FRAMES = SUPERFRAME_LENGTH * 3;
    private static final int MAX_PENDING_SEGMENT_KEYS = 64;
    /**
     * Consecutive voice frames that identify a traffic channel.
     */
    private static final int VOICE_FRAMES_FOR_TRAFFIC = 3;
    /**
     * Stuffing pattern (PAS 0001-3-3 7.4.1.9): 40-bit sequence s(i) = s(i-3) ^ s(i-5) with initial value 00001.
     */
    private static final long[] STUFFING_PATTERNS = createStuffingPatterns();

    public enum ChannelType
    {
        UNKNOWN, CONTROL, TRAFFIC, DATA
    }

    private Listener<IMessage> mMessageListener;
    private ChannelType mChannelType = ChannelType.UNKNOWN;
    //Traffic channel that the control channel started for a dedicated data channel
    private boolean mDataChannel;
    //Logical channel of the frames being processed, for labelling the dispatched messages
    private TetrapolLogicalChannel mLogicalChannel = TetrapolLogicalChannel.UNKNOWN;
    private int mFrameNumber = -1;
    //Timestamp of the most recent frame since the last sync loss, or 0 when no frames were received since then
    private long mLastFrameTimestamp;
    private int mFramesSinceBch;
    //Frames since the previous voice frame, or -1 when there is none since the last sync loss
    private int mFramesSinceVoice = -1;
    private int mMuxType = SystemInfo.MUX_TYPE_DEFAULT;
    private final BlockAssembler mBchAssembler = new BlockAssembler();
    private final BlockAssembler mPchAssembler = new BlockAssembler();
    private final BlockAssembler mRchAssembler = new BlockAssembler();
    private final BlockAssembler mSdchAssembler = new BlockAssembler();
    private final BlockAssembler mSchAssembler = new BlockAssembler();
    private final BlockAssembler mSchTiAssembler = new BlockAssembler();
    private final Map<Integer,Map<Integer,CorrectedBinaryMessage>> mDatagramSegments = new HashMap<>();
    private final Map<Integer,Integer> mDatagramSegmentCounts = new HashMap<>();
    private final Map<Integer,CorrectedBinaryMessage> mTpduSegments = new HashMap<>();
    private SystemInfo mLastSystemInfo;
    //Voice frames held while the channel type is unknown, until enough consecutive voice frames identify a traffic
    //channel
    private final List<VoiceFrame> mPendingVoiceFrames = new ArrayList<>();

    public ChannelProcessor()
    {
    }

    /**
     * Registers the message listener
     */
    public void setMessageListener(Listener<IMessage> listener)
    {
        mMessageListener = listener;
    }

    /**
     * Sets this channel as a dedicated data channel (DDCH), which the control channel announces: its signal has the
     * structure of a traffic channel (PAS 0001-2 5.3.2) and doesn't identify it as a data channel.  Its frames are
     * labelled as the data channel (DCH).
     */
    public void setDataChannel(boolean dataChannel)
    {
        mDataChannel = dataChannel;
        mChannelType = dataChannel ? ChannelType.DATA : ChannelType.UNKNOWN;
    }

    /**
     * Detected channel type
     */
    public ChannelType getChannelType()
    {
        return mChannelType;
    }

    /**
     * Current frame number in the superframe, or -1 when unknown.
     */
    public int getFrameNumber()
    {
        return mFrameNumber;
    }

    /**
     * Dispatches the message, labelled with the channel type and the logical channel of the frames being processed.
     */
    private void dispatch(IMessage message)
    {
        if(message instanceof TetrapolMessage tetrapol)
        {
            tetrapol.setChannel(mChannelType, mLogicalChannel);
        }

        if(mMessageListener != null && message != null)
        {
            mMessageListener.receive(message);
        }
    }

    /**
     * Processes a decoded frame.
     */
    public void process(Frame frame)
    {
        mLastFrameTimestamp = frame.getTimestamp() > 0 ? frame.getTimestamp() : 1;

        if(mFrameNumber >= 0)
        {
            mFrameNumber = (mFrameNumber + 1) % SUPERFRAME_LENGTH;
            mFramesSinceBch++;

            if(mFramesSinceBch > BCH_TIMEOUT_FRAMES)
            {
                mFrameNumber = -1;
            }
        }

        frame.setFrameNumber(mFrameNumber);

        if(mFramesSinceVoice >= 0)
        {
            mFramesSinceVoice++;
        }

        if(frame.isVoice())
        {
            processVoice(frame);
            return;
        }

        mPendingVoiceFrames.clear();

        boolean consumedByBch = false;

        if(mChannelType != ChannelType.TRAFFIC)
        {
            //BCH detection uses all frames until the frame number is known, then only the BCH frames
            int position = mFrameNumber % 100;

            if(mFrameNumber < 0 || (position >= 0 && position <= 3))
            {
                consumedByBch = processBch(frame);
            }
        }

        if(mChannelType == ChannelType.CONTROL && mFrameNumber >= 0)
        {
            int position = mFrameNumber % 100;

            if(position <= 3)
            {
                return;
            }

            if(position == 98 || position == 99 ||
                (mMuxType == SystemInfo.MUX_TYPE_2 && (position == 48 || position == 49)))
            {
                processPch(frame);
            }
            else if(position % 25 == 14)
            {
                processRch(frame);
            }
            else
            {
                processHdlc(mSdchAssembler.push(frame), TetrapolLogicalChannel.SDCH);
            }

            return;
        }

        if(consumedByBch)
        {
            mSchAssembler.reset();
            mSchTiAssembler.reset();
            return;
        }

        //Traffic channel, or an unidentified channel
        if(frame.getAsbX())
        {
            processHdlc(mSchTiAssembler.push(frame), TetrapolLogicalChannel.SCH_TI);
        }
        else
        {
            processHdlc(mSchAssembler.push(frame), mChannelType == ChannelType.DATA ? TetrapolLogicalChannel.DCH :
                TetrapolLogicalChannel.SCH);
        }
    }

    /**
     * Processes a voice frame.  The voice frame check is a 3-bit CRC, so a data frame that fails its own check passes
     * as a voice frame by chance about once in 8 frames.  A control channel doesn't carry voice, so a voice frame there
     * is a false pass and is dropped.  On a channel that isn't identified yet, the voice frames are held until
     * VOICE_FRAMES_FOR_TRAFFIC consecutive voice frames identify a traffic channel, so an isolated false pass doesn't
     * mark the channel as a traffic channel.
     */
    private void processVoice(Frame frame)
    {
        if(mChannelType == ChannelType.CONTROL)
        {
            return;
        }

        VoiceFrame voiceFrame = new VoiceFrame(new CorrectedBinaryMessage(frame.getPayload().length,
            frame.getPayload()), frame.getTimestamp(), frame.isValid(), mFrameNumber, Math.max(0, mFramesSinceVoice - 1));
        mFramesSinceVoice = 0;
        mLogicalChannel = TetrapolLogicalChannel.VCH;

        if(mChannelType == ChannelType.TRAFFIC)
        {
            dispatch(voiceFrame);
            return;
        }

        mPendingVoiceFrames.add(voiceFrame);

        if(mPendingVoiceFrames.size() >= VOICE_FRAMES_FOR_TRAFFIC)
        {
            mChannelType = ChannelType.TRAFFIC;

            for(VoiceFrame pending : mPendingVoiceFrames)
            {
                dispatch(pending);
            }

            mPendingVoiceFrames.clear();
        }
    }

    /**
     * Processes the frame on the broadcast channel.
     * @return true if a D_SYSTEM_INFO was decoded with this frame
     */
    private boolean processBch(Frame frame)
    {
        mLogicalChannel = TetrapolLogicalChannel.BCH;
        BlockAssembler.DataUnit unit = mBchAssembler.push(frame);

        if(unit == null)
        {
            return false;
        }

        boolean[] bits = unit.bits();

        if(!TetrapolCRC.checkFCS(bits, bits.length))
        {
            return false;
        }

        CorrectedBinaryMessage message = toFieldOrder(bits, 0, bits.length);
        HdlcFrame hdlc = new LinkControlFrame(message, unit.timestamp(), true);

        if(hdlc.getCommand() != HdlcCommand.UNNUMBERED_INFORMATION || !hdlc.isAllStations())
        {
            return false;
        }

        CorrectedBinaryMessage tsdu = getDatagramTsdu(message, hdlc.getInformationLength());

        if(tsdu == null || tsdu.size() < 8 || tsdu.getInt(0, 7) != 0x90)
        {
            return false;
        }

        SystemInfo systemInfo = new SystemInfo(tsdu, unit.timestamp(), getLinkAddress(message),
            TetrapolLogicalChannel.BCH);
        mChannelType = ChannelType.CONTROL;
        mMuxType = systemInfo.getMuxType();
        mFrameNumber = 100 * systemInfo.getBchIndicator() + unit.blockCount() - 1;
        mFramesSinceBch = 0;
        mLastSystemInfo = systemInfo;
        dispatch(systemInfo);
        return true;
    }

    /**
     * Most recent system information, or null.
     */
    public SystemInfo getLastSystemInfo()
    {
        return mLastSystemInfo;
    }

    private void processPch(Frame frame)
    {
        mLogicalChannel = TetrapolLogicalChannel.PCH;
        BlockAssembler.DataUnit unit = mPchAssembler.push(frame);

        if(unit != null && unit.blockCount() == 2)
        {
            dispatch(new PagingMessage(toFieldOrder(unit.bits(), 0, unit.bits().length), unit.timestamp(), true));
        }
    }

    private void processRch(Frame frame)
    {
        mLogicalChannel = TetrapolLogicalChannel.RCH;
        BlockAssembler.DataUnit unit = mRchAssembler.push(frame);

        if(unit != null && unit.blockCount() == 1)
        {
            boolean valid = TetrapolCRC.checkFCS(unit.bits(), unit.bits().length);
            dispatch(new RandomAccessAnswer(toFieldOrder(unit.bits(), 0, unit.bits().length), unit.timestamp(),
                valid));
        }
    }

    /**
     * Processes an assembled data unit as an HDLC frame.
     */
    private void processHdlc(BlockAssembler.DataUnit unit, TetrapolLogicalChannel channel)
    {
        mLogicalChannel = channel;

        if(unit == null)
        {
            return;
        }

        boolean[] bits = unit.bits();
        long timestamp = unit.timestamp();
        CorrectedBinaryMessage message = toFieldOrder(bits, 0, bits.length);
        boolean valid = TetrapolCRC.checkFCS(bits, bits.length);

        if(!valid)
        {
            int stuffing = getStuffingPatternIndex(message);

            if(stuffing >= 0)
            {
                dispatch(new StuffingFrame(message, timestamp, stuffing));
            }
            else
            {
                dispatch(new LinkControlFrame(message, timestamp, false));
            }

            return;
        }

        HdlcFrame frame = new LinkControlFrame(message, timestamp, true);
        int informationLength = frame.getInformationLength();

        switch(frame.getCommand())
        {
            case UI_VOICE_CHANNEL:
                mChannelType = ChannelType.TRAFFIC;
                dispatch(new VoiceChannelSignalling(message, timestamp, true));
                break;
            case UI_CIRCUIT_DATA:
                dispatch(new CircuitDataSignalling(message, timestamp, true));
                break;
            case UNNUMBERED_INFORMATION:
                processDatagram(message, informationLength, timestamp, channel);
                break;
            case INFORMATION:
                processTpdu(message, informationLength, timestamp, channel);
                break;
            default:
                dispatch(frame);
                break;
        }
    }

    /**
     * Link address (16 bits) of the HDLC frame.
     */
    private static int getLinkAddress(CorrectedBinaryMessage message)
    {
        return message.getInt(0, 15);
    }

    /**
     * Value of the information octet of the HDLC frame.
     */
    private static int getInformationOctet(CorrectedBinaryMessage message, int index)
    {
        int offset = HdlcFrame.INFORMATION_OFFSET + index * 8;
        return message.getInt(offset, offset + 7);
    }

    /**
     * Extracts the octets of the information field as a new message.
     * @param start information octet index
     * @param length in octets
     */
    private static CorrectedBinaryMessage getInformation(CorrectedBinaryMessage message, int start, int length)
    {
        int offset = HdlcFrame.INFORMATION_OFFSET + start * 8;
        CorrectedBinaryMessage extracted = new CorrectedBinaryMessage(length * 8);

        for(int x = 0; x < length * 8; x++)
        {
            if(message.get(offset + x))
            {
                extracted.set(x);
            }
        }

        return extracted;
    }

    /**
     * Extracts the TSDU from an unsegmented datagram (DU) carried in a UI frame.
     * @return TSDU or null if the datagram is segmented
     */
    private static CorrectedBinaryMessage getDatagramTsdu(CorrectedBinaryMessage message, int informationLength)
    {
        if(informationLength < 1)
        {
            return null;
        }

        int header = getInformationOctet(message, 0);
        boolean extension = (header & 0x80) != 0;
        boolean segmented = (header & 0x40) != 0;

        if(extension || segmented)
        {
            return null;
        }

        if(informationLength > 3)
        {
            int length = Math.min(getInformationOctet(message, 1), informationLength - 2);
            return getInformation(message, 2, length);
        }

        return getInformation(message, 1, informationLength - 1);
    }

    /**
     * Processes a transport layer datagram (DU) carried in a UI frame (PAS 0001-3-3 9.5).
     */
    private void processDatagram(CorrectedBinaryMessage message, int informationLength, long timestamp,
                                 TetrapolLogicalChannel channel)
    {
        int linkAddress = getLinkAddress(message);

        if(informationLength < 1)
        {
            dispatch(new LinkControlFrame(message, timestamp, true));
            return;
        }

        CorrectedBinaryMessage tsdu = getDatagramTsdu(message, informationLength);

        if(tsdu != null)
        {
            if(tsdu.size() >= 8)
            {
                dispatch(TsduFactory.create(tsdu, timestamp, linkAddress, channel));
            }
            else
            {
                dispatch(new LinkControlFrame(message, timestamp, true));
            }

            return;
        }

        //Segmented datagram: header octet (EXT=1), segmentation reference octet and packet number octet
        int header = getInformationOctet(message, 0);

        if((header & 0x80) == 0 || informationLength < 3)
        {
            dispatch(new TransportFrame(message, timestamp, true, "UNSUPPORTED DATAGRAM"));
            return;
        }

        boolean lastSegment = (header & 0x40) == 0;
        int reference = getInformationOctet(message, 1) & 0x7F;
        int packet = getInformationOctet(message, 2) & 0x3F;
        int key = (linkAddress << 7) | reference;

        if(mDatagramSegments.size() > MAX_PENDING_SEGMENT_KEYS && !mDatagramSegments.containsKey(key))
        {
            mDatagramSegments.clear();
            mDatagramSegmentCounts.clear();
        }

        Map<Integer,CorrectedBinaryMessage> segments = mDatagramSegments.computeIfAbsent(key, k -> new HashMap<>());
        segments.put(packet, message);

        if(lastSegment)
        {
            mDatagramSegmentCounts.put(key, packet + 1);
        }

        Integer count = mDatagramSegmentCounts.get(key);

        if(count == null || segments.size() < count)
        {
            dispatch(new TransportFrame(message, timestamp, true, "DATAGRAM SEGMENT REF:" + reference +
                " PACKET:" + packet));
            return;
        }

        //Reassemble
        CorrectedBinaryMessage assembled = new CorrectedBinaryMessage(0);
        int assembledLength = 0;

        for(int x = 0; x < count; x++)
        {
            CorrectedBinaryMessage segment = segments.get(x);

            if(segment == null)
            {
                return;
            }

            int segmentInformationLength = (segment.size() / 8) - HdlcFrame.HEADER_AND_FCS_OCTETS;
            int headerLength = 1;

            while(headerLength < segmentInformationLength &&
                (getInformationOctet(segment, headerLength - 1) & 0x80) != 0)
            {
                headerLength++;
            }

            int start;
            int length;

            if(x == count - 1)
            {
                length = Math.min(getInformationOctet(segment, headerLength), segmentInformationLength -
                    headerLength - 1);
                start = headerLength + 1;
            }
            else
            {
                start = headerLength;
                length = segmentInformationLength - headerLength;
            }

            if(length > 0)
            {
                assembled = append(assembled, assembledLength, getInformation(segment, start, length));
                assembledLength += length * 8;
            }
        }

        mDatagramSegments.remove(key);
        mDatagramSegmentCounts.remove(key);

        if(assembledLength >= 8)
        {
            dispatch(TsduFactory.create(assembled, timestamp, linkAddress, channel));
        }
    }

    /**
     * Appends the bits to the message, returning the new (larger) message.
     */
    private static CorrectedBinaryMessage append(CorrectedBinaryMessage message, int length,
                                                 CorrectedBinaryMessage bits)
    {
        CorrectedBinaryMessage combined = new CorrectedBinaryMessage(length + bits.size());

        for(int x = 0; x < length; x++)
        {
            if(message.get(x))
            {
                combined.set(x);
            }
        }

        for(int x = 0; x < bits.size(); x++)
        {
            if(bits.get(x))
            {
                combined.set(length + x);
            }
        }

        return combined;
    }

    /**
     * Processes a transport protocol data unit (TPDU) carried in an I frame (PAS 0001-3-3 9.4).
     */
    private void processTpdu(CorrectedBinaryMessage message, int informationLength, long timestamp,
                             TetrapolLogicalChannel channel)
    {
        if(informationLength < 2)
        {
            dispatch(new TransportFrame(message, timestamp, true, null));
            return;
        }

        int header = getInformationOctet(message, 0);
        boolean extension = (header & 0x80) != 0;
        boolean segmented = (header & 0x40) != 0;
        boolean data = (header & 0x20) != 0;
        int code = header & 0x1F;
        int parameter = getInformationOctet(message, 1) >> 4;
        int linkAddress = getLinkAddress(message);
        int key = (linkAddress << 4) | parameter;

        if(extension || parameter == 0xF)
        {
            dispatch(new TransportFrame(message, timestamp, true, parameter == 0xF ? "DISCONNECT INDICATION" : null));
            return;
        }

        int payloadStart = 2;
        int payloadLength = informationLength - 2;

        if(!segmented)
        {
            if(data && payloadLength > 0)
            {
                int length = getInformationOctet(message, payloadStart);

                if(length > payloadLength - 1)
                {
                    mTpduSegments.remove(key);
                    dispatch(new TransportFrame(message, timestamp, true, "INVALID LENGTH"));
                    return;
                }

                payloadLength = length;
                payloadStart++;
            }
            else
            {
                payloadLength = 0;
            }
        }

        int prefix = code >> 3;

        if(prefix == 0)
        {
            //Connection request: skip the 2 octet references
            payloadStart += 2;
            payloadLength -= 2;
        }
        else if(prefix == 1)
        {
            //Connection confirm
            dispatch(new TransportFrame(message, timestamp, true, null));
            return;
        }

        if(payloadLength < 0)
        {
            dispatch(new TransportFrame(message, timestamp, true, "INVALID LENGTH"));
            return;
        }

        CorrectedBinaryMessage payload = getInformation(message, payloadStart, payloadLength);

        if(segmented)
        {
            if(mTpduSegments.size() > MAX_PENDING_SEGMENT_KEYS && !mTpduSegments.containsKey(key))
            {
                mTpduSegments.clear();
            }

            CorrectedBinaryMessage existing = mTpduSegments.get(key);
            mTpduSegments.put(key, existing == null ? payload : append(existing, existing.size(), payload));
            dispatch(new TransportFrame(message, timestamp, true, "SEGMENT"));
            return;
        }

        CorrectedBinaryMessage existing = mTpduSegments.remove(key);

        if(existing != null)
        {
            payload = append(existing, existing.size(), payload);
        }

        if(payload.size() >= 8)
        {
            Tsdu tsdu = TsduFactory.create(payload, timestamp, linkAddress, channel);
            dispatch(tsdu);
        }
        else
        {
            dispatch(new TransportFrame(message, timestamp, true, null));
        }
    }

    /**
     * Converts bits in transmission order (each octet least significant bit first) to a message in field order (each
     * octet most significant bit first).
     */
    public static CorrectedBinaryMessage toFieldOrder(boolean[] bits, int start, int length)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(length);

        for(int x = 0; x < length; x++)
        {
            if(bits[start + x])
            {
                int octet = x / 8;
                int bit = x % 8;
                message.set(octet * 8 + 7 - bit);
            }
        }

        return message;
    }

    /**
     * Creates the 40 rotations of the 40-bit stuffing pattern.
     */
    private static long[] createStuffingPatterns()
    {
        int[] sequence = new int[40];
        sequence[4] = 1;

        for(int x = 5; x < 40; x++)
        {
            sequence[x] = sequence[x - 3] ^ sequence[x - 5];
        }

        //Reverse the sequence so that the most significant bit is the final sequence bit
        long pattern = 0;

        for(int x = 39; x >= 0; x--)
        {
            pattern = (pattern << 1) | sequence[x];
        }

        long[] patterns = new long[40];
        long mask = (1L << 40) - 1;

        for(int x = 0; x < 40; x++)
        {
            patterns[x] = pattern;
            pattern = ((pattern << 1) | (pattern >>> 39)) & mask;
        }

        return patterns;
    }

    /**
     * Identifies a stuffing frame: a UI frame to no station with a 40-bit stuffing pattern in place of the information
     * and FCS.
     * @return pattern index or -1
     */
    private static int getStuffingPatternIndex(CorrectedBinaryMessage message)
    {
        if(message.size() != 64 || message.getInt(1, 3) != 7 || message.getInt(4, 15) != 0 ||
            HdlcCommand.fromValue(message.getInt(16, 23)) != HdlcCommand.UNNUMBERED_INFORMATION)
        {
            return -1;
        }

        long value = message.getLong(24, 63);

        for(int x = 0; x < STUFFING_PATTERNS.length; x++)
        {
            if(STUFFING_PATTERNS[x] == value)
            {
                return x;
            }
        }

        return -1;
    }

    /**
     * Resets the logical channel state after a sync loss.
     */
    public void syncLost()
    {
        mFrameNumber = -1;
        mFramesSinceVoice = -1;
        resetAssemblers();

        //Announce the sync loss once, after frames were received, so that the decoder state can end the call
        if(mLastFrameTimestamp != 0)
        {
            dispatch(new SyncLossMessage(mLastFrameTimestamp, 0, Protocol.TETRAPOL));
            mLastFrameTimestamp = 0;
        }
    }

    /**
     * Resets all state, for example after a frequency change.
     */
    public void reset()
    {
        syncLost();
        mChannelType = mDataChannel ? ChannelType.DATA : ChannelType.UNKNOWN;
        mLastSystemInfo = null;
    }

    private void resetAssemblers()
    {
        mPendingVoiceFrames.clear();
        mBchAssembler.reset();
        mPchAssembler.reset();
        mRchAssembler.reset();
        mSdchAssembler.reset();
        mSchAssembler.reset();
        mSchTiAssembler.reset();
        mDatagramSegments.clear();
        mDatagramSegmentCounts.clear();
        mTpduSegments.clear();
    }
}
