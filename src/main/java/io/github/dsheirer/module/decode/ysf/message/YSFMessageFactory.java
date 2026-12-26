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

package io.github.dsheirer.module.decode.ysf.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.ysf.coding.YSFChannelCoding;
import io.github.dsheirer.module.decode.ysf.message.callsign.CallsignData1;
import io.github.dsheirer.module.decode.ysf.message.callsign.CallsignData2;
import io.github.dsheirer.module.decode.ysf.message.callsign.CallsignData3;
import io.github.dsheirer.module.decode.ysf.message.callsign.Destination;
import io.github.dsheirer.module.decode.ysf.message.callsign.Downlink;
import io.github.dsheirer.module.decode.ysf.message.callsign.Remarks12;
import io.github.dsheirer.module.decode.ysf.message.callsign.Remarks34;
import io.github.dsheirer.module.decode.ysf.message.callsign.Source;
import io.github.dsheirer.module.decode.ysf.message.callsign.Uplink;
import io.github.dsheirer.module.decode.ysf.message.data.DataUnit;
import io.github.dsheirer.module.decode.ysf.message.voice.VoiceFullRate;
import io.github.dsheirer.module.decode.ysf.message.voice.VoiceVDMode1;
import io.github.dsheirer.module.decode.ysf.message.voice.VoiceVDMode2;
import java.util.ArrayList;
import java.util.List;

/**
 * Creates the YSF messages carried by a frame.  Decodes the frame information channel (FICH) and uses it to identify
 * the frame structure, then channel decodes each data channel (DCH) unit and the voice channel, and creates the
 * message parser class for each message type.
 *
 * When the FICH fails error correction during a transmission, the FICH is predicted from the previous frame's FICH
 * (the frame number advances through the rolling frame sequence), so that a single corrupted FICH doesn't lose the
 * frame's voice.
 */
public class YSFMessageFactory
{
    private static final int VD1_VOICE_OFFSET = YSFChannelCoding.FICH_LENGTH + 72;
    private static final int FULL_RATE_VOICE_OFFSET = YSFChannelCoding.FICH_LENGTH;
    //Voice full rate sub header: [360 DCH (CSD3)][144 VCH3][144 VCH4][72 reserved].  Verified against a real FTM-400D
    //recording, where the final 72 bits are zero and the IMBE frames at this offset correct with few errors.
    private static final int FULL_RATE_SUB_HEADER_VOICE_OFFSET = YSFChannelCoding.FICH_LENGTH +
        YSFChannelCoding.DCH_LONG_CODED_LENGTH;
    private static final int FULL_RATE_FRAME_LENGTH = 144;

    private FrameInformation mPredicted;

    /**
     * Constructs an instance
     */
    public YSFMessageFactory()
    {
    }

    /**
     * Resets the FICH prediction, ie following a sync loss.
     */
    public void reset()
    {
        mPredicted = null;
    }

    /**
     * Decodes the frame and creates the messages that it carries.
     * @param payload 920 frame bits that follow the frame sync
     * @param softBits optional soft bits in parallel with the payload, positive values favor a 1 bit
     * @param timestamp of the frame
     * @return messages carried by the frame
     */
    public List<YSFMessage> create(CorrectedBinaryMessage payload, float[] softBits, long timestamp)
    {
        YSFChannelCoding.Decoded decoded = YSFChannelCoding.decodeFICH(payload, softBits);
        FrameInformation fich;

        if(decoded.valid())
        {
            fich = new FrameInformation(decoded.message(), true, false);
        }
        else if(mPredicted != null)
        {
            fich = mPredicted;
        }
        else
        {
            mPredicted = null;
            return List.of(new UnknownFrame(payload, new FrameInformation(decoded.message(), false, false),
                timestamp));
        }

        //A predicted FICH is used for one frame only, a second consecutive FICH failure stops the prediction
        mPredicted = fich.isPredicted() ? null : fich.predictNext();

        List<YSFMessage> messages = new ArrayList<>();

        switch(fich.getFrameIndicator())
        {
            case HEADER, TERMINATOR ->
            {
                messages.add(createCallsignData(0, payload, softBits, YSFChannelCoding.dualUnitPositions(0), fich,
                    timestamp));
                messages.add(createCallsignData(1, payload, softBits, YSFChannelCoding.dualUnitPositions(1), fich,
                    timestamp));
            }
            case COMMUNICATION -> createCommunication(payload, softBits, fich, timestamp, messages);
            default -> messages.add(new UnknownFrame(payload, fich, timestamp));
        }

        return messages;
    }

