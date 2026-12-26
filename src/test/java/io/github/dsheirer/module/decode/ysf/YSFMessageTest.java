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

package io.github.dsheirer.module.decode.ysf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.ysf.message.CallMode;
import io.github.dsheirer.module.decode.ysf.message.DataType;
import io.github.dsheirer.module.decode.ysf.message.FrameIndicator;
import io.github.dsheirer.module.decode.ysf.message.FrameInformation;
import io.github.dsheirer.module.decode.ysf.message.YSFMessage;
import io.github.dsheirer.module.decode.ysf.message.YSFMessageFactory;
import io.github.dsheirer.module.decode.ysf.message.callsign.CallsignData1;
import io.github.dsheirer.module.decode.ysf.message.callsign.CallsignData2;
import io.github.dsheirer.module.decode.ysf.message.callsign.CallsignData3;
import io.github.dsheirer.module.decode.ysf.message.callsign.Destination;
import io.github.dsheirer.module.decode.ysf.message.callsign.Source;
import io.github.dsheirer.module.decode.ysf.message.data.DataUnit;
import io.github.dsheirer.module.decode.ysf.message.data.GPSPosition;
import io.github.dsheirer.module.decode.ysf.message.data.RadioData;
import io.github.dsheirer.module.decode.ysf.message.data.YaesuRadioModel;
import io.github.dsheirer.module.decode.ysf.message.voice.VoiceFullRate;
import io.github.dsheirer.module.decode.ysf.message.voice.VoiceVDMode2;
import java.util.ArrayList;
import java.util.List;
import jmbe.frame.CorrectedAMBEFrame;
import jmbe.frame.CorrectedIMBEFrame;
import org.junit.jupiter.api.Test;

/**
 * Parses frames captured from real YSF recordings.
 */
public class YSFMessageTest
{
    /**
     * Decodes the frame payload, using hard decisions only.
     */
    private static List<YSFMessage> decode(String payload)
    {
        List<YSFMessage> messages = new YSFMessageFactory().create(CorrectedBinaryMessage.loadHex(payload), null, 0);

        for(YSFMessage message : messages)
        {
            assertTrue(message.isValid(), "Invalid: " + message);
        }

        return messages;
    }

    @Test
    void repeaterHeaderWithRadioIds()
    {
        List<YSFMessage> messages = decode(YSFTestVectors.KD0WY_HEADER);
        assertEquals(2, messages.size());

        FrameInformation fich = messages.get(0).getFrameInformation();
        assertEquals(FrameIndicator.HEADER, fich.getFrameIndicator());
        assertEquals(DataType.VD_MODE_2, fich.getDataType());
        assertEquals(CallMode.RADIO_ID, fich.getCallMode());
        assertEquals(0, fich.getDigitalGroupId());
        assertEquals(7, fich.getFrameTotal());

        CallsignData1 csd1 = assertInstanceOf(CallsignData1.class, messages.get(0));
        assertTrue(csd1.hasRadioIds());
        assertEquals("KD0WY", csd1.getSourceCallsign());
        assertEquals("KD0WY", csd1.getSource().getValue());
        assertEquals("F0d2v", csd1.getSourceRadioId());
        assertNull(csd1.getDestination(), "Radio ID mode doesn't carry a destination callsign");

        CallsignData2 csd2 = assertInstanceOf(CallsignData2.class, messages.get(1));
        assertEquals("KD0WY/R", csd2.getDownlinkCallsign());
        assertEquals("KD0WY/R", csd2.getUplinkCallsign());
    }

    @Test
    void repeaterTerminator()
    {
        List<YSFMessage> messages = decode(YSFTestVectors.KD0WY_TERMINATOR);
        assertEquals(FrameIndicator.TERMINATOR, messages.get(0).getFrameInformation().getFrameIndicator());
        assertEquals("KD0WY", assertInstanceOf(CallsignData1.class, messages.get(0)).getSourceCallsign());
    }

    @Test
    void voiceDataMode2SourceAndVoice()
    {
        List<YSFMessage> messages = decode(YSFTestVectors.KD0WY_SOURCE);
        assertEquals(2, messages.size());
        assertEquals(1, messages.get(0).getFrameInformation().getFrameNumber());

        Source source = assertInstanceOf(Source.class, messages.get(0));
        assertEquals("KF0CVR", source.getSourceCallsign());

        VoiceVDMode2 voice = assertInstanceOf(VoiceVDMode2.class, messages.get(1));
        assertTrue(voice.isHalfRate());
        assertEquals(5, voice.getAudioFrames().size());

        for(CorrectedAMBEFrame frame : voice.getCorrectedAudioFrames())
        {
            assertEquals(0, frame.getErrorCountTotal());
        }
    }

    @Test
    void voiceDataMode2DestinationRadioIds()
    {
        Destination destination = assertInstanceOf(Destination.class, decode(YSFTestVectors.KD0WY_DESTINATION).get(0));
        assertTrue(destination.hasRadioIds());
        assertEquals("FB2II", destination.getSourceRadioId());
        assertTrue(YSFMessage.isAllStations(destination.getDestinationRadioId()));
        assertNull(destination.getDestination());
    }

