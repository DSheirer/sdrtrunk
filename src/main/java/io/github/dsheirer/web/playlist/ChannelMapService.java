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

package io.github.dsheirer.web.playlist;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelEvent;
import io.github.dsheirer.controller.channel.ChannelModel;
import io.github.dsheirer.controller.channel.map.ChannelMap;
import io.github.dsheirer.controller.channel.map.ChannelMapEvent;
import io.github.dsheirer.controller.channel.map.ChannelMapModel;
import io.github.dsheirer.controller.channel.map.ChannelRange;
import io.github.dsheirer.module.decode.mpt1327.DecodeConfigMPT1327;
import io.github.dsheirer.web.api.ApiException;
import io.github.dsheirer.web.api.ApiSupport;
import io.github.dsheirer.web.api.JsonMergePatch;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Web API edits to the channel maps of the active playlist.  A channel map turns the channel numbers of a trunked
 * system (MPT-1327) into frequencies.  It is identified by its name, which is unique in the playlist (ignoring case)
 * and which channels use to pick the map.  Every change runs on the {@link ModelThread}.
 */
public class ChannelMapService
{
    private final ChannelMapModel mChannelMapModel;
    private final ChannelModel mChannelModel;

    /**
     * Constructs an instance
     * @param channelMapModel with the channel maps
     * @param channelModel with the channels that use the maps
     */
    public ChannelMapService(ChannelMapModel channelMapModel, ChannelModel channelModel)
    {
        mChannelMapModel = channelMapModel;
        mChannelModel = channelModel;
    }

    /**
     * A channel map
     * @param name of the map
     * @param ranges of channel numbers, which must not overlap
     */
    public record ChannelMapConfig(String name, List<Range> ranges)
    {
        public static ChannelMapConfig of(ChannelMap map)
        {
            return new ChannelMapConfig(map.getName(), map.getRanges().stream()
                .map(range -> new Range(range.getFirstChannelNumber(), range.getLastChannelNumber(),
                    range.getBaseFrequency(), range.getStepSize()))
                .toList());
        }
    }

    /**
     * A range of channel numbers: channel n is on base + (n - first) * size Hz.
     * @param first channel number
     * @param last channel number, higher than first
     * @param base frequency of the first channel in Hz
     * @param size channel spacing in Hz
     */
    public record Range(Integer first, Integer last, Integer base, Integer size) {}

    /**
     * Channel maps in name order
     */
    public List<PlaylistService.Versioned<ChannelMapConfig>> list()
    {
        return ModelThread.call(() -> mChannelMapModel.getChannelMaps().stream()
            .sorted(Comparator.comparing(ChannelMap::getName, String.CASE_INSENSITIVE_ORDER))
            .map(ChannelMapService::versioned)
            .toList());
    }

    public PlaylistService.Versioned<ChannelMapConfig> get(String name)
    {
        return ModelThread.call(() -> versioned(find(name)));
    }

    /**
     * Creates a channel map.
     * @throws ApiException 409 when the name is taken
     */
    public PlaylistService.Versioned<ChannelMapConfig> create(ChannelMapConfig config)
    {
        List<ChannelRange> ranges = validate(config);

        return ModelThread.call(() -> {
            checkName(config.name().trim(), null);
            ChannelMap map = new ChannelMap(config.name().trim());
            map.setRanges(ranges);
            mChannelMapModel.addChannelMap(map);
            return versioned(map);
        });
    }

    /**
     * Replaces a channel map.  A running channel keeps the map it started with until it restarts.
     * @param updateChannels on a rename, also change the channels that use the old name
     */
    public PlaylistService.Versioned<ChannelMapConfig> update(String name, String ifMatch, ChannelMapConfig config,
                                                              boolean updateChannels)
    {
        List<ChannelRange> ranges = validate(config);

        return ModelThread.call(() -> {
            ChannelMap map = find(name);
            ApiSupport.checkVersion(ifMatch, version(map));
            return apply(map, config.name().trim(), ranges, updateChannels);
        });
    }

    /**
     * Changes only the fields in the patch (JSON merge patch of the channel map).  ranges are replaced whole.
     */
    public PlaylistService.Versioned<ChannelMapConfig> patch(String name, String ifMatch, JsonNode patch,
                                                             boolean updateChannels)
    {
        return ModelThread.call(() -> {
            ChannelMap map = find(name);
            ApiSupport.checkVersion(ifMatch, version(map));
            ChannelMapConfig config = JsonMergePatch.apply(ChannelMapConfig.of(map), patch);
            return apply(map, config.name() != null ? config.name().trim() : null, validate(config), updateChannels);
        });
    }

