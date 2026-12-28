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

package io.github.dsheirer.module.survey;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A recording that a survey made of a signal
 * @param type of the recording
 * @param path of the file, relative to the survey folder
 * @param start time of the recording, in milliseconds since the epoch
 * @param durationMillis length of the recording
 * @param bytes size of the file
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SurveyRecording(Type type, String path, long start, long durationMillis, long bytes)
{
    /**
     * Kinds of survey recordings
     */
    public enum Type
    {
        BASEBAND("Baseband"),
        AUDIO("Audio");

        private final String mLabel;

        Type(String label)
        {
            mLabel = label;
        }

        @Override
        public String toString()
        {
            return mLabel;
        }
    }
}
