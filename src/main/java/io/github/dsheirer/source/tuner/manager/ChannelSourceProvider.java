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

package io.github.dsheirer.source.tuner.manager;

import io.github.dsheirer.source.Source;
import io.github.dsheirer.source.SourceException;
import io.github.dsheirer.source.config.SourceConfiguration;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;

/**
 * Provides the sample sources for channels: the tuner manager for playlist channels, or a single reserved tuner for
 * a feature that has its own channels, such as a survey.
 */
public interface ChannelSourceProvider
{
    /**
     * Obtains a channel (sample stream) source.
     * @param config for the source
     * @param channelSpecification required by the decoder
     * @param threadName to apply for the channel's scheduled executor
     * @return a configured source or null if no source can be provided
     * @throws SourceException if there is an issue.
     */
    Source getSource(SourceConfiguration config, ChannelSpecification channelSpecification, String threadName)
        throws SourceException;
}