    private PlaylistService.Versioned<ChannelMapConfig> apply(ChannelMap map, String name, List<ChannelRange> ranges,
                                                              boolean updateChannels)
    {
        checkName(name, map);
        String previousName = map.getName();
        map.setName(name);
        map.setRanges(ranges);

        if(!previousName.equals(name))
        {
            if(updateChannels)
            {
                renameInChannels(previousName, name);
            }

            mChannelMapModel.broadcast(new ChannelMapEvent(map, previousName));
        }

        mChannelMapModel.broadcast(new ChannelMapEvent(map, ChannelMapEvent.Event.CHANGE));
        return versioned(map);
    }

    /**
     * Deletes the channel map.  Channels that use it keep the name.
     */
    public void delete(String name, String ifMatch)
    {
        ModelThread.call(() -> {
            ChannelMap map = find(name);
            ApiSupport.checkVersion(ifMatch, version(map));
            mChannelMapModel.removeChannelMap(map);
            return null;
        });
    }

    /**
     * Version (ETag) of a channel map.  The desktop channel map editor uses this to notice edits made elsewhere.
     */
    public static String version(ChannelMap map)
    {
        return PlaylistJson.version(ChannelMapConfig.of(map));
    }

    /**
     * Points the channels that use the previous map name at the new name, and saves them.
     */
    private void renameInChannels(String previousName, String name)
    {
        for(Channel channel: mChannelModel.getChannels())
        {
            if(channel.getDecodeConfiguration() instanceof DecodeConfigMPT1327 mpt &&
                previousName.equalsIgnoreCase(mpt.getChannelMapName()))
            {
                mpt.setChannelMapName(name);
                mChannelModel.receive(new ChannelEvent(channel,
                    ChannelEvent.Event.NOTIFICATION_CONFIGURATION_CHANGE));
            }
        }
    }

    /**
     * Validates the configuration.
     * @return its ranges
     * @throws ApiException 400 listing every invalid field
     */
    static List<ChannelRange> validate(ChannelMapConfig config)
    {
        List<ApiException.FieldError> errors = new ArrayList<>();

        if(config.name() == null || config.name().isBlank())
        {
            errors.add(new ApiException.FieldError("name", "is required"));
        }

        List<ChannelRange> ranges = new ArrayList<>();
        List<Range> requested = config.ranges() != null ? config.ranges() : List.of();

        for(int x = 0; x < requested.size(); x++)
        {
            Range range = requested.get(x);
            String field = "ranges[" + x + "]";

            if(range == null || range.first() == null || range.last() == null || range.base() == null ||
                range.size() == null)
            {
                errors.add(new ApiException.FieldError(field, "needs first, last, base and size"));
                //Keeps the indexes of the overlap errors in step with the request
                ranges.add(null);
                continue;
            }

            if(range.first() < 0)
            {
                errors.add(new ApiException.FieldError(field + ".first", "must be 0 or more"));
            }

            if(range.first() >= range.last())
            {
                errors.add(new ApiException.FieldError(field + ".last", "must be higher than first"));
            }

            if(range.base() <= 0)
            {
                errors.add(new ApiException.FieldError(field + ".base", "must be a frequency in Hz"));
            }

            if(range.size() <= 0)
            {
                errors.add(new ApiException.FieldError(field + ".size", "must be a channel spacing in Hz"));
            }

            ChannelRange channelRange = new ChannelRange(range.first(), range.last(), range.base(), range.size());

            for(int y = 0; y < ranges.size(); y++)
            {
                if(ranges.get(y) != null && ranges.get(y).overlaps(channelRange))
                {
                    errors.add(new ApiException.FieldError(field, "overlaps ranges[" + y + "]"));
                }
            }

            ranges.add(channelRange);
        }

        if(!errors.isEmpty())
        {
            throw ApiException.invalid(errors);
        }

        return ranges;
    }

    /**
     * @throws ApiException 409 when another channel map has the name
     */
    private void checkName(String name, ChannelMap map)
    {
        ChannelMap existing = mChannelMapModel.getChannelMap(name);

        if(existing != null && existing != map)
        {
            throw ApiException.conflict("A channel map named '" + name + "' already exists");
        }
    }

    private ChannelMap find(String name)
    {
        ChannelMap map = name != null ? mChannelMapModel.getChannelMap(name) : null;

        if(map == null)
        {
            throw ApiException.notFound("No channel map named '" + name + "'");
        }

        return map;
    }

    private static PlaylistService.Versioned<ChannelMapConfig> versioned(ChannelMap map)
    {
        return new PlaylistService.Versioned<>(ChannelMapConfig.of(map), PlaylistJson.version(
            ChannelMapConfig.of(map)));
    }
}