    /**
     * Creates the messages for a communication (CC) frame.
     */
    private void createCommunication(CorrectedBinaryMessage payload, float[] softBits, FrameInformation fich,
                                     long timestamp, List<YSFMessage> messages)
    {
        int frameNumber = fich.getFrameNumber();

        switch(fich.getDataType())
        {
            case VD_MODE_1 ->
            {
                YSFChannelCoding.Decoded unit = YSFChannelCoding.decodeDCH(payload, softBits,
                    YSFChannelCoding.vd1UnitPositions());

                messages.add(frameNumber <= 2 ? createCallsignData(frameNumber, unit, fich, timestamp) :
                    new DataUnit(unit.message(), fich, timestamp, unit.valid(), 0));
                messages.add(new VoiceVDMode1(YSFChannelCoding.extractFrames(payload, VD1_VOICE_OFFSET, 72,
                    YSFChannelCoding.SUBFRAME_LENGTH, 5), fich, timestamp, fich.isValid()));
            }
            case VD_MODE_2 ->
            {
                YSFChannelCoding.Decoded unit = YSFChannelCoding.decodeDCH(payload, softBits,
                    YSFChannelCoding.vd2UnitPositions());
                CorrectedBinaryMessage message = unit.message();
                boolean valid = unit.valid();

                messages.add(switch(frameNumber)
                {
                    case 0 -> new Destination(message, fich, timestamp, valid);
                    case 1 -> new Source(message, fich, timestamp, valid);
                    case 2 -> new Downlink(message, fich, timestamp, valid);
                    case 3 -> new Uplink(message, fich, timestamp, valid);
                    case 4 -> new Remarks12(message, fich, timestamp, valid);
                    case 5 -> new Remarks34(message, fich, timestamp, valid);
                    default -> new DataUnit(message, fich, timestamp, valid, 0);
                });

                YSFChannelCoding.Decoded voice = YSFChannelCoding.decodeVD2Voice(payload, softBits);
                messages.add(new VoiceVDMode2(voice.message(), fich, timestamp, fich.isValid()));
            }
            case DATA_FULL_RATE ->
            {
                for(int unitIndex = 0; unitIndex < 2; unitIndex++)
                {
                    YSFChannelCoding.Decoded unit = YSFChannelCoding.decodeDCH(payload, softBits,
                        YSFChannelCoding.dualUnitPositions(unitIndex));
                    int sequence = frameNumber * 2 + unitIndex;

                    messages.add(sequence <= 2 ? createCallsignData(sequence, unit, fich, timestamp) :
                        new DataUnit(unit.message(), fich, timestamp, unit.valid(), unitIndex));
                }
            }
            case VOICE_FULL_RATE ->
            {
                if(fich.isVoiceFullRateSubHeader())
                {
                    YSFChannelCoding.Decoded unit = YSFChannelCoding.decodeDCH(payload, softBits,
                        YSFChannelCoding.voiceFullRateUnitPositions());
                    messages.add(new CallsignData3(unit.message(), fich, timestamp, unit.valid()));
                    messages.add(new VoiceFullRate(YSFChannelCoding.extractFrames(payload,
                        FULL_RATE_SUB_HEADER_VOICE_OFFSET, FULL_RATE_FRAME_LENGTH, FULL_RATE_FRAME_LENGTH, 2), fich,
                        timestamp, fich.isValid()));
                }
                else
                {
                    messages.add(new VoiceFullRate(YSFChannelCoding.extractFrames(payload, FULL_RATE_VOICE_OFFSET,
                        FULL_RATE_FRAME_LENGTH, FULL_RATE_FRAME_LENGTH, 5), fich, timestamp, fich.isValid()));
                }
            }
        }
    }

    /**
     * Decodes the data channel unit and creates callsign data 1, 2 or 3.
     */
    private static YSFMessage createCallsignData(int index, CorrectedBinaryMessage payload, float[] softBits,
                                                 int[] positions, FrameInformation fich, long timestamp)
    {
        return createCallsignData(index, YSFChannelCoding.decodeDCH(payload, softBits, positions), fich, timestamp);
    }

    /**
     * Creates callsign data 1, 2 or 3 from the decoded data channel unit.
     */
    private static YSFMessage createCallsignData(int index, YSFChannelCoding.Decoded unit, FrameInformation fich,
                                                 long timestamp)
    {
        return switch(index)
        {
            case 0 -> new CallsignData1(unit.message(), fich, timestamp, unit.valid());
            case 1 -> new CallsignData2(unit.message(), fich, timestamp, unit.valid());
            default -> new CallsignData3(unit.message(), fich, timestamp, unit.valid());
        };
    }
}
