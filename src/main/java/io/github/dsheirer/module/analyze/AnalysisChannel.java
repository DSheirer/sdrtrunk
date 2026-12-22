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

package io.github.dsheirer.module.analyze;

import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.text.DecimalFormat;

/**
 * Playlist channel for a protocol that the analysis identified with certainty: the protocol's decoder, with the
 * candidate's settings, tuned to the signal's channel frequency.
 */
public final class AnalysisChannel
{
    /**
     * System name of the channels that an analysis creates, which groups them in the playlist
     */
    public static final String SYSTEM = "Signal Analysis";
    /**
     * Score at which the protocol is identified with certainty: 100% as the panel shows it
     */
    public static final double CERTAIN_SCORE = 0.995;
    private static final DecimalFormat FREQUENCY_FORMAT = new DecimalFormat("0.00000");

    private AnalysisChannel()
    {
    }

    /**
     * Indicates if the snapshot identifies a protocol with certainty that a channel can decode, at a known frequency
     */
    public static boolean isPlayable(AnalysisSnapshot snapshot)
    {
        if(snapshot == null || snapshot.channelFrequency() <= 0)
        {
            return false;
        }

        CandidateResult best = snapshot.getBestProtocol();
        return best != null && best.score() >= CERTAIN_SCORE &&
            CandidateFactory.createDecodeConfiguration(best.name()) != null;
    }

    /**
     * Creates the channel for the snapshot's identified protocol
     * @return channel, or null when the snapshot isn't playable
     */
    public static Channel create(AnalysisSnapshot snapshot)
    {
        if(!isPlayable(snapshot))
        {
            return null;
        }

        CandidateResult best = snapshot.getBestProtocol();
        DecodeConfiguration decodeConfiguration = CandidateFactory.createDecodeConfiguration(best.name());
        Channel channel = new Channel();
        channel.setSystem(SYSTEM);
        channel.setName(best.name() + " " + getFrequencyLabel(snapshot));
        SourceConfigTuner source = new SourceConfigTuner();
        source.setFrequency(snapshot.channelFrequency());
        channel.setSourceConfiguration(source);
        channel.setDecodeConfiguration(decodeConfiguration);
        if(Fsk4BurstCandidate.NAME.equals(best.name()))
        {
            channel.getAuxDecodeConfiguration().addAuxDecoder(DecoderType.FSK4_9600);
        }
        if(DataCandidate.Mode.DGPS.getLabel().equals(best.name()))
        {
            channel.getAuxDecodeConfiguration().addAuxDecoder(DecoderType.DGPS);
        }
        if(PagingCandidate.matches(best.name()))
        {
            channel.getAuxDecodeConfiguration().addAuxDecoder(DecoderType.PAGER);
        }
        return channel;
    }

    /**
     * Channel frequency in MHz, as text
     */
    public static String getFrequencyLabel(AnalysisSnapshot snapshot)
    {
        return FREQUENCY_FORMAT.format(snapshot.channelFrequency() / 1E6);
    }
}
