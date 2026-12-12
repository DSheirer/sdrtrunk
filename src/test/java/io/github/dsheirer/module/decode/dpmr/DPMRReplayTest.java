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

package io.github.dsheirer.module.decode.dpmr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.audio.codec.mbe.MBECallSequence;
import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.dpmr.audio.DPMRCallSequenceRecorder;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessage;
import io.github.dsheirer.module.decode.dpmr.message.data.NMEALocation;
import io.github.dsheirer.module.decode.dpmr.message.data.ShortData;
import io.github.dsheirer.module.decode.dpmr.message.data.SlowData;
import io.github.dsheirer.module.decode.dpmr.message.header.CommunicationsStartHeader;
import io.github.dsheirer.module.decode.dpmr.message.payload.ControlChannel;
import io.github.dsheirer.module.decode.dpmr.message.payload.EndFrame;
import io.github.dsheirer.module.decode.dpmr.message.payload.VoicePayload;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.source.wave.ComplexWaveSource;
import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * Replays dPMR transmissions through the receive chain: synthetic transmissions (from the test encoder) as hard
 * dibits through the framer's hard sync detection, as the message recording viewer does for .bits recordings, and a
 * recording of a dPMR transmission (when available) through the full decoder.
 */
public class DPMRReplayTest
{
    private static final int CALLED = 0x57FFFF;
    private static final int CALLING = 0x1B91FD;
    private static final int CHANNEL_CODE = 2;
    //AMBE+2 vocoder frame received in the recording
    private static final String VOICE_FRAME = "877A4EE91BB605641D";
    private static final String RECORDING =
        "/run/media/denny/T9/Recordings/dPMR/SDRSharp_20160101_231640Z_12kHz_IQ.wav";

    /**
     * Header message information for a voice call with slow data.
     */
    private static BinaryMessage header(int miType, int miDetail)
    {
        BinaryMessage mi = new BinaryMessage(72);
        mi.load(4, 24, CALLED);
        mi.load(28, 24, CALLING);
        mi.load(52, 3, 1);              //Voice + slow data
        mi.load(57, 2, 1);              //Peer to peer
        mi.load(61, 3, miType);
        mi.load(64, 8, miDetail);
        return mi;
    }

    /**
     * Control channels of a superframe with two slow data bytes each.
     */
    private static BinaryMessage[] controlChannels(String text, int offset)
    {
        int[] fragments = {CALLED >> 12, CALLED & 0xFFF, CALLING >> 12, CALLING & 0xFFF};
        BinaryMessage[] cch = new BinaryMessage[4];

        for(int frame = 0; frame < 4; frame++)
        {
            cch[frame] = new BinaryMessage(41);
            cch[frame].load(0, 2, frame);
            cch[frame].load(2, 12, fragments[frame]);
            cch[frame].load(14, 3, 1);
            cch[frame].load(19, 2, 1);
            int index = offset + frame * 2;
            cch[frame].load(24, 8, text.charAt(index));
            cch[frame].load(33, 8, text.charAt(index + 1));

            if(index + 2 >= text.length())
            {
                cch[frame].set(32);
            }
        }

        return cch;
    }

    /**
     * Builds a voice transmission: two powersave headers, the header, two superframes and the end frame.
     */
    private static List<Dibit> transmission()
    {
        BinaryMessage voice = DPMRTestEncoder.fromHex(VOICE_FRAME);
        String text = "dPMR SLOW DATA..";
        BinaryMessage end = new BinaryMessage(17);
        end.load(4, 4, 1);

        return new DPMRTestEncoder().idle(100)
            .preamble().header(header(7, 2), CHANNEL_CODE)
            .preamble().header(header(7, 1), CHANNEL_CODE)
            .preamble().header(header(0, 0), CHANNEL_CODE)
            .superframe(controlChannels(text, 0), voice, CHANNEL_CODE)
            .superframe(controlChannels(text, 8), voice, CHANNEL_CODE)
            .end(end)
            .idle(500)
            .getDibits();
    }

    /**
     * NMEA appended data #1: 51 30.1234 N, 000 07.6543 W
     */
    private static BinaryMessage nmeaPosition(boolean fixValid)
    {
        BinaryMessage appended = new BinaryMessage(72);
        appended.load(0, 4, 15);
        appended.load(5, 3, 5);         //NMEA
        appended.set(9);                //North
        appended.load(11, 7, 51);
        appended.load(18, 14, 1234);
        appended.load(32, 8, 0);
        appended.load(40, 14, 6543);
        appended.load(54, 6, 7);
        appended.load(60, 6, 30);

        if(fixValid)
        {
            appended.set(71);
        }

        return appended;
    }

