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

import io.github.dsheirer.channel.metadata.ChannelMetadata;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelException;
import io.github.dsheirer.controller.channel.ChannelProcessingManager;
import io.github.dsheirer.dsp.detect.SignalIdentifierProbe;
import io.github.dsheirer.gui.playlist.radioreference.RadioReferencePlaylistActions;
import io.github.dsheirer.gui.playlist.radioreference.RadioReferenceTone;
import io.github.dsheirer.service.radioreference.SiteRecord;
import io.github.dsheirer.gui.spectrum.ChannelCardEntry;
import io.github.dsheirer.gui.spectrum.ChannelMenus;
import io.github.dsheirer.gui.spectrum.ConfigurationRow;
import io.github.dsheirer.gui.spectrum.DisplayCursor;
import io.github.dsheirer.gui.spectrum.RenderArea;
import io.github.dsheirer.gui.spectrum.SpectralDisplay;
import io.github.dsheirer.gui.spectrum.SpectralDisplayLayer;
import io.github.dsheirer.gui.spectrum.SpectralDisplayModel;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.ProcessingChain;
import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.LiveSignalAnalysis;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.service.radioreference.FrequencyCandidate;
import io.github.dsheirer.service.radioreference.RadioReferenceFrequencyIndex;
import io.github.dsheirer.source.tuner.Tuner;
import io.github.dsheirer.util.ThreadPool;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.control.Tooltip;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Hover listening.  While the option is on, resting the mouse on a signal in the spectrum or
 * waterfall plays it on the speakers, and moving the mouse off the signal or out of the display stops it.
 *
 * The signal is played by a temporary channel that is started for it and stopped afterwards.  The channel is never
 * added to the playlist, has no alias list, streams nowhere and records nothing.  Its decoder comes from the nearest
 * Radio Reference listing (see {@link HoverListenPlan}); a frequency with no listing is played as narrowband FM.  A
 * frequency that a running channel already decodes is left to that channel.
 *
 * The Signal Analyzer (module.analyze) identifies what the listings can't.  It runs behind the
 * temporary channel when the frequency has no listing, or when the listed decoder hasn't decoded the transmission
 * after a short wait, and the channel is replaced with one for the protocol it identifies (see
 * {@link HoverListenAnalysis}).
 *
 * The Channels hover card lists what is being played, with the decoder's state and the identifiers it has decoded.
 */
public class HoverListenLayer extends SpectralDisplayLayer
{
    private static final Logger LOG = LoggerFactory.getLogger(HoverListenLayer.class);
    private static final Duration POLL_INTERVAL = Duration.millis(150);
    /**
     * The mouse plays a listing that is within this distance: half of a 12.5 kHz channel
     */
    private static final long MIN_TOLERANCE_HZ = 6_250;
    private static final double TOLERANCE_PIXELS = 3.0;
    /**
     * A running channel within this distance already decodes the frequency
     */
    private static final long RUNNING_CHANNEL_HERTZ = 6_250;

    private final ChannelProcessingManager mChannelProcessingManager;
    private final RadioReferenceFrequencyIndex mIndex;
    private final BooleanProperty mHoverListen = new SimpleBooleanProperty(false);
    private final HoverListenTracker mTracker = new HoverListenTracker();
    private final Object mChannelLock = new Object();
    private Timeline mPoll;
    private HoverListenPlan mPlan;
    //What identifies the transmission being played, and the listing it belongs to, or null
    private RadioReferenceTone mIdentifier;
    private FrequencyCandidate mMatched;
    //Guarded by mChannelLock: the channel that is started or starting
    private Channel mChannel;
    //The Signal Analyzer behind the temporary channel.  JavaFX application thread only.
    private final AtomicReference<AnalysisSnapshot> mPendingSnapshot = new AtomicReference<>();
    private Supplier<Tuner> mTunerSupplier;
    private LiveSignalAnalysis mAnalysis;
    private HoverListenAnalysis.Result mAnalysisResult;
    private boolean mAnalysisAttempted;
    private long mPlanStarted;

