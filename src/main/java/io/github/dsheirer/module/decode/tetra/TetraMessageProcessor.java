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

package io.github.dsheirer.module.decode.tetra;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.tetra.coding.TetraFrameCheckSequence;
import io.github.dsheirer.module.decode.tetra.message.TetraAddress;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.TetraMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraMessageFactory;
import io.github.dsheirer.module.decode.tetra.message.cmce.DSdsData;
import io.github.dsheirer.module.decode.tetra.message.cmce.USdsData;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmAddressing;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmMessage;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmMessageFactory;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmShortDataMessage;
import io.github.dsheirer.module.decode.tetra.message.llc.LlcMessage;
import io.github.dsheirer.module.decode.tetra.message.llc.LlcMessageFactory;
import io.github.dsheirer.module.decode.tetra.message.llc.SegmentMessage;
import io.github.dsheirer.module.decode.tetra.message.mac.DmacData;
import io.github.dsheirer.module.decode.tetra.message.mac.DmacEnd;
import io.github.dsheirer.module.decode.tetra.message.mac.DmacFrag;
import io.github.dsheirer.module.decode.tetra.message.mac.DmacSync;
import io.github.dsheirer.module.decode.tetra.message.mac.MacEnd;
import io.github.dsheirer.module.decode.tetra.message.mac.MacFrag;
import io.github.dsheirer.module.decode.tetra.message.mac.MacMessage;
import io.github.dsheirer.module.decode.tetra.message.mac.MacResource;
import io.github.dsheirer.module.decode.tetra.message.mac.MacSync;
import io.github.dsheirer.module.decode.tetra.message.mac.MacTraffic;
import io.github.dsheirer.module.decode.tetra.message.mac.MacUSignal;
import io.github.dsheirer.module.decode.tetra.message.mle.DRestoreAck;
import io.github.dsheirer.module.decode.tetra.message.sds.ConcatenatedSdsPart;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsConcatenatedMessage;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsReassembler;
import io.github.dsheirer.module.decode.tetra.phy.ITetraBlockListener;
import io.github.dsheirer.module.decode.tetra.phy.TetraBlock;
import io.github.dsheirer.module.decode.tetra.phy.TetraLogicalChannel;
import io.github.dsheirer.module.decode.tetra.phy.TetraMessageFramer;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.sample.Listener;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Converts channel decoded blocks into messages: separates the MAC PDUs of a block, reassembles fragmented and
 * segmented SDUs, and passes the SDUs up through the LLC and layer 3 protocols.  Each layer is emitted as its own
 * message.
 */
public class TetraMessageProcessor implements ITetraBlockListener
{
    //Fragments are discarded when the following fragment doesn't arrive within this period
    private static final long FRAGMENT_TIMEOUT_MILLIS = 1500;
    private static final int MAX_SEGMENTED_SDUS = 64;

    private final TetraMessageFramer mMessageFramer;
    private Listener<IMessage> mListener;
    private final Fragment[] mFragments = new Fragment[4];
    private final Map<String,Segments> mSegments = new LinkedHashMap<>();
    private final String[] mPreviousAccessAssign = new String[8];
    private final SdsReassembler mSdsReassembler = new SdsReassembler();
    private TetraBlock mPendingSynchronization;

    /**
     * Fragmented MAC SDU under reassembly
     */
    private static class Fragment
    {
        private final TetraContext mContext;
        private final DmAddressing mAddressing;
        private CorrectedBinaryMessage mBits;
        private long mTimestamp;

        private Fragment(TetraContext context, DmAddressing addressing, CorrectedBinaryMessage bits)
        {
            mContext = context;
            mAddressing = addressing;
            mBits = bits;
            mTimestamp = context.timestamp();
        }
    }

    /**
     * Segmented advanced link TL-SDU under reassembly
     */
    private static class Segments
    {
        private final Map<Integer,CorrectedBinaryMessage> mSegments = new TreeMap<>();
        private int mFinalSegment = -1;
        private boolean mFcs;
    }

    public TetraMessageProcessor(TetraMessageFramer framer)
    {
        mMessageFramer = framer;
    }