    /**
     * NMEA appended data #2: 13:45:30 UTC, 25 knots, course 270
     */
    private static BinaryMessage nmeaTimeSpeedCourse()
    {
        BinaryMessage appended = new BinaryMessage(72);
        appended.load(0, 4, 15);
        appended.load(5, 3, 5);
        appended.load(8, 5, 13);
        appended.load(13, 6, 45);
        appended.load(19, 6, 30);
        appended.load(25, 7, 25);
        appended.load(32, 9, 270);
        return appended;
    }

    /**
     * Location transmission: UDT header (NMEA format, two appended data frames) and the two NMEA frames.
     */
    private static DPMRTestEncoder location(DPMRTestEncoder encoder, boolean fixValid)
    {
        BinaryMessage header = new BinaryMessage(72);
        header.load(0, 4, 14);          //UDT header
        header.load(4, 24, CALLED);
        header.load(28, 24, CALLING);
        header.load(52, 3, 5);          //NMEA
        header.load(57, 2, 1);          //Peer to peer
        header.load(64, 2, 1);          //Two appended data frames
        header.load(66, 6, 2);
        return encoder.preamble().header(header, CHANNEL_CODE)
            .appended(nmeaPosition(fixValid), CHANNEL_CODE)
            .appended(nmeaTimeSpeedCourse(), CHANNEL_CODE)
            .idle(300);
    }

    private static List<IMessage> decode(List<Dibit> dibits)
    {
        List<IMessage> messages = new ArrayList<>();
        DPMRMessageProcessor processor = new DPMRMessageProcessor();
        processor.setMessageListener(messages::add);
        DPMRMessageFramer framer = new DPMRMessageFramer(processor);
        framer.setTimestamp(1_000_000L);

        for(Dibit dibit : dibits)
        {
            framer.processWithHardSyncDetection(dibit);
        }

        return messages;
    }

    private static long count(List<IMessage> messages, Class<?> type)
    {
        return messages.stream().filter(type::isInstance).filter(m -> ((DPMRMessage)m).isValid()).count();
    }

    @Test
    void hardSyncReplayDecodesTransmission()
    {
        List<IMessage> messages = decode(transmission());
        assertEquals(3, count(messages, CommunicationsStartHeader.class), "headers");
        assertEquals(8, count(messages, ControlChannel.class), "control channels");
        assertEquals(8, count(messages, VoicePayload.class), "voice payloads");
        assertEquals(1, count(messages, EndFrame.class), "end frame");
        assertTrue(messages.stream().filter(m -> m instanceof DPMRMessage).allMatch(m -> ((DPMRMessage)m).isValid()),
            "every frame valid");

        List<Integer> frameNumbers = messages.stream().filter(ControlChannel.class::isInstance)
            .map(m -> ((ControlChannel)m).getFrameNumber()).toList();
        assertEquals(List.of(0, 1, 2, 3, 0, 1, 2, 3), frameNumbers);

        SlowData slowData = messages.stream().filter(SlowData.class::isInstance).map(SlowData.class::cast)
            .findFirst().orElseThrow();
        assertEquals("dPMR SLOW DATA..", slowData.getText());
    }

    @Test
    void lateEntryWithoutHeader()
    {
        //Drop the dibits before the first superframe sync: the receiver joins the call at the superframe
        List<Dibit> dibits = transmission();
        int superframeStart = 100 + 3 * (36 + 24 + 132);
        List<IMessage> messages = decode(new ArrayList<>(dibits.subList(superframeStart - 50, dibits.size())));
        assertEquals(0, count(messages, CommunicationsStartHeader.class), "headers");
        assertEquals(8, count(messages, ControlChannel.class), "control channels");
        assertEquals(8, count(messages, VoicePayload.class), "voice payloads");
    }

    @Test
    void callSequenceRecorderCapturesTransmission()
    {
        List<MBECallSequence> written = new ArrayList<>();
        DPMRCallSequenceRecorder recorder = new DPMRCallSequenceRecorder(new Settings(), 446_006_250, "SYSTEM", "SITE")
        {
            @Override
            protected void writeCallSequence(MBECallSequence sequence)
            {
                written.add(sequence);
            }
        };

        for(IMessage message : decode(transmission()))
        {
            recorder.receive(message);
        }

        recorder.stop();
        assertEquals(1, written.size(), "one call sequence for the transmission, written at the end frame");
        MBECallSequence sequence = written.getFirst();
        assertEquals("DPMR", sequence.getProtocol());
        assertEquals(String.valueOf(CALLING), sequence.getFromIdentifier());
        assertEquals(String.valueOf(CALLED), sequence.getToIdentifier());
        assertEquals(32, sequence.getVoiceFrames().size(), "4 vocoder frames x 8 payload frames");
    }