    /**
     * Constructs an instance.
     * @param channelProcessingManager to start and stop the temporary channel, or null for a layer that does nothing
     * @param index of the radio reference frequencies near the user, or null to play everything as narrowband FM
     */
    public HoverListenLayer(ChannelProcessingManager channelProcessingManager, RadioReferenceFrequencyIndex index)
    {
        mChannelProcessingManager = channelProcessingManager;
        mIndex = index;
        mHoverListen.addListener((ob, ov, nv) -> {
            if(!nv)
            {
                update();
            }
        });
    }

    /**
     * Plays the signal the mouse rests on
     */
    public BooleanProperty hoverListenProperty()
    {
        return mHoverListen;
    }

    /**
     * Sets the supplier of the tuner that the Signal Analyzer takes its channel from, the tuner shown
     * in the display.  Without it nothing is analyzed.
     */
    public void setTunerSupplier(Supplier<Tuner> tunerSupplier)
    {
        mTunerSupplier = tunerSupplier;
    }

    @Override
    protected void attached()
    {
        if(mChannelProcessingManager != null)
        {
            mPoll = new Timeline(new KeyFrame(POLL_INTERVAL, event -> update()));
            mPoll.setCycleCount(Timeline.INDEFINITE);
            mPoll.play();
        }
    }

    @Override
    protected void detached()
    {
        stopPolling();
    }

    @Override
    public void dispose()
    {
        stopPolling();
    }

    private void stopPolling()
    {
        if(mPoll != null)
        {
            mPoll.stop();
            mPoll = null;
        }

        mTracker.update(null, 1.0, System.currentTimeMillis());
        stopAnalysis();
        stopChannel();
        mPlan = null;
    }

    @Override
    public String getConfigurationTitle()
    {
        return "Listen";
    }

    @Override
    public List<ConfigurationRow> getConfigurationRows()
    {
        if(mChannelProcessingManager == null)
        {
            return Collections.emptyList();
        }

        ConfigurationRow hover = ConfigurationRow.toggle("Hover Listen", mHoverListen);
        Tooltip.install(hover.control(), new Tooltip("When the mouse rests on a signal, play it on the speakers until " +
            "the mouse moves off it.  Nothing is added to the playlist, streamed or recorded."));
        return List.of(hover);
    }

    /**
     * Follows the mouse: starts the temporary channel when the mouse has rested, stops it when the mouse moves off
     */
    private void update()
    {
        SpectralDisplay display = getSpectralDisplay();
        SpectralDisplayModel model = getModel();
        DisplayCursor cursor = display != null ? display.getDisplayCursor() : null;
        double width = display != null ? display.getWidth() : 0;
        boolean active = mHoverListen.get() && cursor != null && model != null && model.hasSource() && width > 0;
        double hertzPerPixel = active ? model.getDisplayBandwidth() / width : 1.0;

        switch(mTracker.update(active ? cursor.frequency() : null, hertzPerPixel, System.currentTimeMillis()))
        {
            case START:
                start(mTracker.getListenFrequency(), hertzPerPixel);
                break;
            case STOP:
                stopAnalysis();
                stopChannel();
                mPlan = null;
                requestRender();
                break;
            default:
                //A plan with nothing to play is shown only while the mouse stays where it rested
                if(mPlan != null && !mTracker.isListening() && (!active || mPlan.channel() == null &&
                    Math.abs(cursor.frequency() - mTracker.getListenFrequency()) >
                        Math.max(HoverListenTracker.HOLD_MINIMUM_HERTZ, HoverListenTracker.HOLD_PIXELS * hertzPerPixel)))
                {
                    mPlan = null;
                    requestRender();
                }
                break;
        }

        checkAnalysis(System.currentTimeMillis());
    }

    private void start(long frequency, double hertzPerPixel)
    {
        Channel running = getRunningChannel(frequency);

        if(running != null)
        {
            //Already decoded: the running channel plays it and its own card entry describes it
            mTracker.startFailed();
            mPlan = null;
            return;
        }

        long tolerance = Math.max(MIN_TOLERANCE_HZ, Math.round(TOLERANCE_PIXELS * hertzPerPixel));
        List<FrequencyCandidate> candidates = mIndex != null ?
            HoverListenPlan.nearestFrequency(mIndex.lookup(frequency, tolerance)) : new ArrayList<>();

        HoverListenPlan plan = HoverListenPlan.create(frequency, hertzPerPixel, candidates, this::getSiteDecoders);
        stopAnalysis();
        mIdentifier = null;
        mMatched = null;
        mAnalysisResult = null;
        mAnalysisAttempted = false;
        mPlanStarted = System.currentTimeMillis();
        mPlan = plan;
        requestRender();

        if(!plan.canListen())
        {
            mTracker.startFailed();
            return;
        }

        startChannel(plan);
    }

