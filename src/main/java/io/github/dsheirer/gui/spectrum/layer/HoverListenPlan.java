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
package io.github.dsheirer.gui.spectrum.layer;

import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.dsp.detect.SignalTypeDetector.SignalType;
import io.github.dsheirer.gui.playlist.radioreference.ModeDecoderType;
import io.github.dsheirer.gui.playlist.radioreference.RadioReferenceChannelFactory;
import io.github.dsheirer.gui.playlist.radioreference.RadioReferenceNarrowband;
import io.github.dsheirer.gui.playlist.radioreference.RadioReferencePlaylistActions;
import io.github.dsheirer.gui.playlist.radioreference.RadioReferenceTone;
import io.github.dsheirer.module.decode.DecoderFactory;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.nxdn.DecodeConfigNXDN;
import io.github.dsheirer.module.decode.nxdn.layer3.type.TransmissionMode;
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25Phase1;
import io.github.dsheirer.module.decode.p25.phase1.Modulation;
import io.github.dsheirer.service.radioreference.FrequencyCandidate;
import io.github.dsheirer.service.radioreference.RadioReferenceFrequencyIndex.RankedCandidate;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * What hover listening plays for a frequency: a temporary channel that is never added to the
 * playlist, or the reason there is nothing to play.
 *
 * The decoder comes from the nearest Radio Reference listing sdrtrunk can decode: a conventional frequency as listed
 * (mode, bandwidth and tone), or a trunked system's frequency with the system's voice protocol, which plays whatever
 * call is on that frequency.  A frequency with no listing is played as narrowband FM without a tone.
 * @param channel to start, or null
 * @param title for the hover card
 * @param detail for the hover card: the decoder and where it came from, or why nothing is played
 * @param unlisted true when the frequency has no listing and is played as FM until a digital signal is recognised
 * @param listings the conventional Radio Reference listings for the frequency that sdrtrunk can decode, nearest first.
 * The channel has no tone or access code filter, so that whichever of them transmits is heard, and the transmission's
 * own tone, NAC, color code or RAN says which it is.
 */
