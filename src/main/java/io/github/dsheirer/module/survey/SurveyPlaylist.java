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
import io.github.dsheirer.module.analyze.DgpsCandidate;
import io.github.dsheirer.module.analyze.Fsk4BurstCandidate;
import io.github.dsheirer.module.analyze.HvdSmrCandidate;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.text.DecimalFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Playlist channels for a survey's results: a channel for each identified signal that has a decoder.  Traffic and
 * data channels are left out, because the control channels follow them in the playlist.
 */
public final class SurveyPlaylist
{
    private static final DecimalFormat MHZ = new DecimalFormat("0.00000");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        .withZone(ZoneId.systemDefault());
    /**
     * Data protocols that are channels on their own, not data channels of a trunked system
     */
    private static final Set<String> STANDALONE_DATA_PROTOCOLS = Set.of(DgpsCandidate.NAME,
        Fsk4BurstCandidate.NAME, HvdSmrCandidate.NAME);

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
        return entry.getStatus() == SurveyEntry.Status.IDENTIFIED && !isFollowedChannel(entry) &&
            SurveyVoice.getDecodeConfiguration(entry) != null;
    }

    /**
     * Indicates if the entry is a channel of a trunked system that its control channel follows: a traffic, data or
     * enhanced data revert channel
     */
    public static boolean isFollowedChannel(SurveyEntry entry)
    {
        String type = entry.getChannelType();

        if("Data".equals(type))
        {
            return !STANDALONE_DATA_PROTOCOLS.contains(entry.getProtocol());
        }

        return "Traffic".equals(type) || CandidateFactory.ENHANCED_DATA_REVERT.equals(type);
    }

    /**
     * Indicates if the survey couldn't tell the entry's protocol: it wasn't analyzed yet, or no analysis recognized it
     * or classified it as a carrier or a wideband signal
     */
    public static boolean isUnknownProtocol(SurveyEntry entry)
    {
        return entry.getProtocol() == null || SurveyFingerprint.UNKNOWN.equals(entry.getProtocol());
    }

    /**
     * Channels for a whole survey's playlist, one for each signal that can be monitored on its own:
     * <ul>
     *     <li>Control channels of trunked systems.  Their traffic and data channels are left out, since the control
     *     channel follows them.</li>
     *     <li>Standalone repeaters and other conventional channels, with their protocol's decoder.  A signal that the
     *     survey only possibly identified gets its possible protocol's decoder.</li>
     *     <li>Signals of unknown protocol, with an NBFM decoder.</li>
     * </ul>
     * Carriers, wideband signals and protocols without a decoder are left out.
     * @param results of the survey, for the system name
     * @param entries of the survey
     * @return channels, which aren't enabled, with counts of each kind
     */
    public static PlaylistChannels createPlaylistChannels(SurveyResults results, Collection<SurveyEntry> entries)
    {
        List<Channel> channels = new ArrayList<>();
        String system = getSystemName(results);
        int control = 0;
        int unknown = 0;
        int followed = 0;

        for(SurveyEntry entry: entries)
        {
            Channel channel = createPlaylistChannel(entry, system);

            if(channel != null)
            {
                channels.add(channel);

                if(isUnknownProtocol(entry))
                {
                    unknown++;
                }
                else if("Control".equals(entry.getChannelType()))
                {
                    control++;
                }
            }
            else if(isFollowedChannel(entry))
            {
                followed++;
            }
        }

        return new PlaylistChannels(channels, control, channels.size() - control - unknown, unknown, followed,
            entries.size() - channels.size() - followed);
    }

    /**
     * Channels for a whole survey's playlist
     * @param channels to add to the playlist
     * @param control count of trunked system control channels
     * @param conventional count of repeaters and other channels decoded with their protocol's decoder
     * @param unknown count of signals of unknown protocol, with an NBFM decoder
     * @param followed count of traffic and data channels left out, which their control channels follow
     * @param other count of the other signals left out: carriers, wideband signals and protocols without a decoder
     */
    public record PlaylistChannels(List<Channel> channels, int control, int conventional, int unknown, int followed,
                                   int other) {}

    /**
     * Channel for the entry in a whole survey's playlist, or null when it's left out
     * @see #createPlaylistChannels(SurveyResults, Collection)
     */
    static Channel createPlaylistChannel(SurveyEntry entry, String system)
    {
        if(isFollowedChannel(entry))
        {
            return null;
        }

        if(isUnknownProtocol(entry))
        {
            Channel channel = createChannel(entry, system, SurveyVoice.getNBFMConfiguration(entry));
            channel.setName(SurveyFingerprint.UNKNOWN + " " + MHZ.format(entry.getFrequency() / 1E6));
            return channel;
        }

        boolean possible = entry.getStatus() == SurveyEntry.Status.POSSIBLE;

        if(entry.getStatus() != SurveyEntry.Status.IDENTIFIED && !possible)
        {
            return null;
        }

        DecodeConfiguration decode = SurveyVoice.getDecodeConfiguration(entry);

        if(decode == null)
        {
            return null;
        }

        Channel channel = createChannel(entry, system, decode);

        if(possible)
        {
            channel.setName(channel.getName() + " (Possible)");
        }

        return channel;
    }

    /**
     * Channel that decodes the entry's protocol at its frequency
     * @param entry identified with a decoder
     * @param system name for the channel
     */
    public static Channel createChannel(SurveyEntry entry, String system)
    {
        return createChannel(entry, system, SurveyVoice.getDecodeConfiguration(entry));
    }

    /**
     * Channel that decodes the entry's frequency with the decoder
     * @param entry to decode
     * @param system name for the channel
     * @param decode configuration
     */
    private static Channel createChannel(SurveyEntry entry, String system, DecodeConfiguration decode)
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
        channel.setDecodeConfiguration(decode);

        if(Fsk4BurstCandidate.NAME.equals(entry.getProtocol()))
        {
            channel.getAuxDecodeConfiguration().addAuxDecoder(DecoderType.FSK4_9600);
        }
        if(SurveyFingerprint.PAGER.equals(entry.getProtocol()))
        {
            channel.getAuxDecodeConfiguration().addAuxDecoder(DecoderType.PAGER);
        }

        return channel;
    }
}