    /**
     * Starts the plan's temporary channel
     */
    private void startChannel(HoverListenPlan plan)
    {
        Channel channel = plan.channel();

        synchronized(mChannelLock)
        {
            mChannel = channel;
        }

        ThreadPool.CACHED.execute(() -> {
            try
            {
                mChannelProcessingManager.start(channel);
                LOG.info("Hover listen: playing [" + plan.title() + "] " + plan.detail());

                //The mouse left while the channel was starting
                boolean stale;

                synchronized(mChannelLock)
                {
                    stale = mChannel != channel;
                }

                if(stale)
                {
                    stop(channel);
                }
                else
                {
                    addIdentifierProbe(plan);
                }
            }
            catch(ChannelException | RuntimeException e)
            {
                LOG.info("Hover listen: can't play [" + plan.title() + "] - " + e.getMessage());

                synchronized(mChannelLock)
                {
                    if(mChannel == channel)
                    {
                        mChannel = null;
                    }
                }

                Platform.runLater(() -> {
                    if(mPlan == plan)
                    {
                        mTracker.startFailed();
                        mPlan = new HoverListenPlan(null, "Can't listen", "No tuner channel is free for " + plan.title(),
                            false, List.of());
                        requestRender();
                    }
                });
            }
        });
    }

    /**
     * Reads what identifies the transmission on the plan's channel: tone, NAC, color code or RAN
     */
    private void addIdentifierProbe(HoverListenPlan plan)
    {
        ProcessingChain chain = mChannelProcessingManager.getProcessingChain(plan.channel());

        if(chain != null)
        {
            chain.addModule(new SignalIdentifierProbe(plan.watchesSignalType(), tone -> plan.match(tone) != null,
                identifier -> Platform.runLater(() -> identified(plan, identifier))));
        }
    }

    /**
     * Notes the identifier of the transmission and the listing it belongs to
     */
    private void identified(HoverListenPlan plan, RadioReferenceTone identifier)
    {
        if(mPlan == plan)
        {
            mIdentifier = identifier;
            mMatched = plan.match(identifier);
            LOG.info("Hover listen: [" + plan.title() + "] transmission has " + identifier + (mMatched != null ?
                " - " + HoverListenPlan.name(mMatched) : plan.listings().isEmpty() ? "" : " - not among the listings here"));

            //The listed decoder is decoding the transmission: there is nothing left for the analyzer to find
            if(isConfirmed())
            {
                stopAnalysis();
            }

            requestRender();
        }
    }

    /**
     * Indicates if the plan's own decoder has shown that it decodes the transmission: a digital
     * decoder has decoded its NAC, color code or RAN, or an FM channel carries the tone or code of a listing.
     */
    private boolean isConfirmed()
    {
        HoverListenPlan plan = mPlan;
        return plan != null && mIdentifier != null && (mMatched != null || !plan.watchesSignalType());
    }

    /**
     * Starts the Signal Analyzer behind the temporary channel when it is needed, once for each hover:
     * at once for a frequency with no listing, and for a listed one when its decoder hasn't decoded the transmission
     * after {@link HoverListenAnalysis#START_DELAY_MILLISECONDS}.
     */
    private void checkAnalysis(long now)
    {
        HoverListenPlan plan = mPlan;

        if(plan == null || !plan.canListen() || !mTracker.isListening() || mAnalysisAttempted || isConfirmed())
        {
            return;
        }

        if(plan.unlisted() || now - mPlanStarted >= HoverListenAnalysis.START_DELAY_MILLISECONDS)
        {
            startAnalysis(plan);
        }
    }