public record HoverListenPlan(Channel channel, String title, String detail, boolean unlisted,
                              List<FrequencyCandidate> listings)
{
    public static final String SYSTEM = "Listen";
    /**
     * Unlisted frequencies are tuned to the nearest 1.25 kHz, the step common to the VHF and UHF channel plans
     */
    public static final long UNLISTED_STEP_HERTZ = 1_250;
    /**
     * An unlisted signal can only be tuned when the display is zoomed in enough for the mouse to point at it
     */
    public static final double UNLISTED_MAXIMUM_HERTZ_PER_PIXEL = 2_500;
    private static final List<DecoderType> SITE_VOICE_DECODERS = List.of(DecoderType.P25_PHASE1, DecoderType.DMR,
        DecoderType.NXDN);

    /**
     * Indicates if there is a channel to start
     */
    public boolean canListen()
    {
        return channel != null;
    }

    /**
     * Plans what to play.
     * @param frequency under the mouse in Hertz
     * @param hertzPerPixel of the display
     * @param candidates for the frequency, nearest first (may be empty)
     * @param siteDecoders gives the decoder types of a trunked site candidate, or null when the site isn't known
     * @return plan
     */
    public static HoverListenPlan create(long frequency, double hertzPerPixel, List<FrequencyCandidate> candidates,
                                         Function<FrequencyCandidate,Set<DecoderType>> siteDecoders)
    {
        String unsupported = null;
        List<FrequencyCandidate> listed = new ArrayList<>();

        for(FrequencyCandidate candidate: candidates)
        {
            String name = candidate.alphaTag() != null ? candidate.alphaTag() : candidate.title();

            if(name == null)
            {
                name = RadioReferenceLayerText.megahertz(candidate.frequencyHz());
            }

            if(candidate.isSiteFrequency())
            {
                //A nearer conventional listing decides
                if(!listed.isEmpty())
                {
                    continue;
                }

                Set<DecoderType> decoders = siteDecoders != null ? siteDecoders.apply(candidate) : null;
                DecoderType decoder = null;

                if(decoders != null)
                {
                    for(DecoderType voice: SITE_VOICE_DECODERS)
                    {
                        if(decoders.contains(voice))
                        {
                            decoder = voice;
                            break;
                        }
                    }
                }

                if(decoder == null)
                {
                    if(unsupported == null)
                    {
                        unsupported = name + " is a trunked system frequency that can't be played on its own";
                    }

                    continue;
                }

                Channel channel = new Channel();
                channel.setSystem(SYSTEM);
                channel.setName(name);
                SourceConfigTuner source = new SourceConfigTuner();
                source.setFrequency(candidate.frequencyHz());
                channel.setSourceConfiguration(source);
                DecodeConfiguration configuration = DecoderFactory.getDecodeConfiguration(decoder);

                if(configuration instanceof DecodeConfigP25Phase1 p25)
                {
                    p25.setModulation(Modulation.C4FM);
                }

                channel.setDecodeConfiguration(configuration);
                return new HoverListenPlan(channel, name, decoder + " · " +
                    RadioReferenceLayerText.megahertz(candidate.frequencyHz()) + " · trunked system frequency, plays " +
                    "the call that is on it", false, List.of());
            }

            if(RadioReferencePlaylistActions.getDecoderType(candidate) == null)
            {
                if(unsupported == null)
                {
                    unsupported = "sdrtrunk can't decode " + (candidate.mode() != null ? candidate.mode() : "the mode of") +
                        " " + name;
                }

                continue;
            }

            //Every listing sdrtrunk can decode is kept; the nearest decides the decoder to start with
            listed.add(candidate);
        }

        if(!listed.isEmpty())
        {
            FrequencyCandidate nearest = listed.get(0);
            Channel channel = createChannel(nearest);

            if(channel != null)
            {
                String more = listed.size() > 1 ? " · " + listed.size() + " listings share this frequency" : "";
                return new HoverListenPlan(channel, name(nearest), channel.getDecodeConfiguration().getDecoderType() +
                    " · " + RadioReferenceLayerText.megahertz(nearest.frequencyHz()) + more, false, List.copyOf(listed));
            }
        }

        if(unsupported != null)
        {
            return new HoverListenPlan(null, "Can't listen", unsupported, false, List.of());
        }

        if(hertzPerPixel > UNLISTED_MAXIMUM_HERTZ_PER_PIXEL)
        {
            return new HoverListenPlan(null, "Zoom in to listen", "No Radio Reference listing here - zoom in so the " +
                "mouse can point at the signal", false, List.of());
        }

        long tuned = Math.round((double)frequency / UNLISTED_STEP_HERTZ) * UNLISTED_STEP_HERTZ;
        String name = RadioReferenceLayerText.megahertz(tuned);
        Channel channel = RadioReferenceChannelFactory.conventional(ModeDecoderType.FMN, tuned, SYSTEM, null, name, null,
            true);
        return new HoverListenPlan(channel, name, "NBFM · no Radio Reference listing, played as narrowband FM unless " +
            "a digital signal is recognised", true, List.of());
    }

    /**
     * The listings of one frequency from a lookup: the frequency nearest to the looked up one, in the lookup's order.
     * The lookup reaches half a channel to each side and so can return two neighbouring channels (482.6500 and
     * 482.6625 MHz from 482.6550); listings of different frequencies don't share a channel.
     */
    static List<FrequencyCandidate> nearestFrequency(List<RankedCandidate> ranked)
    {
        List<FrequencyCandidate> nearest = new ArrayList<>();
        RankedCandidate best = null;

        for(RankedCandidate candidate: ranked)
        {
            if(best == null || Math.abs(candidate.offsetHz()) < Math.abs(best.offsetHz()))
            {
                best = candidate;
            }
        }

        if(best != null)
        {
            for(RankedCandidate candidate: ranked)
            {
                if(candidate.candidate().frequencyHz() == best.candidate().frequencyHz())
                {
                    nearest.add(candidate.candidate());
                }
            }
        }

        return nearest;
    }

    /**
     * Name of a listing: its alpha tag, title or frequency
     */
    static String name(FrequencyCandidate candidate)
    {
        return candidate.alphaTag() != null ? candidate.alphaTag() : candidate.title() != null ? candidate.title() :
            RadioReferenceLayerText.megahertz(candidate.frequencyHz());
    }

    /**
     * Channel for a conventional listing with no tone or access code filter, or null when sdrtrunk has no decoder
     */
    private static Channel createChannel(FrequencyCandidate candidate)
    {
        boolean unitedStates = RadioReferenceNarrowband.isUnitedStatesLocation(candidate.latitude(),
            candidate.longitude());
        return RadioReferenceChannelFactory.conventional(ModeDecoderType.fromName(candidate.mode()),
            candidate.frequencyHz(), SYSTEM, null, name(candidate), null, unitedStates);
    }

    /**
     * The listing that the identifier of the transmission belongs to: the first whose listed tone, NAC, color code or
     * RAN is the identifier.
     * @param identifier decoded from the transmission
     * @return listing, or null when no listing has it
     */
    public FrequencyCandidate match(RadioReferenceTone identifier)
    {
        if(identifier == null)
        {
            return null;
        }

        for(FrequencyCandidate listing: listings)
        {
            RadioReferenceTone listed = RadioReferenceTone.parse(listing.tone());

            if(listed != null && (listed.equals(identifier) || isSameAccessCode(listed, identifier)))
            {
                return listing;
            }
        }

        return null;
    }

    /**
     * Radio Reference lists an NXDN RAN as a RAN or as a color code
     */
    private static boolean isSameAccessCode(RadioReferenceTone listed, RadioReferenceTone identifier)
    {
        return identifier.type() == RadioReferenceTone.Type.RAN && listed.type() == RadioReferenceTone.Type.COLOR_CODE &&
            listed.accessCode() == identifier.accessCode();
    }

    /**
     * Indicates if the channel is an FM channel, which is watched for a digital signal while it plays
     */
    public boolean watchesSignalType()
    {
        return channel != null && channel.getDecodeConfiguration() != null &&
            channel.getDecodeConfiguration().getDecoderType() == DecoderType.NBFM;
    }

    /**
     * The signal types that the channel's own decoder handles.  Any other digital signal recognised on the frequency
     * replaces the channel, whatever the listing says: none for FM, and for a digital channel its own type.
     */
    public Set<SignalType> expectedSignalTypes()
    {
        if(channel == null || channel.getDecodeConfiguration() == null)
        {
            return Set.of();
        }

        DecodeConfiguration configuration = channel.getDecodeConfiguration();

        return switch(configuration.getDecoderType())
        {
            case P25_PHASE1 -> Set.of(SignalType.P25_PHASE1);
            case DMR -> Set.of(SignalType.DMR);
            case NXDN -> configuration instanceof DecodeConfigNXDN nxdn &&
                nxdn.getTransmissionMode() == TransmissionMode.M4800 ? Set.of(SignalType.NXDN_4800) :
                Set.of(SignalType.NXDN_9600);
            default -> Set.of();
        };
    }

    /**
     * Plan for a digital signal recognised on a frequency that was being played as something else: the same
     * frequency with the signal's decoder, named for the first listing of that kind when there is one.
     * @param fm plan that was playing the frequency
     * @param type recognised
     * @return plan, or null when the plan has no tuner frequency
     */
    public static HoverListenPlan forRecognised(HoverListenPlan fm, SignalType type)
    {
        if(fm.channel() == null || !(fm.channel().getSourceConfiguration() instanceof SourceConfigTuner tuner))
        {
            return null;
        }

        ModeDecoderType mode = switch(type)
        {
            case P25_PHASE1 -> ModeDecoderType.APCO25;
            case DMR -> ModeDecoderType.DMR;
            case NXDN_9600 -> ModeDecoderType.NXDN96;
            case NXDN_4800 -> ModeDecoderType.NXDN48;
        };

        String title = fm.title();
        boolean listed = false;

        for(FrequencyCandidate listing: fm.listings())
        {
            if(RadioReferencePlaylistActions.getDecoderType(listing) == mode.getDecoderType())
            {
                title = name(listing);
                listed = true;
                break;
            }
        }

        Channel channel = RadioReferenceChannelFactory.conventional(mode, tuner.getFrequency(), SYSTEM, null, title, null,
            true);
        return new HoverListenPlan(channel, title, type + " · recognised from the signal" + (listed ? "" :
            fm.listings().isEmpty() ? ", no Radio Reference listing" : ", not what the listings here say"), false,
            fm.listings());
    }

    /**
     * Indicates if the channel is a P25 Phase 1 channel started with C4FM, which is replaced with a simulcast (LSM)
     * channel when a P25 signal on the frequency goes undecoded.  Radio Reference doesn't list the modulation.
     */
    public boolean watchesModulation()
    {
        return channel != null && channel.getDecodeConfiguration() instanceof DecodeConfigP25Phase1 p25 &&
            p25.getModulation() == Modulation.C4FM;
    }

    /**
     * Plan for the same P25 Phase 1 frequency with simulcast (LSM) modulation
     * @param plan with C4FM that didn't decode
     * @return plan, or null when the plan isn't a P25 Phase 1 tuner channel
     */
    public static HoverListenPlan forSimulcast(HoverListenPlan plan)
    {
        if(plan.channel() == null || !(plan.channel().getSourceConfiguration() instanceof SourceConfigTuner tuner) ||
            !(plan.channel().getDecodeConfiguration() instanceof DecodeConfigP25Phase1))
        {
            return null;
        }

        Channel channel = RadioReferenceChannelFactory.conventional(ModeDecoderType.APCO25, tuner.getFrequency(), SYSTEM,
            null, plan.title(), null, true);
        ((DecodeConfigP25Phase1)channel.getDecodeConfiguration()).setModulation(Modulation.CQPSK);
        return new HoverListenPlan(channel, plan.title(), "P25 Phase 1 · LSM (simulcast) · " +
            RadioReferenceLayerText.megahertz(tuner.getFrequency()) + " · C4FM did not decode it", false,
            plan.listings());
    }
}
