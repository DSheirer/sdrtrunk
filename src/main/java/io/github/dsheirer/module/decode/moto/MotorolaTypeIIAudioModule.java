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

package io.github.dsheirer.module.decode.moto;

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.audio.AbstractAudioFilter;
import io.github.dsheirer.audio.AudioModule;
import java.util.List;

/**
 * Audio module for a Motorola Type II analog traffic channel.  Tells the background noise reducer, when there is one,
 * that a transmission ended, so that it learns the background from the ending of the transmission.
 */
public class MotorolaTypeIIAudioModule extends AudioModule
{
    private static final long MAXIMUM_AUDIO_SEGMENT_LENGTH_MILLISECONDS = 60000;
    private final BackgroundNoiseReducer mNoiseReducer;
    private boolean mAddingAudio;

    /**
     * Constructs an instance
     * @param aliasList for aliasing identifiers
     * @param audioFilters to apply to the audio, in order
     * @param noiseReducer that is one of the audio filters, or null
     */
    public MotorolaTypeIIAudioModule(AliasList aliasList, List<AbstractAudioFilter> audioFilters,
                                     BackgroundNoiseReducer noiseReducer)
    {
        super(aliasList, 0, MAXIMUM_AUDIO_SEGMENT_LENGTH_MILLISECONDS, audioFilters);
        mNoiseReducer = noiseReducer;
    }

    @Override
    public void addAudio(float[] audioBuffer)
    {
        mAddingAudio = true;

        try
        {
            super.addAudio(audioBuffer);
        }
        finally
        {
            mAddingAudio = false;
        }
    }

    /**
     * The audio segment is closed when the squelch closes and when the channel stops, which end a transmission.  It
     * is also closed while audio is added, when the segment reaches its maximum length, which does not.
     */
    @Override
    protected void closeAudioSegment()
    {
        super.closeAudioSegment();

        if(mNoiseReducer != null && !mAddingAudio)
        {
            mNoiseReducer.transmissionEnded();
        }
    }
}
