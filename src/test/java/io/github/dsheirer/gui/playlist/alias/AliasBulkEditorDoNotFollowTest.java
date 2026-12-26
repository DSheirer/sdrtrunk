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

package io.github.dsheirer.gui.playlist.alias;

import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.id.broadcast.BroadcastChannel;
import io.github.dsheirer.alias.id.priority.Priority;
import io.github.dsheirer.alias.id.talkgroup.StreamAsTalkgroup;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the Do Not Follow rules applied by the multiple alias editor.
 */
public class AliasBulkEditorDoNotFollowTest
{
    private static Alias quiet(String name)
    {
        Alias alias = new Alias(name);
        alias.setCallPriority(Priority.DO_NOT_MONITOR);
        alias.setRecordable(false);
        return alias;
    }

    private static Alias active(String name)
    {
        Alias alias = new Alias(name);
        alias.setCallPriority(3);
        alias.setRecordable(true);
        alias.addAliasID(new BroadcastChannel("Feed"));
        alias.setStreamTalkgroupAlias(new StreamAsTalkgroup(100));
        return alias;
    }

    @Test
    void countsAliasesWithListenRecordOrStream()
    {
        Alias listenOnly = quiet("listen");
        listenOnly.setCallPriority(Priority.DEFAULT_PRIORITY);
        Alias recordOnly = quiet("record");
        recordOnly.setRecordable(true);
        Alias streamOnly = quiet("stream");
        streamOnly.addAliasID(new BroadcastChannel("Feed"));

        assertEquals(3, AliasBulkEditor.countListenRecordOrStream(
            List.of(listenOnly, recordOnly, streamOnly, quiet("none"))));
        assertFalse(AliasBulkEditor.hasListenRecordOrStream(quiet("none")));
    }

    @Test
    void settingDoNotFollowTurnsOffListenRecordAndStream()
    {
        Alias a = active("a");
        Alias b = quiet("b");

        AliasBulkEditor.applyDoNotFollow(List.of(a, b), true);

        for(Alias alias : List.of(a, b))
        {
            assertTrue(alias.isDoNotFollow());
            assertEquals(Priority.DO_NOT_MONITOR, alias.getPlaybackPriority());
            assertFalse(alias.isRecordable());
            assertTrue(alias.getBroadcastChannels().isEmpty());
            assertNull(alias.getStreamTalkgroupAlias());
        }
    }

    @Test
    void settingDoNotFollowTwiceKeepsOneId()
    {
        Alias a = quiet("a");
        AliasBulkEditor.applyDoNotFollow(List.of(a), true);
        AliasBulkEditor.applyDoNotFollow(List.of(a), true);

        assertEquals(1, a.getAliasIdentifiers().stream()
            .filter(id -> id instanceof io.github.dsheirer.alias.id.follow.DoNotFollow).count());
    }

    @Test
    void clearingDoNotFollowLeavesOtherSettingsAlone()
    {
        Alias a = quiet("a");
        a.setDoNotFollow(true);

        AliasBulkEditor.applyDoNotFollow(List.of(a), false);

        assertFalse(a.isDoNotFollow());
        assertEquals(Priority.DO_NOT_MONITOR, a.getPlaybackPriority());
        assertFalse(a.isRecordable());
    }

    @Test
    void listenAndRecordAreNotTurnedOnForDoNotFollowAliases()
    {
        Alias followed = quiet("followed");
        Alias notFollowed = quiet("notFollowed");
        notFollowed.setDoNotFollow(true);

        AliasBulkEditor.applyCallPriority(List.of(followed, notFollowed), 5);
        AliasBulkEditor.applyRecordable(List.of(followed, notFollowed), true);

        assertEquals(5, followed.getPlaybackPriority());
        assertTrue(followed.isRecordable());
        assertEquals(Priority.DO_NOT_MONITOR, notFollowed.getPlaybackPriority());
        assertFalse(notFollowed.isRecordable());
    }

    @Test
    void listenAndRecordCanStillBeTurnedOffForDoNotFollowAliases()
    {
        Alias a = active("a");
        a.setDoNotFollow(true);

        AliasBulkEditor.applyCallPriority(List.of(a), Priority.DO_NOT_MONITOR);
        AliasBulkEditor.applyRecordable(List.of(a), false);

        assertEquals(Priority.DO_NOT_MONITOR, a.getPlaybackPriority());
        assertFalse(a.isRecordable());
    }
}