    public void setMessageListener(Listener<IMessage> listener)
    {
        mListener = listener;
    }

    public void reset()
    {
        Arrays.fill(mFragments, null);
        Arrays.fill(mPreviousAccessAssign, null);

        mSegments.clear();
        mPendingSynchronization = null;
    }

    @Override
    public void syncLost(int bitsProcessed, long timestamp)
    {
        reset();

        if(mListener != null)
        {
            mListener.receive(new SyncLossMessage(timestamp, bitsProcessed, Protocol.TETRA));
        }
    }

    /**
     * Discards the partially reconstructed TM-SDU of the timeslot when an SCH/F or SCH/HD block on it fails to decode
     * (EN 300 392-2 clause 23.4.3.1.1 criterion ii)
     */
    @Override
    public void blockFailed(TetraLogicalChannel channel, int timeslot, long timestamp)
    {
        int index = (timeslot - 1) & 3;

        if((channel == TetraLogicalChannel.SCH_F || channel == TetraLogicalChannel.SCH_HD) &&
            mFragments[index] != null && mFragments[index].mAddressing == null)
        {
            mFragments[index] = null;
        }
    }

    @Override
    public void receive(TetraBlock block)
    {
        TetraContext context = TetraContext.from(block);

        switch(block.channel())
        {
            case BSCH -> dispatch(new MacSync(block.bits(), context));
            case AACH -> processAccessAssign(block, context);
            case SCH_F, SCH_HD, STCH -> processDownlinkBlock(block.bits(), context,
                block.channel() == TetraLogicalChannel.STCH);
            case TCH, DM_TCH -> dispatch(new MacTraffic(block.bits(), context, block.blockNumber() == 2,
                block.softBits()));
            case DM_SCH_S -> processSynchronization(block);
            case DM_SCH_H -> processSynchronizationHalf(block);
            case DM_SCH_F, DM_STCH -> processDirectBlock(block.bits(), context);
        }
    }

    private void dispatch(TetraMessage message)
    {
        if(message != null && mListener != null)
        {
            mListener.receive(message);
            reassemble(message);
        }
    }

    /**
     * Adds a concatenated SDS part to its message and dispatches the message when this part completes it
     */
    private void reassemble(TetraMessage message)
    {
        SdsConcatenatedMessage assembled = switch(message)
        {
            case DSdsData data when data.getSdsMessage() instanceof ConcatenatedSdsPart part ->
                mSdsReassembler.add(part, data.getContext(), data.getCallingRadio() != null ?
                    data.getCallingRadio().getValue() : 0, data.getContext().address().ssi());
            case USdsData data when data.getSdsMessage() instanceof ConcatenatedSdsPart part ->
                mSdsReassembler.add(part, data.getContext(), data.getContext().address().ssi(),
                    data.getCalledRadio() != null ? data.getCalledRadio().getValue() : 0);
            case DmShortDataMessage data when data.getSdsMessage() instanceof ConcatenatedSdsPart part ->
                mSdsReassembler.add(part, data.getContext(), data.getAddressing().source(),
                    data.getAddressing().destination());
            default -> null;
        };

        if(assembled != null)
        {
            mListener.receive(assembled);
        }
    }

    /**
     * Access assignments arrive in every slot, so they are only dispatched when the content for a timeslot changes
     */
    private void processAccessAssign(TetraBlock block, TetraContext context)
    {
        MacMessage assign = TetraMessageFactory.createAccessAssign(block.bits(), context);
        //Frames 1-17 and frame 18 have different content, so they are tracked separately
        int index = ((block.timeslot() - 1) & 3) + (block.frame() == 18 ? 4 : 0);
        String content = block.bits().toBinaryString();

        if(!content.equals(mPreviousAccessAssign[index]))
        {
            mPreviousAccessAssign[index] = content;
            dispatch(assign);
        }
    }

    /**
     * Indicates if the bits are the fill pattern: a one followed only by zeros, or all zeros
     */
    private static boolean isFill(CorrectedBinaryMessage bits, int start)
    {
        return bits.nextSetBit(start + 1) < 0 || bits.nextSetBit(start + 1) >= bits.size();
    }

