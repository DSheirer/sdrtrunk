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

package io.github.dsheirer.audio.broadcast.broadcastify;

import io.github.dsheirer.audio.broadcast.AudioRecording;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.p25.identifier.radio.APCO25RadioIdentifier;
import io.github.dsheirer.module.decode.tetra.identifier.TetraRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.identifier.TetraTalkgroupIdentifier;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TETRA private calls aren't uploaded: the called radio's ID would be sent as the talkgroup
 */
public class BroadcastifyCallPrivateCallTest
{
    private static final Identifier FROM = new TetraRadioIdentifier(5_004_002, 302, 168, Role.FROM);
    private static final Identifier TO_RADIO = new TetraRadioIdentifier(5_004_001, 302, 168, Role.TO);
    private static final Identifier TO_GROUP = new TetraTalkgroupIdentifier(5_004_001, 302, 168, Role.TO);

    private static int queuedAfter(Identifier... identifiers)
    {
        BroadcastifyCallBroadcaster broadcaster =
            new BroadcastifyCallBroadcaster(new BroadcastifyCallConfiguration(), null, null, null);
        broadcaster.receive(new AudioRecording(Path.of("call.mp3"), List.of(),
            new IdentifierCollection(List.of(identifiers)), System.currentTimeMillis(), 1000));
        return broadcaster.getAudioQueueSize();
    }

    @Test
    void privateCallIsNotQueued()
    {
        assertEquals(0, queuedAfter(TO_RADIO, FROM));
    }

    @Test
    void groupCallIsQueued()
    {
        assertEquals(1, queuedAfter(TO_GROUP, FROM));
    }

    @Test
    void onlyATetraRadioAsTheCalledPartyIsAPrivateCall()
    {
        assertTrue(BroadcastifyCallBroadcaster.isTetraPrivateCall(new IdentifierCollection(List.of(TO_RADIO, FROM))));
        assertFalse(BroadcastifyCallBroadcaster.isTetraPrivateCall(new IdentifierCollection(List.of(TO_GROUP, FROM))));
        assertFalse(BroadcastifyCallBroadcaster.isTetraPrivateCall(new IdentifierCollection(List.of(FROM))));
        //Other protocols are as they were
        assertFalse(BroadcastifyCallBroadcaster.isTetraPrivateCall(
            new IdentifierCollection(List.of(APCO25RadioIdentifier.createTo(1234)))));
    }
}