    @Test
    void decoderStateProducesCallEvent()
    {
        DPMRDecoderState state = new DPMRDecoderState();
        List<IDecodeEvent> events = new ArrayList<>();
        state.addDecodeEventListener(events::add);
        state.start();

        for(IMessage message : decode(transmission()))
        {
            state.receive(message);
        }

        IDecodeEvent call = events.stream().filter(e -> e.getEventType() == DecodeEventType.CALL_GROUP)
            .reduce((first, second) -> second).orElseThrow();
        assertEquals(CALLED, call.getIdentifierCollection().getToIdentifier().getValue());
        assertEquals(CALLING, call.getIdentifierCollection().getFromIdentifier().getValue());
        assertTrue(call.getDuration() > 0, "call ended with a duration");
        assertTrue(events.stream().anyMatch(e -> e.getEventType() == DecodeEventType.SDM), "slow data event");
    }

    @Test
    void locationPlottedOnMap()
    {
        //The same position twice (repeat suppressed), then a position without a fix (not plotted)
        DPMRTestEncoder encoder = new DPMRTestEncoder().idle(100);
        location(encoder, true);
        location(encoder, true);
        location(encoder, false);
        List<IMessage> messages = decode(encoder.getDibits());

        List<NMEALocation> locations = messages.stream().filter(NMEALocation.class::isInstance)
            .map(NMEALocation.class::cast).toList();
        assertEquals(3, locations.size(), "locations");
        NMEALocation location = locations.getFirst();
        assertTrue(location.isPositionValid());
        assertEquals(51 + 30.1234 / 60, location.getLatitude(), 1e-9);
        assertEquals(-(7.6543 / 60), location.getLongitude(), 1e-9);
        assertEquals("13:45:30", location.getTime());
        assertEquals(25, location.getSpeedKnots());
        assertEquals(270, location.getCourse());
        assertTrue(messages.stream().noneMatch(ShortData.class::isInstance), "no short data for the NMEA format");

        DPMRDecoderState state = new DPMRDecoderState();
        List<IDecodeEvent> events = new ArrayList<>();
        state.addDecodeEventListener(events::add);
        state.start();
        messages.forEach(state::receive);

        List<PlottableDecodeEvent> plotted = events.stream().filter(PlottableDecodeEvent.class::isInstance)
            .map(PlottableDecodeEvent.class::cast).toList();
        assertEquals(1, plotted.size(), "plotted once (repeat suppressed, no fix not plotted)");
        PlottableDecodeEvent event = plotted.getFirst();
        assertEquals(DecodeEventType.GPS, event.getEventType());
        assertTrue(event.isValidLocation());
        assertEquals(location.getLatitude(), event.getLocation().getLatitude(), 1e-9);
        assertEquals(location.getLongitude(), event.getLocation().getLongitude(), 1e-9);
        assertEquals(270, event.getHeading(), 1e-9);
        assertEquals(25 * 1.852, event.getSpeed(), 1e-9);
        assertEquals(CALLING, event.getIdentifierCollection().getFromIdentifier().getValue(), "radio on the map");
        assertEquals(2, events.stream().filter(e -> e.getEventType() == DecodeEventType.GPS).count(),
            "plotted event + no fix event");
    }

    @Test
    void recordingDecodes() throws Exception
    {
        File file = new File(RECORDING);
        Assumptions.assumeTrue(file.exists(), "dPMR recording not available");

        List<IMessage> messages = new ArrayList<>();
        DPMRDecoder decoder = new DPMRDecoder(new DecodeConfigDPMR());
        decoder.setInverted(true);
        decoder.setMessageListener(messages::add);
        decoder.start();

        try(ComplexWaveSource source = new ComplexWaveSource(file, false))
        {
            source.setListener(buffer -> {
                Iterator<ComplexSamples> it = buffer.iterator();

                while(it.hasNext())
                {
                    decoder.receive(it.next());
                }
            });
            source.start();
            decoder.setSampleRate(source.getSampleRate());

            while(true)
            {
                source.next(2048, true);
            }
        }
        catch(java.io.IOException endOfFile)
        {
            //End of recording
        }

        assertTrue(count(messages, CommunicationsStartHeader.class) >= 9, "powersave and call headers");
        assertEquals(360, count(messages, ControlChannel.class), "control channels");
        assertEquals(360, count(messages, VoicePayload.class), "voice payloads");
        assertEquals(1, count(messages, EndFrame.class), "end frame");
        long correctedVocoderFrames = messages.stream().filter(VoicePayload.class::isInstance)
            .flatMap(m -> ((VoicePayload)m).getCorrectedAudioFrames().stream())
            .filter(frame -> frame.getErrorCountTotal() > 0).count();
        assertEquals(0, correctedVocoderFrames, "vocoder frames with errors");
    }
}