    /**
     * Processes the one or more MAC PDUs in a downlink block
     */
    private void processDownlinkBlock(CorrectedBinaryMessage bits, TetraContext context, boolean stealingChannel)
    {
        int offset = 0;

        while(offset + 16 <= bits.size() && !isFill(bits, offset))
        {
            CorrectedBinaryMessage remaining = offset == 0 ? bits : bits.getSubMessage(offset, bits.size());
            MacMessage mac = TetraMessageFactory.createDownlinkMac(remaining, getDownlinkContext(remaining, context),
                stealingChannel);

            if(mac == null || (mac instanceof MacResource resource && resource.isNullPdu()))
            {
                return;
            }

            dispatch(mac);
            processDownlinkMac(mac);

            if(mac.getPduLength() <= 0 || mac.getPduLength() >= remaining.size())
            {
                return;
            }

            offset += mac.getPduLength();
        }
    }

    /**
     * Context of the downlink MAC PDU.  A MAC-FRAG or MAC-END has no address of its own: it continues the TM-SDU of
     * the MAC-RESOURCE that started the fragmentation on its timeslot, so it takes that MAC-RESOURCE's address and
     * encryption mode.
     * @param pdu starting at the first bit of the MAC PDU
     * @param context of the block
     */
    private TetraContext getDownlinkContext(CorrectedBinaryMessage pdu, TetraContext context)
    {
        Fragment fragment = mFragments[(context.timeslot() - 1) & 3];

        if(pdu.getInt(0, 1) == 1 && fragment != null && fragment.mAddressing == null &&
            context.timestamp() - fragment.mTimestamp <= FRAGMENT_TIMEOUT_MILLIS)
        {
            return context.withAddress(fragment.mContext.address(), fragment.mContext.encryptionMode());
        }

        return context;
    }

    private void processDownlinkMac(MacMessage mac)
    {
        int index = (mac.getTimeslot() - 1) & 3;

        if(mac instanceof MacResource resource)
        {
            CorrectedBinaryMessage sdu = resource.getTmSdu();

            if(resource.isStartOfFragmentation())
            {
                mFragments[index] = sdu != null ? new Fragment(resource.getContext(), null, sdu) : null;
            }
            else if(sdu != null && !resource.getContext().isEncrypted())
            {
                processTmSdu(sdu, resource.getContext());
            }
        }
        else if(mac instanceof MacFrag || mac instanceof MacEnd)
        {
            Fragment fragment = append(index, mac);

            if(mac instanceof MacEnd && fragment != null)
            {
                mFragments[index] = null;

                if(!fragment.mContext.isEncrypted())
                {
                    processTmSdu(fragment.mBits, fragment.mContext);
                }
            }
        }
        else if(mac.getTmSduStart() >= 0 && mac.getTmSdu() != null && !mac.getContext().isEncrypted() &&
            !(mac instanceof MacUSignal))
        {
            processTmSdu(mac.getTmSdu(), mac.getContext());
        }
    }

    /**
     * Appends a continuation fragment
     * @return the fragment under reassembly, or null if there is none
     */
    private Fragment append(int index, MacMessage mac)
    {
        Fragment fragment = mFragments[index];

        if(fragment == null || mac.getTimestamp() - fragment.mTimestamp > FRAGMENT_TIMEOUT_MILLIS)
        {
            mFragments[index] = null;
            return null;
        }

        fragment.mTimestamp = mac.getTimestamp();
        CorrectedBinaryMessage sdu = mac.getTmSdu();

        if(sdu != null)
        {
            fragment.mBits = concatenate(fragment.mBits, sdu);
        }

        return fragment;
    }

    private static CorrectedBinaryMessage concatenate(CorrectedBinaryMessage first, CorrectedBinaryMessage second)
    {
        CorrectedBinaryMessage combined = new CorrectedBinaryMessage(first.size() + second.size());

        for(int x = first.nextSetBit(0); x >= 0 && x < first.size(); x = first.nextSetBit(x + 1))
        {
            combined.set(x);
        }

        for(int x = second.nextSetBit(0); x >= 0 && x < second.size(); x = second.nextSetBit(x + 1))
        {
            combined.set(first.size() + x);
        }

        return combined;
    }