    private void startAnalysis(HoverListenPlan plan)
    {
        Tuner tuner = mTunerSupplier != null ? mTunerSupplier.get() : null;
        long frequency = plan.frequency();
        mAnalysisAttempted = true;

        if(tuner == null || frequency <= 0)
        {
            return;
        }

        LiveSignalAnalysis analysis = new LiveSignalAnalysis(tuner, frequency,
            HoverListenAnalysis.DURATION_SECONDS * 1000L, snapshot -> receive(plan, snapshot));
        mAnalysis = analysis;
        LOG.info("Hover listen: Signal Analyzer started on [" + plan.title() + "] - " + (plan.unlisted() ?
            "no Radio Reference listing" : "the listed decoder has not decoded it"));
        //Obtaining a channel can retune the tuner, so it's off the JavaFX thread
        ThreadPool.CACHED.execute(analysis::start);
    }

    /**
     * Receives a snapshot on the analysis thread and handles the latest one on the JavaFX thread
     */
    private void receive(HoverListenPlan plan, AnalysisSnapshot snapshot)
    {
        if(mPendingSnapshot.getAndSet(snapshot) == null)
        {
            Platform.runLater(() -> {
                AnalysisSnapshot latest = mPendingSnapshot.getAndSet(null);

                if(latest != null)
                {
                    analyzed(plan, latest);
                }
            });
        }
    }

    /**
     * Shows what the analyzer found, and replaces the channel when it identified a protocol that a temporary channel
     * can play and that isn't the one being played
     */
    private void analyzed(HoverListenPlan plan, AnalysisSnapshot snapshot)
    {
        //Only while that plan is still the one playing
        if(mPlan != plan || !mTracker.isListening())
        {
            return;
        }

        HoverListenAnalysis.Result result = HoverListenAnalysis.evaluate(snapshot);

        if(result == null)
        {
            return;
        }

        HoverListenAnalysis.Result previous = mAnalysisResult;
        mAnalysisResult = result;

        if(previous == null || !result.summary().equals(previous.summary()))
        {
            if(result.identified() || result.offFrequency())
            {
                LOG.info("Hover listen: [" + plan.title() + "] " + result.summary());
            }

            requestRender();
        }

        if(!result.identified())
        {
            return;
        }

        //Identified: the analyzer has done its work
        stopAnalysis();

        if(!result.playable() || HoverListenAnalysis.isSameDecoder(plan.channel().getDecodeConfiguration(),
            result.protocol()))
        {
            return;
        }

        HoverListenPlan identified = HoverListenPlan.forAnalyzed(plan, result.protocol());

        if(identified == null || !identified.canListen())
        {
            return;
        }

        LOG.info("Hover listen: playing [" + plan.title() + "] as " + result.protocol());
        stopChannel();
        mIdentifier = null;
        mMatched = null;
        mPlanStarted = System.currentTimeMillis();
        mPlan = identified;
        requestRender();
        startChannel(identified);
    }

    /**
     * Stops the Signal Analyzer, if it is running, which releases its tuner channel
     */
    private void stopAnalysis()
    {
        LiveSignalAnalysis analysis = mAnalysis;
        mAnalysis = null;
        mPendingSnapshot.set(null);

        if(analysis != null)
        {
            ThreadPool.CACHED.execute(analysis::stop);
        }
    }

    /**
     * Stops the temporary channel, if there is one
     */
    private void stopChannel()
    {
        Channel channel;

        synchronized(mChannelLock)
        {
            channel = mChannel;
            mChannel = null;
        }

        if(channel != null && mChannelProcessingManager != null)
        {
            ThreadPool.CACHED.execute(() -> stop(channel));
        }
    }

    private void stop(Channel channel)
    {
        try
        {
            mChannelProcessingManager.stop(channel);
            LOG.info("Hover listen: stopped [" + channel.getName() + "]");
        }
        catch(ChannelException | RuntimeException e)
        {
            LOG.warn("Hover listen: error stopping [" + channel.getName() + "] - " + e.getMessage());
        }
    }

    /**
     * Channel that is running on the frequency, or null
     */
    private Channel getRunningChannel(long frequency)
    {
        for(Channel channel: mChannelProcessingManager.getProcessingChannels())
        {
            for(long channelFrequency: RadioReferencePlaylistActions.getFrequencies(channel.getSourceConfiguration()))
            {
                if(Math.abs(channelFrequency - frequency) <= RUNNING_CHANNEL_HERTZ)
                {
                    return channel;
                }
            }
        }

        return null;
    }

