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
package io.github.dsheirer.module.decode.nxdn;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.nxdn.layer2.SACCHAssemblerTest;
import io.github.dsheirer.module.decode.nxdn.layer2.SACCHFragment;
import io.github.dsheirer.module.decode.nxdn.layer3.call.VoiceCall;
import io.github.dsheirer.protocol.Protocol;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Message processor SACCH superframe handling: a failed fragment or a sync loss breaks the superframe sequence.
 */
public class NXDNMessageProcessorTest
{
    private final List<IMessage> mMessages = new ArrayList<>();

    private NXDNMessageProcessor processor()
    {
        NXDNMessageProcessor processor = new NXDNMessageProcessor(new DecodeConfigNXDN());
        processor.setMessageListener(mMessages::add);
        return processor;
    }

    private List<VoiceCall> voiceCalls()
    {
        return mMessages.stream().filter(VoiceCall.class::isInstance).map(VoiceCall.class::cast).toList();
    }

    @Test
    void failedFragmentBreaksSuperframe()
    {
        NXDNMessageProcessor processor = processor();
        SACCHFragment[] a = SACCHAssemblerTest.fragments(SACCHAssemblerTest.voiceCall(1001, 2002), 0);
        SACCHFragment[] b = SACCHAssemblerTest.fragments(SACCHAssemblerTest.voiceCall(3003, 4004), 320);
        //Fragments 2 to 4 of A and fragment 1 of B fail their CRC
        a[1].setValid(false);
        a[2].setValid(false);
        a[3].setValid(false);
        b[0].setValid(false);

        processor.receive(a[0]);
        processor.receive(a[1]);
        processor.receive(a[2]);
        processor.receive(a[3]);
        processor.receive(b[0]);
        processor.receive(b[1]);
        processor.receive(b[2]);
        processor.receive(b[3]);

        assertTrue(voiceCalls().isEmpty());
        assertEquals(8, mMessages.size()); //Failed fragments are still dispatched

        //The next complete superframe assembles
        for(SACCHFragment fragment : SACCHAssemblerTest.fragments(SACCHAssemblerTest.voiceCall(5005, 6006), 640))
        {
            processor.receive(fragment);
        }

        List<VoiceCall> calls = voiceCalls();
        assertEquals(1, calls.size());
        assertEquals(5005, calls.getFirst().getSource().getValue());
        assertEquals(6006, calls.getFirst().getDestination().getValue());
        assertEquals(13, mMessages.size()); //4 more fragments and the assembled message
    }

    @Test
    void syncLossBreaksSuperframe()
    {
        NXDNMessageProcessor processor = processor();
        SACCHFragment[] a = SACCHAssemblerTest.fragments(SACCHAssemblerTest.voiceCall(1001, 2002), 0);
        SACCHFragment[] b = SACCHAssemblerTest.fragments(SACCHAssemblerTest.voiceCall(3003, 4004), 320);

        //Fragments 2 to 4 of A and fragment 1 of B are lost with the sync (a missed frame is reported as 384 bits)
        processor.receive(a[0]);
        processor.receive(new SyncLossMessage(100, 384, Protocol.NXDN));
        processor.receive(b[1]);
        processor.receive(b[2]);
        processor.receive(b[3]);

        assertTrue(voiceCalls().isEmpty());
        assertEquals(5, mMessages.size());
    }

    @Test
    void timingSlipKeepsSuperframe()
    {
        NXDNMessageProcessor processor = processor();
        SACCHFragment[] a = SACCHAssemblerTest.fragments(SACCHAssemblerTest.voiceCall(1001, 2002), 0);

        //Sync detected one symbol late: no frame lost
        processor.receive(a[0]);
        processor.receive(a[1]);
        processor.receive(new SyncLossMessage(170, 2, Protocol.NXDN));
        processor.receive(a[2]);
        processor.receive(a[3]);

        List<VoiceCall> calls = voiceCalls();
        assertEquals(1, calls.size());
        assertEquals(1001, calls.getFirst().getSource().getValue());
        assertEquals(2002, calls.getFirst().getDestination().getValue());
    }
}