    /**
     * Processes the LLC PDU in a TM-SDU
     */
    private void processTmSdu(CorrectedBinaryMessage tmSdu, TetraContext context)
    {
        LlcMessage llc = LlcMessageFactory.create(tmSdu, context);

        if(llc == null)
        {
            return;
        }

        //A segment that completes a TL-SDU is marked invalid before it's dispatched when the TL-SDU fails its frame
        //check sequence
        CorrectedBinaryMessage tlSdu = llc instanceof SegmentMessage segment ? processSegment(segment) :
            (llc.isValid() ? llc.getSdu() : null);
        dispatch(llc);
        processTlSdu(tlSdu, context);
    }

    /**
     * Adds the segment to its TL-SDU
     * @return the TL-SDU when this segment completes it and it passes its frame check sequence, or null
     */
    private CorrectedBinaryMessage processSegment(SegmentMessage segment)
    {
        TetraAddress address = segment.getContext().address();
        String key = address.ssi() + ":" + address.eventLabel() + ":" + segment.getLinkNumber() + ":" +
            segment.getSequenceNumber() + ":" + segment.isUnacknowledged() + ":" +
            segment.getTimeslot();
        Segments segments = mSegments.computeIfAbsent(key, k -> new Segments());

        if(mSegments.size() > MAX_SEGMENTED_SDUS)
        {
            mSegments.remove(mSegments.keySet().iterator().next());
        }

        int start = segment.getSduStart();

        //A final segment may be empty when the previous segment carried the end of the TL-SDU and its frame check
        //sequence
        if(start > segment.length() || (start == segment.length() && !segment.isFinalSegment()))
        {
            return null;
        }

        segments.mSegments.put(segment.getSegmentNumber(),
            segment.getMessage().getSubMessage(start, segment.length()));

        if(segment.isFinalSegment())
        {
            segments.mFinalSegment = segment.getSegmentNumber();
            segments.mFcs = segment.hasFcs();
        }

        if(segments.mFinalSegment >= 0 && segments.mSegments.size() == segments.mFinalSegment + 1)
        {
            CorrectedBinaryMessage sdu = new CorrectedBinaryMessage(0);

            for(CorrectedBinaryMessage part: segments.mSegments.values())
            {
                sdu = concatenate(sdu, part);
            }

            mSegments.remove(key);

            //The frame check sequence of the TL-SDU follows it in the final segment
            if(segments.mFcs)
            {
                int end = sdu.size() - TetraFrameCheckSequence.LENGTH;

                if(!TetraFrameCheckSequence.check(sdu, 0, end))
                {
                    segment.setFrameCheckSequenceFailed();
                    return null;
                }

                sdu = sdu.getSubMessage(0, end);
            }

            return sdu;
        }

        return null;
    }

    private void processTlSdu(CorrectedBinaryMessage tlSdu, TetraContext context)
    {
        if(tlSdu == null)
        {
            return;
        }

        TetraMessage message = TetraMessageFactory.createLayer3(tlSdu, context, false);
        dispatch(message);

        if(message instanceof DRestoreAck restore && restore.getSdu().size() > 0)
        {
            dispatch(TetraMessageFactory.createDownlinkCmce(restore.getSdu(), context));
        }
    }

    /**
     * DM synchronization burst SCH/S: holds the block until the SCH/H arrives and updates the slot and frame counters
     */
    private void processSynchronization(TetraBlock block)
    {
        mPendingSynchronization = block;
        int slot = block.bits().getInt(12, 13) + 1;
        int frame = block.bits().getInt(14, 18);
        mMessageFramer.setCounters(slot, frame, isChannelB(block.bits()));
    }

