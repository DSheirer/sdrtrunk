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
package io.github.dsheirer.module.decode.dmr.audio;

import io.github.dsheirer.audio.codec.mbe.MBECallSequence;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.dmr.message.data.lc.full.FullLCMessage;
import io.github.dsheirer.module.decode.dmr.message.data.lc.full.GroupVoiceChannelUser;
import io.github.dsheirer.module.decode.dmr.message.data.lc.full.hytera.HyteraGroupVoiceChannelUser;
import io.github.dsheirer.module.decode.dmr.message.data.lc.full.hytera.HyteraUnitToUnitVoiceChannelUser;
import io.github.dsheirer.module.decode.dmr.message.voice.VoiceAMessage;
import io.github.dsheirer.module.decode.dmr.sync.DMRSyncPattern;
import io.github.dsheirer.settings.Settings;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JUnit tests for the encryption state that the DMR call sequence recorder takes from the full link control.
 */
public class DMRCallSequenceRecorderTest
{
    private static final int TIMESLOT = 1;
    //Base station voice frame A burst where all three voice frames pass error detection (see AMBEFrameValidatorTest)
    private static final String VOICE_BURST = "5A3AC4B9E881526173002A6BB9E881526755FD7DF75F7173002A6BB9E881526173002A6B";

    //Full LC: PF (bit 0), reserved (bit 1), FLCO (bits 2-7), FID (bits 8-15), service options (bits 16-23) with the
    //encryption bit at bit 17.  Talkgroup/target, source and RS parity are left zero.
    private static final String STANDARD_GROUP_PF_SET_CLEAR = "800000000000000000000000";
    private static final String HYTERA_GROUP_PF_SET_CLEAR = "806800000000000000000000";
    private static final String HYTERA_GROUP_PF_CLEAR_ENCRYPTED = "006840000000000000000000";
    private static final String HYTERA_UNIT_TO_UNIT_PF_SET_CLEAR = "836800000000000000000000";
    private static final String HYTERA_UNIT_TO_UNIT_PF_CLEAR_ENCRYPTED = "036840000000000000000000";

    /**
     * Records one call made of the link control followed by a voice burst and returns the written call sequence.
     */
    private static MBECallSequence record(FullLCMessage linkControl)
    {
        List<MBECallSequence> written = new ArrayList<>();
        DMRCallSequenceRecorder recorder = new DMRCallSequenceRecorder(new Settings(), 450000000, "SYSTEM", "SITE")
        {
            @Override
            protected void writeCallSequence(MBECallSequence sequence)
            {
                written.add(sequence);
            }
        };

        recorder.receive(linkControl);
        recorder.receive(new VoiceAMessage(DMRSyncPattern.BASE_STATION_VOICE,
            CorrectedBinaryMessage.loadHex(VOICE_BURST), null, 0, TIMESLOT));
        recorder.stop();

        assertEquals(1, written.size(), "One call sequence");
        return written.get(0);
    }

    private static CorrectedBinaryMessage message(String hex)
    {
        return CorrectedBinaryMessage.loadHex(hex);
    }

    /**
     * A clear standard group voice call with the Protect Flag set is not recorded as encrypted.
     */
    @Test
    public void standardGroupVoiceProtectFlagIsNotEncryption()
    {
        GroupVoiceChannelUser lc = new GroupVoiceChannelUser(message(STANDARD_GROUP_PF_SET_CLEAR), 0, TIMESLOT);
        assertTrue(lc.isProtectFlagSet(), "PF set");
        assertFalse(lc.getServiceOptions().isEncrypted(), "Service options clear");
        assertFalse(record(lc).isEncrypted(), "Clear call with PF set is not encrypted");
    }

    /**
     * Hytera group voice encryption comes from the service options, not the Protect Flag.
     */
    @Test
    public void hyteraGroupVoiceEncryptionComesFromServiceOptions()
    {
        assertFalse(record(new HyteraGroupVoiceChannelUser(message(HYTERA_GROUP_PF_SET_CLEAR), 0, TIMESLOT))
            .isEncrypted(), "Clear call with PF set is not encrypted");
        assertTrue(record(new HyteraGroupVoiceChannelUser(message(HYTERA_GROUP_PF_CLEAR_ENCRYPTED), 0, TIMESLOT))
            .isEncrypted(), "Service options encryption bit set");
    }

    /**
     * Hytera unit-to-unit voice encryption comes from the service options, not the Protect Flag.
     */
    @Test
    public void hyteraUnitToUnitVoiceEncryptionComesFromServiceOptions()
    {
        assertFalse(record(new HyteraUnitToUnitVoiceChannelUser(message(HYTERA_UNIT_TO_UNIT_PF_SET_CLEAR), 0,
            TIMESLOT)).isEncrypted(), "Clear call with PF set is not encrypted");
        assertTrue(record(new HyteraUnitToUnitVoiceChannelUser(message(HYTERA_UNIT_TO_UNIT_PF_CLEAR_ENCRYPTED), 0,
            TIMESLOT)).isEncrypted(), "Service options encryption bit set");
    }
}
