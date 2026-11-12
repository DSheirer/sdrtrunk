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

package io.github.dsheirer.audio.broadcast.thinline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.audio.broadcast.AudioRecording;
import io.github.dsheirer.audio.broadcast.BroadcastState;
import io.github.dsheirer.identifier.IdentifierCollection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class ThinlineRadioCoreBroadcasterTest
{
    //Nothing listens on port 1, so connecting fails right away without a server
    private static final String UNREACHABLE = "http://127.0.0.1:1";

    private static ThinlineRadioCoreBroadcaster broadcaster(String host, long maximumAgeMs)
    {
        ThinlineRadioCoreConfiguration configuration = new ThinlineRadioCoreConfiguration();
        configuration.setHost(host);
        configuration.setApiKey("site-key");
        configuration.setMaximumRecordingAge(maximumAgeMs);
        return new ThinlineRadioCoreBroadcaster(configuration, null);
    }

    private static AudioRecording recording(long start) throws Exception
    {
        Path path = Files.createTempFile("core-test", ".mp3");
        path.toFile().deleteOnExit();
        return new AudioRecording(path, List.of(), new IdentifierCollection(), start, 1000);
    }

    @Test
    void invalidHostIsAConfigurationError()
    {
        for(String host: List.of("radio.example.com", "http://bad host", "https://", " "))
        {
            ThinlineRadioCoreBroadcaster broadcaster = broadcaster(host, 60_000);
            broadcaster.start();
            assertEquals(BroadcastState.CONFIGURATION_ERROR, broadcaster.getBroadcastState(), host);
            broadcaster.stop();
        }
    }

    @Test
    void invalidHostsHaveNoServerUrl()
    {
        assertNull(ThinlineRadioHealthReporter.serverUrl("http://bad host"));
        assertNull(ThinlineRadioHealthReporter.serverUrl("https://"));
    }

    @Test
    void heldRecordingsAgeOut() throws Exception
    {
        ThinlineRadioCoreBroadcaster broadcaster = broadcaster(UNREACHABLE, 60_000);
        try
        {
            broadcaster.start();
            AudioRecording old = recording(System.currentTimeMillis() - 120_000);
            AudioRecording recent = recording(System.currentTimeMillis());
            old.addBroadcaster(broadcaster, "core");
            recent.addBroadcaster(broadcaster, "core");
            broadcaster.receive(old);
            broadcaster.receive(recent);
            assertEquals(2, broadcaster.getAudioQueueSize());

            broadcaster.maintain();
            assertEquals(1, broadcaster.getAudioQueueSize());
            assertFalse(old.hasPendingReplays());
            assertTrue(recent.hasPendingReplays());
        }
        finally
        {
            broadcaster.stop();
        }
    }

    @Test
    void startWithoutARecordingIsCancelled()
    {
        long now = 1_000_000;
        assertFalse(ThinlineRadioCoreBroadcaster.startExpired(now - 5_000, 0, now, 600_000),
            "a call still on the air keeps its start");
        assertFalse(ThinlineRadioCoreBroadcaster.startExpired(now - 5_000, now - 2_000, now, 600_000),
            "a finished call's recording gets time to arrive");
        assertTrue(ThinlineRadioCoreBroadcaster.startExpired(now - 30_000, now - 15_000, now, 600_000),
            "a finished call with no recording is cancelled");
        assertTrue(ThinlineRadioCoreBroadcaster.startExpired(now - 600_000, 0, now, 600_000),
            "a call never seen to end is cancelled at the maximum recording age");
    }

    @Test
    void recordingForAStreamThatIsNotRunningIsReleased() throws Exception
    {
        ThinlineRadioCoreBroadcaster broadcaster = broadcaster("radio.example.com", 60_000);
        broadcaster.start();
        AudioRecording recording = recording(System.currentTimeMillis());
        recording.addBroadcaster(broadcaster, "core");
        broadcaster.receive(recording);
        assertEquals(0, broadcaster.getAudioQueueSize());
        assertFalse(recording.hasPendingReplays());
        broadcaster.stop();
    }

    @Test
    void stoppedStreamReleasesRecordingsItCouldNotUpload() throws Exception
    {
        ThinlineRadioCoreBroadcaster broadcaster = broadcaster(UNREACHABLE, 60_000);
        broadcaster.start();
        AudioRecording recording = recording(System.currentTimeMillis());
        recording.addBroadcaster(broadcaster, "core");
        broadcaster.receive(recording);
        broadcaster.stop();

        long deadline = System.currentTimeMillis() + 20_000;
        while(broadcaster.getAudioQueueSize() > 0 && System.currentTimeMillis() < deadline)
        {
            Thread.sleep(50);
        }
        assertEquals(0, broadcaster.getAudioQueueSize());
        assertFalse(recording.hasPendingReplays());
    }
}
