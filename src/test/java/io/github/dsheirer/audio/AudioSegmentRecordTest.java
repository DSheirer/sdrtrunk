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

package io.github.dsheirer.audio;

import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.alias.id.radio.Radio;
import io.github.dsheirer.alias.id.talkgroup.Talkgroup;
import io.github.dsheirer.message.TimeslotMessage;
import io.github.dsheirer.module.decode.p25.identifier.radio.APCO25RadioIdentifier;
import io.github.dsheirer.module.decode.p25.identifier.talkgroup.APCO25Talkgroup;
import io.github.dsheirer.protocol.Protocol;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Record decision for an audio segment follows the identifiers currently resident in the segment (#2233).
 */
public class AudioSegmentRecordTest
{
    private static final int RECORDED_TALKGROUP = 300;
    private static final int OTHER_TALKGROUP = 200;
    private static final int RECORDED_RADIO = 1234567;

    private static AliasList aliasList()
    {
        AliasList aliasList = new AliasList("test");

        Alias recorded = new Alias("recorded-talkgroup");
        recorded.addAliasID(new Talkgroup(Protocol.APCO25, RECORDED_TALKGROUP));
        recorded.setRecordable(true);
        aliasList.addAlias(recorded);

        Alias other = new Alias("other-talkgroup");
        other.addAliasID(new Talkgroup(Protocol.APCO25, OTHER_TALKGROUP));
        aliasList.addAlias(other);

        Alias radio = new Alias("recorded-radio");
        radio.addAliasID(new Radio(Protocol.APCO25, RECORDED_RADIO));
        radio.setRecordable(true);
        aliasList.addAlias(radio);

        return aliasList;
    }

    @Test
    public void recordableTalkgroupIsRecorded()
    {
        AudioSegment audioSegment = new AudioSegment(aliasList(), TimeslotMessage.TIMESLOT_0);
        audioSegment.addIdentifier(APCO25Talkgroup.create(RECORDED_TALKGROUP));
        assertTrue(audioSegment.isRecordAudio());
    }

    @Test
    public void replacedRecordableTalkgroupIsNotRecorded()
    {
        AudioSegment audioSegment = new AudioSegment(aliasList(), TimeslotMessage.TIMESLOT_0);
        audioSegment.addIdentifier(APCO25Talkgroup.create(RECORDED_TALKGROUP));
        audioSegment.addIdentifier(APCO25Talkgroup.create(OTHER_TALKGROUP));
        assertFalse(audioSegment.isRecordAudio(),
                "a call on a non-recorded talkgroup must not be recorded because a previous TO was recordable");
    }

    @Test
    public void recordableSourceRadioIsRecorded()
    {
        AudioSegment audioSegment = new AudioSegment(aliasList(), TimeslotMessage.TIMESLOT_0);
        audioSegment.addIdentifier(APCO25Talkgroup.create(OTHER_TALKGROUP));
        audioSegment.addIdentifier(APCO25RadioIdentifier.createFrom(RECORDED_RADIO));
        assertTrue(audioSegment.isRecordAudio());
    }

    @Test
    public void producerRequestIsRecorded()
    {
        AudioSegment audioSegment = new AudioSegment(aliasList(), TimeslotMessage.TIMESLOT_0);
        audioSegment.addIdentifier(APCO25Talkgroup.create(OTHER_TALKGROUP));
        assertFalse(audioSegment.isRecordAudio());
        audioSegment.recordAudioProperty().set(true);
        assertTrue(audioSegment.isRecordAudio());
    }
}
