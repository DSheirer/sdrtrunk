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

import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.module.analyze.CandidateFactory;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.text.DecimalFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Playlist channels for a survey's results: a channel for each identified signal that has a decoder.  Traffic and
 * data channels are left out, because the control channels follow them in the playlist.
 */
public final class SurveyPlaylist
{
    private static final DecimalFormat MHZ = new DecimalFormat("0.00000");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        .withZone(ZoneId.systemDefault());

    private SurveyPlaylist()
    {
    }

    /**
     * System name that groups a survey's channels in the playlist: "Survey" with the survey's name, or its start time
     */
    public static String getSystemName(SurveyResults results)
    {
        String name = results.getConfiguration() != null ? results.getConfiguration().getName() : null;

        if(name != null && !name.isBlank())
        {
            return "Survey " + name.trim();
        }

        return results.getStartTime() > 0 ? "Survey " + DATE.format(Instant.ofEpochMilli(results.getStartTime())) :
            "Survey";
    }

    /**
     * Channels for the entries that can be decoded
     * @param results of the survey, for the system name
     * @param entries to add
     * @return channels, which aren't enabled
     */
    public static List<Channel> createChannels(SurveyResults results, Collection<SurveyEntry> entries)
    {
        List<Channel> channels = new ArrayList<>();
        String system = getSystemName(results);

        for(SurveyEntry entry: entries)
        {
            if(isPlaylistCandidate(entry))
            {
                channels.add(createChannel(entry, system));
            }
        }

        return channels;
    }

    /**
     * Indicates if the entry gets a playlist channel: an identified signal with a decoder that isn't a traffic or data
     * channel
     */
    public static boolean isPlaylistCandidate(SurveyEntry entry)
    {
        return entry.getStatus() == SurveyEntry.Status.IDENTIFIED &&
            !"Traffic".equals(entry.getChannelType()) && !"Data".equals(entry.getChannelType()) &&
            !CandidateFactory.ENHANCED_DATA_REVERT.equals(entry.getChannelType()) &&
            SurveyVoice.getDecodeConfiguration(entry) != null;
    }

    /**
     * Channel that decodes the entry's protocol at its frequency
     * @param entry identified with a decoder
     * @param system name for the channel
     */
    public static Channel createChannel(SurveyEntry entry, String system)
    {
        Channel channel = new Channel();
        channel.setSystem(system);
        String site = entry.getDetails().get("Site");
        channel.setSite(site != null ? site : "");
        channel.setName(entry.getProtocol() + " " + MHZ.format(entry.getFrequency() / 1E6) +
            (entry.getChannelType() != null ? " " + entry.getChannelType() : ""));
        SourceConfigTuner source = new SourceConfigTuner();
        source.setFrequency(entry.getFrequency());
        channel.setSourceConfiguration(source);
        channel.setDecodeConfiguration(SurveyVoice.getDecodeConfiguration(entry));

        if(SurveyFingerprint.PAGER.equals(entry.getProtocol()))
        {
            channel.getAuxDecodeConfiguration().addAuxDecoder(DecoderType.PAGER);
        }

        return channel;
    }
}
