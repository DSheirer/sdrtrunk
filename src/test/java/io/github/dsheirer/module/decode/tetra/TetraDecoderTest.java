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

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.tetra.coding.TetraScrambler;
import io.github.dsheirer.module.decode.tetra.message.cmce.DSetup;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmSetup;
import io.github.dsheirer.module.decode.tetra.message.mac.DmacSync;
import io.github.dsheirer.module.decode.tetra.message.mac.MacResource;
import io.github.dsheirer.module.decode.tetra.message.mac.MacSync;
import io.github.dsheirer.module.decode.tetra.message.mac.MacSysinfo;
import io.github.dsheirer.module.decode.tetra.message.mm.DAttachDetachGroupIdentity;
import io.github.dsheirer.module.decode.tetra.phy.TetraBitStreamFramer;
import io.github.dsheirer.module.decode.tetra.phy.TetraMessageFramer;
import io.github.dsheirer.module.decode.tetra.phy.TetraMode;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End to end decoder tests with a modulated test signal
 */
public class TetraDecoderTest
{
    private static final int MCC = 302;
    private static final int MNC = 168;
    private static final int COLOUR_CODE = 26;
    private static final int SCRAMBLING = TetraScrambler.extendedColourCode(MCC, MNC, COLOUR_CODE);
    private static final int GSSI = 1234;
    private static final int ISSI = 5678;
    //Access assignment: common control
    private static final int COMMON_CONTROL = 0x0249;

    private static String sync(int timeslot, int frame, int multiframe)
    {
        return new TetraBits().add(2, 4).add(COLOUR_CODE, 6).add(timeslot - 1, 2).add(frame, 5).add(multiframe, 6)
            .add(0, 2).add(0, 3).add(0, 3).add(MCC, 10).add(MNC, 14).add(2, 2).add(0, 2).add(1, 1).toString();
    }

    private static String sysinfo()
    {
        return new TetraBits().add(2, 2).add(0, 2).add(466, 12).add(4, 4).add(3, 2).add(0, 3).add(0, 1).add(0, 2)
            .add(5, 3).add(4, 4).add(5, 4).add(4, 4).add(0, 1).add(77, 16).add(2, 2).add(0, 20).add(26, 14)
            .add(0xFFFF, 16).add(0xD75, 12).toString();
    }

    /**
     * MAC-RESOURCE with LLC BL-UDATA carrying a CMCE D-SETUP for a group speech call
     */
    private static String setup()
    {
        TetraBits setup = new TetraBits().add(2, 4) //BL-UDATA
            .add(2, 3) //CMCE
            .add(7, 5).add(99, 14).add(3, 4).add(0, 1).add(0, 1).add(0x04, 8).add(1, 2).add(0, 1).add(0, 4)
            //O-bit, no notification, no temporary address, calling party SSI, M-bit
            .add(1, 1).add(0, 1).add(0, 1).add(1, 1).add(1, 2).add(ISSI, 24).add(0, 1);
        return TetraBits.macResource(GSSI, setup.toString(), 268);
    }

    /**
     * MAC-RESOURCE with a MM D-ATTACH/DETACH GROUP IDENTITY attaching one group
     */
    private static String attach()
    {
        TetraBits attach = new TetraBits().add(2, 4).add(1, 3).add(10, 4).add(0, 1).add(0, 1).add(0, 1)
            .add(1, 1) //O-bit
            .add(1, 1).add(7, 4).add(38, 11).add(1, 6) //M-bit, group identity downlink, length, one element
            .add(0, 1).add(1, 2).add(4, 3).add(0, 2).add(GSSI, 24) //attach, lifetime, class of usage, GSSI
            .add(0, 1);
        return TetraBits.macResource(ISSI, attach.toString(), 268);
    }

    private static List<IMessage> decode(DecodeConfigTetra config, List<ComplexSamples> samples)
    {
        List<IMessage> messages = new ArrayList<>();
        TetraDecoder decoder = new TetraDecoder(config);
        decoder.setSampleRate(50_000);
        decoder.setMessageListener(messages::add);
        decoder.start();
        samples.forEach(decoder::receive);
        return messages;
    }