    private void processSynchronizationHalf(TetraBlock block)
    {
        TetraBlock synchronization = mPendingSynchronization;
        mPendingSynchronization = null;

        if(synchronization == null || synchronization.timestamp() != block.timestamp())
        {
            return;
        }

        CorrectedBinaryMessage combined = concatenate(synchronization.bits(), block.bits());
        int frame = combined.getInt(14, 18);
        //Messages are reported for their DM channel (1 = A, 2 = B), whichever timeslot carries them
        int channel = isChannelB(combined) ? 2 : 1;
        TetraContext context = new TetraContext(block.timestamp(), channel, frame, block.multiframe(),
            TetraLogicalChannel.DM_SCH_S, TetraAddress.NONE, 0);
        DmacSync sync = new DmacSync(combined, context);
        dispatch(sync);
        DmAddressing addressing = sync.getAddressing();
        updateDirectModeState(addressing, channel);
        CorrectedBinaryMessage sdu = sync.getTmSdu();

        if(sync.isFragmentationStart())
        {
            mFragments[channel - 1] = new Fragment(context, addressing, sdu != null ? sdu : new CorrectedBinaryMessage(0));
            setDirectModeColourCode(addressing);
        }
        else
        {
            processDirectMessage(sdu, context, addressing);
        }
    }

    /**
     * Indicates if the DMAC-SYNC SCH/S A/B channel usage element (bits 10-11) is channel B (EN 300 396-3 clause 9.3.1)
     */
    private static boolean isChannelB(CorrectedBinaryMessage sync)
    {
        return sync.getInt(10, 11) == 2;
    }

    /**
     * Applies the DM colour code and traffic state from a DMO message
     * @param channel DM channel: 1 for A, 2 for B
     */
    private void updateDirectModeState(DmAddressing addressing, int channel)
    {
        switch(addressing.messageType())
        {
            case DmMessageFactory.DM_SETUP, DmMessageFactory.DM_CONNECT_ACKNOWLEDGE, DmMessageFactory.DM_OCCUPIED ->
            {
                setDirectModeColourCode(addressing);
                mMessageFramer.setDirectModeTraffic(channel, true);
            }
            case DmMessageFactory.DM_RELEASE, DmMessageFactory.DM_TX_CEASED, DmMessageFactory.DM_RESERVED ->
                mMessageFramer.setDirectModeTraffic(channel, false);
            default ->
            {
            }
        }
    }

    private void setDirectModeColourCode(DmAddressing addressing)
    {
        //Security class DM-2-C encrypts the source address that is used for the colour code
        if(addressing.source() > 0 && addressing.encryptionState() != 1)
        {
            mMessageFramer.setScramblingCode(addressing.colourCode());
        }
    }

    private void processDirectMessage(CorrectedBinaryMessage sdu, TetraContext context, DmAddressing addressing)
    {
        if(addressing.messageType() < 0 || addressing.encryptionState() != 0)
        {
            return;
        }

        CorrectedBinaryMessage data = sdu != null ? sdu : new CorrectedBinaryMessage(0);
        dispatch(DmMessageFactory.create(data, context, addressing));
    }

    private void processDirectBlock(CorrectedBinaryMessage bits, TetraContext context)
    {
        MacMessage mac = TetraMessageFactory.createDirectMac(bits, context);

        if(mac == null || (mac instanceof DmacData data && data.isNullPdu()))
        {
            return;
        }

        dispatch(mac);
        int index = (context.timeslot() - 1) & 3;

        if(mac instanceof DmacData data)
        {
            DmAddressing addressing = data.getAddressing();
            updateDirectModeState(addressing, context.timeslot());

            if(data.isFragmentationStart())
            {
                CorrectedBinaryMessage sdu = data.getTmSdu();
                mFragments[index] = new Fragment(context, addressing,
                    sdu != null ? sdu : new CorrectedBinaryMessage(0));
            }
            else
            {
                processDirectMessage(data.getTmSdu(), context, addressing);
            }
        }
        else if(mac instanceof DmacFrag || mac instanceof DmacEnd)
        {
            Fragment fragment = append(index, mac);

            if(mac instanceof DmacEnd && fragment != null && fragment.mAddressing != null)
            {
                mFragments[index] = null;
                processDirectMessage(fragment.mBits, fragment.mContext, fragment.mAddressing);
            }
        }
    }
}