    @Test
    void voiceFullRateHeader()
    {
        List<YSFMessage> messages = decode(YSFTestVectors.VW_HEADER);
        FrameInformation fich = messages.get(0).getFrameInformation();
        assertEquals(FrameIndicator.HEADER, fich.getFrameIndicator());
        assertEquals(DataType.VOICE_FULL_RATE, fich.getDataType());
        assertEquals(CallMode.GROUP_CQ, fich.getCallMode());

        CallsignData1 csd1 = assertInstanceOf(CallsignData1.class, messages.get(0));
        assertFalse(csd1.hasRadioIds());
        assertEquals("PY2DZA", csd1.getSourceCallsign());
        assertNull(csd1.getDestination(), "All stations (**********) isn't a destination");
    }

    @Test
    void voiceFullRateSubHeader()
    {
        List<YSFMessage> messages = decode(YSFTestVectors.VW_SUB_HEADER);
        assertEquals(2, messages.size());
        assertTrue(messages.get(0).getFrameInformation().isVoiceFullRateSubHeader());

        CallsignData3 csd3 = assertInstanceOf(CallsignData3.class, messages.get(0));
        assertEquals("F0Ckw", csd3.getSourceRadioId());

        //The sub header carries two IMBE frames after the 360-bit data channel, followed by 72 reserved bits
        VoiceFullRate voice = assertInstanceOf(VoiceFullRate.class, messages.get(1));
        assertFalse(voice.isHalfRate());
        assertEquals(2, voice.getAudioFrames().size());
        assertImbeFramesCorrect(voice, 4);
    }

    @Test
    void voiceFullRateVoiceFrame()
    {
        List<YSFMessage> messages = decode(YSFTestVectors.VW_VOICE);
        assertEquals(1, messages.size());
        VoiceFullRate voice = assertInstanceOf(VoiceFullRate.class, messages.get(0));
        assertEquals(5, voice.getAudioFrames().size());
        assertImbeFramesCorrect(voice, 4);
    }

    @Test
    void voiceFullRateTerminator()
    {
        List<YSFMessage> messages = decode(YSFTestVectors.VW_TERMINATOR);
        assertEquals(FrameIndicator.TERMINATOR, messages.get(0).getFrameInformation().getFrameIndicator());
        assertEquals("PY2DZA", assertInstanceOf(CallsignData1.class, messages.get(0)).getSourceCallsign());
    }

    /**
     * Asserts that each IMBE frame decodes with at most the maximum corrected bit errors.  A misaligned frame has
     * many more (12+) errors.
     */
    private static void assertImbeFramesCorrect(VoiceFullRate voice, int maximumErrors)
    {
        for(CorrectedIMBEFrame frame : voice.getCorrectedAudioFrames())
        {
            assertTrue(frame.getErrorCountTotal() <= maximumErrors, "IMBE frame errors: " + frame.getErrorCountTotal());
        }
    }

    @Test
    void gpsPositionAssembledFromDataUnits()
    {
        List<IMessage> processed = process(YSFTestVectors.KD0WY_DT1, YSFTestVectors.KD0WY_DT2);
        List<GPSPosition> positions = processed.stream().filter(GPSPosition.class::isInstance)
            .map(GPSPosition.class::cast).toList();
        assertEquals(1, positions.size());

        GPSPosition gps = positions.get(0);
        assertTrue(gps.isValid());
        assertTrue(gps.isPositionValid());
        assertFalse(gps.isLongFormat());
        assertEquals(41.497, gps.getLatitude(), 0.0001);
        assertEquals(-90.643167, gps.getLongitude(), 0.0001);
        assertEquals(10, gps.getHeading());
        assertEquals(1, gps.getSpeedKnots());
        assertEquals(0x32, gps.getRadioModelCode());
    }

    @Test
    void radioDataWithoutPosition()
    {
        List<IMessage> processed = process(YSFTestVectors.DN_RADIO_DATA);
        DataUnit dataUnit = processed.stream().filter(DataUnit.class::isInstance).map(DataUnit.class::cast)
            .findFirst().orElseThrow();
        assertEquals(1, dataUnit.getDataUnitNumber());

        List<RadioData> radioData = processed.stream().filter(m -> m.getClass() == RadioData.class)
            .map(RadioData.class::cast).toList();
        assertEquals(1, radioData.size());
        assertTrue(radioData.get(0).isChecksumValid());
        assertEquals(0x2261, radioData.get(0).getDataFormat());
        assertFalse(GPSPosition.isGPSPosition(radioData.get(0).getDataFormat()));
        //Radio model code (offset 4) is the FTM-400D that made the recording
        assertEquals(YaesuRadioModel.FTM_400D, YaesuRadioModel.fromValue(radioData.get(0).getData()[4] & 0xFF));
    }

    /**
     * Decodes the frames and passes the messages through the message processor (data unit assembly).
     */
    private static List<IMessage> process(String... payloads)
    {
        List<IMessage> processed = new ArrayList<>();
        YSFMessageProcessor processor = new YSFMessageProcessor();
        processor.setMessageListener(processed::add);

        for(String payload : payloads)
        {
            for(YSFMessage message : decode(payload))
            {
                processor.receive(message);
            }
        }

        return processed;
    }
}