    private static TetraModulator trunkedSignal(int frames)
    {
        TetraModulator modulator = new TetraModulator();

        for(int frame = 1; frame <= frames; frame++)
        {
            modulator.synchronizationBurst(sync(1, frame, 1), sysinfo(), COMMON_CONTROL, SCRAMBLING);
            modulator.normalBurst(setup(), COMMON_CONTROL, SCRAMBLING);
            modulator.normalBurst(attach(), COMMON_CONTROL, SCRAMBLING);
            modulator.normalBurst(sysinfo(), sysinfo(), COMMON_CONTROL, SCRAMBLING);
        }

        return modulator;
    }

    private static long count(List<IMessage> messages, Class<?> type)
    {
        return messages.stream().filter(type::isInstance).filter(IMessage::isValid).count();
    }

    @Test
    void trunkedDownlink()
    {
        List<IMessage> messages = decode(new DecodeConfigTetra(), trunkedSignal(12).modulate(1200, 100, 1));
        assertTrue(count(messages, MacSync.class) >= 11, "SYNC " + count(messages, MacSync.class));
        assertTrue(count(messages, MacSysinfo.class) >= 33);
        assertTrue(count(messages, MacResource.class) >= 22);
        assertTrue(count(messages, DSetup.class) >= 11);
        assertTrue(count(messages, DAttachDetachGroupIdentity.class) >= 11);

        DSetup setup = (DSetup)messages.stream().filter(m -> m instanceof DSetup).findFirst().orElseThrow();
        assertEquals(99, setup.getCallIdentifier());
        assertTrue(setup.getBasicServiceInformation().isGroupCall());
        assertEquals(ISSI, setup.getCallingPartySsi());
        assertEquals(2, setup.getTimeslot());
        assertTrue(setup.toString().contains("D-SETUP"));
        assertEquals(2, setup.getIdentifiers().size());

        DAttachDetachGroupIdentity attach = (DAttachDetachGroupIdentity)messages.stream()
            .filter(m -> m instanceof DAttachDetachGroupIdentity).findFirst().orElseThrow();
        assertEquals(1, attach.getGroupIdentities().size());
        assertEquals(GSSI, attach.getGroupIdentities().getFirst().gssi());
        assertTrue(attach.getGroupIdentities().getFirst().attach());

        MacSysinfo sysinfo = (MacSysinfo)messages.stream().filter(m -> m instanceof MacSysinfo).findFirst().orElseThrow();
        assertEquals(411_662_500L, sysinfo.getDownlinkFrequency());
        assertEquals(26, sysinfo.getMleSysinfo().getLocationArea());
    }

    @Test
    void trunkedDownlinkWithNoise()
    {
        //Es/N0 of 14 dB should decode nearly every block
        List<IMessage> messages = decode(new DecodeConfigTetra(), trunkedSignal(40).modulate(-1800, 14, 2));
        assertTrue(count(messages, DSetup.class) >= 36, "D-SETUP " + count(messages, DSetup.class));
        assertTrue(count(messages, DAttachDetachGroupIdentity.class) >= 36,
            "ATTACH " + count(messages, DAttachDetachGroupIdentity.class));
    }