    private Set<DecoderType> getSiteDecoders(FrequencyCandidate candidate)
    {
        SiteRecord site = mIndex != null ? mIndex.getSite(candidate.systemId(), candidate.siteId()) : null;
        return site != null ? RadioReferencePlaylistActions.getSiteDecoderTypes(site) : null;
    }

    /**
     * Card entry for what is being played, or for why nothing is
     */
    @Override
    public List<ChannelCardEntry> getCardEntries(DisplayCursor cursor, RenderArea area)
    {
        HoverListenPlan plan = mPlan;

        if(plan == null || !mHoverListen.get())
        {
            return Collections.emptyList();
        }

        List<String> details = new ArrayList<>();
        details.add(plan.detail());
        HoverListenAnalysis.Result analysis = mAnalysisResult;
        String title = plan.title();

        if(plan.canListen())
        {
            RadioReferenceTone identifier = mIdentifier;
            FrequencyCandidate matched = mMatched;

            if(identifier != null)
            {
                if(matched != null)
                {
                    title = HoverListenPlan.name(matched);
                    details.add(identifier + " · the listing with that " + label(identifier));
                }
                else if(plan.listings().isEmpty())
                {
                    details.add(identifier.toString());
                }
                else
                {
                    details.add(identifier + " · not among the " + plan.listings().size() + " listing" +
                        (plan.listings().size() == 1 ? "" : "s") + " here");
                }
            }
            else if(plan.listings().size() > 1)
            {
                details.add("Waiting for a transmission to tell which listing it is");
            }

            //The other listings it could be
            List<String> others = new ArrayList<>();

            for(FrequencyCandidate listing: plan.listings())
            {
                String name = HoverListenPlan.name(listing);

                if(!name.equals(title) && !others.contains(name) && others.size() < 3)
                {
                    others.add(name + (listing.tone() != null && !listing.tone().isBlank() ? " (" + listing.tone() + ")" : ""));
                }
            }

            if(!others.isEmpty())
            {
                details.add("Also listed: " + String.join(", ", others));
            }

            String decoded = describeDecoded(plan.channel());

            if(decoded != null)
            {
                details.add(decoded);
            }
        }

        if(analysis != null && plan.canListen())
        {
            details.add(analysis.summary());
        }

        return List.of(new ChannelCardEntry((plan.canListen() ? "Listening: " : "") + title, details,
            plan.canListen() ? ChannelMenus.State.ENABLED : ChannelMenus.State.DISABLED, plan, true));
    }

    /**
     * What the identifier is called
     */
    private static String label(RadioReferenceTone identifier)
    {
        return switch(identifier.type())
        {
            case CTCSS -> "tone";
            case DCS -> "code";
            case NAC -> "NAC";
            case COLOR_CODE -> "color code";
            case RAN -> "RAN";
        };
    }

    /**
     * State of the temporary channel's decoder and the identifiers it has decoded, or null before it has any
     */
    private String describeDecoded(Channel channel)
    {
        if(mChannelProcessingManager == null)
        {
            return null;
        }

        for(ChannelMetadata metadata: mChannelProcessingManager.getChannelMetadataModel().getChannelMetadata())
        {
            if(mChannelProcessingManager.getChannelMetadataModel().getChannelFromMetadata(metadata) == channel)
            {
                StringBuilder sb = new StringBuilder();
                append(sb, metadata.getChannelStateIdentifier());
                Identifier to = metadata.getToIdentifier();

                if(to != null)
                {
                    append(sb, "To " + to);
                }

                Identifier from = metadata.getFromIdentifier();

                if(from != null)
                {
                    append(sb, "From " + from);
                }

                return sb.isEmpty() ? null : sb.toString();
            }
        }

        return null;
    }

    private static void append(StringBuilder sb, Object value)
    {
        if(value != null && !value.toString().isBlank())
        {
            if(!sb.isEmpty())
            {
                sb.append(" · ");
            }

            sb.append(value);
        }
    }
}
