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

package io.github.dsheirer.audio.playback;

import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.alias.id.priority.Priority;
import io.github.dsheirer.alias.id.talkgroup.Talkgroup;
import io.github.dsheirer.audio.AudioSegment;
import io.github.dsheirer.module.decode.p25.identifier.talkgroup.APCO25Talkgroup;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.settings.Settings;
import java.util.Arrays;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A call that is muted while it is playing is held and not thrown away, so that unmuting it before it ends resumes
 * the audio.
 */
public class MutedAudioSegmentTest
{
    private static final String ALIAS_LIST = "test";
    private AliasModel mAliasModel;
    private Alias mAlias;
    private AudioChannel mChannel;

    @BeforeEach
    public void setup()
    {
        mAliasModel = new AliasModel();
        mAlias = new Alias("Police");
        mAlias.setAliasListName(ALIAS_LIST);
        mAlias.addAliasID(new Talkgroup(Protocol.APCO25, 100));
        mAliasModel.addAlias(mAlias);
        mChannel = new AudioChannel(new Settings(), "TEST");
    }

    @AfterEach
    public void teardown()
    {
        mChannel.dispose();
    }

    private static float[] interval(float value)
    {
        float[] audio = new float[AudioChannel.SAMPLES_PER_INTERVAL];
        Arrays.fill(audio, value);
        return audio;
    }

    /**
     * Audio segment for the aliased talkgroup with one interval of audio for each value.
     */
    private AudioSegment segment(float... values)
    {
        AudioSegment segment = new AudioSegment(mAliasModel.getAliasList(ALIAS_LIST), 0);
        segment.incrementConsumerCount();
        segment.addIdentifier(APCO25Talkgroup.create(100));

        for(float value: values)
        {
            segment.addAudio(interval(value));
        }

        return segment;
    }

    private void mute(boolean muted)
    {
        mAlias.setCallPriority(muted ? Priority.DO_NOT_MONITOR : Priority.DEFAULT_PRIORITY);
    }

    /**
     * Pulls audio until an interval made of a single repeated value arrives, which is segment audio and not the start
     * or drop tone, and returns that value.
     */
    private Float nextSegmentValue()
    {
        for(int x = 0; x < 200; x++)
        {
            float[] audio = mChannel.getAudio();

            if(audio != null && audio.length > 0 && audio[0] != 0.0f)
            {
                boolean constant = true;

                for(float sample: audio)
                {
                    constant &= (sample == audio[0]);
                }

                if(constant)
                {
                    return audio[0];
                }
            }
        }

        return null;
    }

    @Test
    public void callMutedWhilePlayingIsHandedBackAndNotDisposed()
    {
        AudioSegment segment = segment(0.1f, 0.2f);
        mChannel.play(segment);
        assertEquals(0.1f, nextSegmentValue());

        mute(true);
        mChannel.getAudio();

        assertFalse(mChannel.hasAudioSegment(), "The muted call should have stopped playing");
        assertSame(segment, mChannel.pollMutedAudioSegment(), "A muted call in progress is handed back");
        assertTrue(segment.hasAudio(), "The held call keeps its audio");
        assertNull(mChannel.pollMutedAudioSegment());
    }

    @Test
    public void callThatEndedWhileMutedIsReleased()
    {
        AudioSegment segment = segment(0.1f, 0.2f);
        mChannel.play(segment);
        assertEquals(0.1f, nextSegmentValue());

        mute(true);
        segment.completeProperty().set(true);
        mChannel.getAudio();

        assertFalse(mChannel.hasAudioSegment());
        assertNull(mChannel.pollMutedAudioSegment(), "A completed call is not held");
        assertFalse(segment.hasAudio(), "The completed call was released");
    }

    @Test
    public void callQueuedWhileMutedIsHandedBackWithoutPlaying()
    {
        mute(true);
        AudioSegment segment = segment(0.1f, 0.2f);
        mChannel.play(segment);

        assertNull(nextSegmentValue(), "A muted call produces no audio");
        assertSame(segment, mChannel.pollMutedAudioSegment());
    }

    @Test
    public void unmutedCallResumesWithItsLatestAudio()
    {
        AudioSegment segment = segment(0.1f, 0.2f, 0.3f, 0.4f);
        mute(true);
        assertTrue(segment.isDoNotMonitor());

        mute(false);
        assertFalse(segment.isDoNotMonitor());
        AudioPlaybackManager.resumeAtLatestAudio(segment);
        assertEquals(3, segment.getPlaybackStartIndex());

        mChannel.play(segment);
        assertEquals(0.4f, nextSegmentValue(), "Playback resumes with the most recent audio, not the start of the call");

        segment.addAudio(interval(0.5f));
        assertEquals(0.5f, nextSegmentValue());
    }

    @Test
    public void callPlaysFromItsStartByDefault()
    {
        AudioSegment segment = segment(0.1f, 0.2f);
        assertEquals(0, segment.getPlaybackStartIndex());
        mChannel.play(segment);
        assertEquals(0.1f, nextSegmentValue());
        assertEquals(0.2f, nextSegmentValue());
    }

    @Test
    public void heldCallIsFinishedWhenItCompletesOrIsASuppressedDuplicate()
    {
        AudioSegment segment = segment(0.1f);
        assertFalse(AudioPlaybackManager.isMutedSegmentFinished(segment, true));

        segment.setDuplicate(true);
        assertTrue(AudioPlaybackManager.isMutedSegmentFinished(segment, true));
        assertFalse(AudioPlaybackManager.isMutedSegmentFinished(segment, false));

        segment.completeProperty().set(true);
        assertTrue(AudioPlaybackManager.isMutedSegmentFinished(segment, false));
    }
}