    @Test
    void bitStreamRecordingDecodesTheSameMessages() throws Exception
    {
        //Record the bit stream from the decoder, then decode the recording as the message recording viewer does
        java.io.ByteArrayOutputStream recording = new java.io.ByteArrayOutputStream();
        TetraDecoder decoder = new TetraDecoder(new DecodeConfigTetra());
        decoder.setSampleRate(50_000);
        decoder.setBufferListener(buffer -> recording.write(buffer.array(), buffer.position(), buffer.remaining()));
        decoder.start();
        trunkedSignal(12).modulate(300, 100, 6).forEach(decoder::receive);

        List<IMessage> messages = new ArrayList<>();
        TetraMessageFramer framer = new TetraMessageFramer();
        TetraMessageProcessor processor = new TetraMessageProcessor(framer);
        framer.setListener(processor);
        processor.setMessageListener(messages::add);
        TetraBitStreamFramer bitStreamFramer = new TetraBitStreamFramer(framer, TetraMode.TMO);
        bitStreamFramer.receive(java.nio.ByteBuffer.wrap(recording.toByteArray()));
        bitStreamFramer.flush();

        assertTrue(count(messages, DSetup.class) >= 10, "D-SETUP " + count(messages, DSetup.class));
        assertTrue(count(messages, MacSync.class) >= 10, "SYNC " + count(messages, MacSync.class));
        //The timeslot counters must follow the recording
        assertTrue(messages.stream().filter(m -> m instanceof DSetup).allMatch(m -> m.getTimeslot() == 2));
    }

    @Test
    void noiseProducesNoMessages()
    {
        TetraModulator modulator = new TetraModulator();
        modulator.silence(1400);
        List<ComplexSamples> samples = modulator.modulate(0, 100, 3);
        java.util.Random random = new java.util.Random(4);

        for(ComplexSamples buffer: samples)
        {
            for(int x = 0; x < buffer.i().length; x++)
            {
                buffer.i()[x] = (float)random.nextGaussian();
                buffer.q()[x] = (float)random.nextGaussian();
            }
        }

        assertEquals(0, decode(new DecodeConfigTetra(), samples).size());
    }

    @Test
    void directMode()
    {
        int source = 4321;
        int mni = (MCC << 14) | MNC;
        //SCH/S: system code, DMAC-SYNC, direct, channel A, slot 1, frame
        //SCH/H: DM-SETUP for a group speech call
        String setupElements = new TetraBits().add(0, 3).add(1, 3).add(0, 1).add(0, 2).add(0, 2).add(0, 4).add(0, 4)
            .add(0, 2).add(0, 1).add(1, 1).add(0, 1).add(0, 2).toString();
        String schH = new TetraBits().add(0, 10).add(0, 1).add(0, 1).add(0, 2).add(0, 2).add(GSSI, 24).add(0, 2)
            .add(source, 24).add(mni, 24).add(8, 5).add(setupElements).pad(124);
        int colourCode = ((mni & 0x3F) << 24) | source;
        //DMAC-DATA in a full slot carrying DM-TX CEASED
        String data = new TetraBits().add(0, 2).add(0, 1).add(0, 1).add(0, 1).add(0, 1).add(0, 2).add(0, 2).add(0, 2)
            .add(GSSI, 24).add(0, 2).add(source, 24).add(mni, 24).add(15, 5).pad(268);
        TetraModulator modulator = new TetraModulator();

        for(int frame = 1; frame <= 8; frame++)
        {
            String schS = new TetraBits().add(12, 4).add(0, 2).add(0, 2).add(0, 1).add(0, 1).add(0, 2).add(0, 2)
                .add(frame, 5).add(0, 2).pad(60);
            modulator.directSynchronizationBurst(schS, schH);
            modulator.silence(3);
            modulator.directNormalBurst(data, colourCode);
            modulator.silence(3);
        }

        DecodeConfigTetra config = new DecodeConfigTetra();
        config.setMode(TetraMode.DMO);
        List<IMessage> messages = decode(config, modulator.modulate(500, 30, 5));
        assertTrue(count(messages, DmacSync.class) >= 7, "SYNC " + count(messages, DmacSync.class));
        assertTrue(count(messages, DmSetup.class) >= 7);
        long ceased = messages.stream().filter(m -> m.toString().contains("DM-TX CEASED")).count();
        assertTrue(ceased >= 7, "DNB " + ceased);

        DmSetup setup = (DmSetup)messages.stream().filter(m -> m instanceof DmSetup).findFirst().orElseThrow();
        assertTrue(setup.isGroupCall());
        assertEquals(source, setup.getAddressing().source());
        assertEquals(GSSI, setup.getAddressing().destination());
        assertEquals(MCC, setup.getAddressing().mcc());
    }
}
