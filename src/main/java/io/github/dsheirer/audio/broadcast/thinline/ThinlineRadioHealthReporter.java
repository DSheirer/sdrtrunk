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

package io.github.dsheirer.audio.broadcast.thinline;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.dsheirer.audio.broadcast.AbstractAudioBroadcaster;
import io.github.dsheirer.audio.broadcast.BroadcastConfiguration;
import io.github.dsheirer.audio.broadcast.BroadcastModel;
import io.github.dsheirer.audio.broadcast.BroadcastState;
import io.github.dsheirer.audio.broadcast.ConfiguredBroadcast;
import io.github.dsheirer.audio.broadcast.rdioscanner.RdioScannerConfiguration;
import io.github.dsheirer.channel.metadata.ChannelMetadata;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelModel;
import io.github.dsheirer.controller.channel.ChannelProcessingManager;
import io.github.dsheirer.identifier.decoder.ChannelStateIdentifier;
import io.github.dsheirer.module.ProcessingChain;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.properties.SystemProperties;
import io.github.dsheirer.source.tuner.Tuner;
import io.github.dsheirer.source.tuner.manager.DiscoveredTuner;
import io.github.dsheirer.source.tuner.manager.TunerManager;
import io.github.dsheirer.source.tuner.manager.TunerStatus;
import io.github.dsheirer.util.ThreadPool;
import java.net.URI;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reports site health to Thinline Radio for each Thinline Radio Core stream that has site health turned on.
 *
 * The URL, site key and alert choices come from the Core stream configuration.  Core streams that share a Thinline
 * Radio server send one report, using the first stream's settings.  Reports go over the Core stream's websocket: the
 * site report (tuners, channels and Thinline Radio streams) and a check-in for each Thinline Radio upload stream on
 * the same server.  A report is sent every 30 seconds, sooner when something changes, and when the server asks for
 * one.  A trunking channel counts as control-lost after 30 seconds outside the CONTROL state.
 */
public class ThinlineRadioHealthReporter
{
    private static final Logger mLog = LoggerFactory.getLogger(ThinlineRadioHealthReporter.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String CALL_UPLOAD_PATH = "/api/call-upload";
    private static final String SOCKET_PATH = "/api/sdrtrunk";
    private static final long CONTROL_LOST_AFTER_MS = 30_000;
    private static final long POST_INTERVAL_MS = 30_000;
    private static final long MIN_POST_GAP_MS = 10_000;
    private static final EnumSet<DecoderType> TRUNKING_DECODERS = EnumSet.of(DecoderType.DMR, DecoderType.LTR,
        DecoderType.LTR_NET, DecoderType.MPT1327, DecoderType.NXDN, DecoderType.PASSPORT, DecoderType.P25_PHASE1,
        DecoderType.P25_PHASE2);

    private final BroadcastModel mBroadcastModel;
    private final ChannelModel mChannelModel;
    private final ChannelProcessingManager mChannelProcessingManager;
    private final TunerManager mTunerManager;
    private final long mStartedAt = System.currentTimeMillis();
    private final Map<String,Site> mSites = new HashMap<>();
    private final Map<String,Long> mLastControlSeen = new HashMap<>();
    private final Set<String> mKnownTrunked = new HashSet<>();
    private ScheduledFuture<?> mFuture;
    private static BroadcastModel sBroadcastModel;
    private static ChannelModel sChannelModel;
    private static ChannelProcessingManager sChannelProcessingManager;
    private static TunerManager sTunerManager;
    private static ThinlineRadioHealthReporter sReporter;
    private static int sStreams;

    /**
     * Constructs an instance
     * @param broadcastModel for the Thinline Radio stream configurations and states
     * @param channelModel for the configured channels
     * @param channelProcessingManager for the channel processing states
     * @param tunerManager for the tuner states
     */
    public ThinlineRadioHealthReporter(BroadcastModel broadcastModel, ChannelModel channelModel,
                                       ChannelProcessingManager channelProcessingManager, TunerManager tunerManager)
    {
        mBroadcastModel = broadcastModel;
        mChannelModel = channelModel;
        mChannelProcessingManager = channelProcessingManager;
        mTunerManager = tunerManager;
    }

    /**
     * Models site health reads.  Core streams start the reporter themselves once these are set.
     */
    public static synchronized void configure(BroadcastModel broadcastModel, ChannelModel channelModel,
                                              ChannelProcessingManager channelProcessingManager, TunerManager tunerManager)
    {
        sBroadcastModel = broadcastModel;
        sChannelModel = channelModel;
        sChannelProcessingManager = channelProcessingManager;
        sTunerManager = tunerManager;
        startIfNeeded();
    }

    /**
     * A Core stream started.  The first one starts site health reporting.
     */
    public static synchronized void acquire()
    {
        sStreams++;
        startIfNeeded();
    }

    /**
     * A Core stream stopped.  The last one stops site health reporting.
     */
    public static synchronized void release()
    {
        if(sStreams > 0)
        {
            sStreams--;
        }

        if(sStreams == 0 && sReporter != null)
        {
            sReporter.stop();
            sReporter = null;
        }
    }

    /**
     * Stops site health reporting even if a Core stream is still counted as running.
     */
    public static synchronized void stopAll()
    {
        sStreams = 0;

        if(sReporter != null)
        {
            sReporter.stop();
            sReporter = null;
        }
    }

    private static void startIfNeeded()
    {
        if(sStreams > 0 && sReporter == null && sBroadcastModel != null && sChannelModel != null &&
            sChannelProcessingManager != null && sTunerManager != null)
        {
            sReporter = new ThinlineRadioHealthReporter(sBroadcastModel, sChannelModel, sChannelProcessingManager,
                sTunerManager);
            sReporter.start();
        }
    }

    /**
     * Starts checking the Core streams and reporting every 5 seconds.
     */
    public void start()
    {
        if(mFuture == null)
        {
            mFuture = ThreadPool.SCHEDULED.scheduleAtFixedRate(this::tick, 5, 5, TimeUnit.SECONDS);
        }
    }

    /**
     * Stops reporting, and tells each server that this site stopped reporting so it doesn't raise an offline alert.
     */
    public void stop()
    {
        if(mFuture != null)
        {
            mFuture.cancel(false);
            mFuture = null;
        }

        synchronized(mSites)
        {
            List<ConfiguredBroadcast> broadcasts = snapshotBroadcasts();
            mSites.values().forEach(site -> site.stop(broadcasts));
            mSites.clear();
        }
    }

    private void tick()
    {
        try
        {
            synchronized(mSites)
            {
                List<ConfiguredBroadcast> broadcasts = snapshotBroadcasts();
                Map<String,ThinlineRadioCoreConfiguration> wanted = new LinkedHashMap<>();

                for(ConfiguredBroadcast configured: broadcasts)
                {
                    if(configured.getBroadcastConfiguration() instanceof ThinlineRadioCoreConfiguration core &&
                        core.isEnabled() && core.isSiteHealth() && !siteKey(core.getApiKey()).isBlank())
                    {
                        String server = serverUrl(core.getHost());

                        if(server != null)
                        {
                            wanted.putIfAbsent(server, core);
                        }
                    }
                }

                mSites.entrySet().removeIf(entry -> {
                    if(wanted.containsKey(entry.getKey()))
                    {
                        return false;
                    }

                    entry.getValue().stop(broadcasts);
                    return true;
                });

                if(wanted.isEmpty())
                {
                    return;
                }

                ObjectNode channels = channelReport();
                ObjectNode tuners = tunerReport();

                for(Map.Entry<String,ThinlineRadioCoreConfiguration> entry: wanted.entrySet())
                {
                    mSites.computeIfAbsent(entry.getKey(), Site::new).update(entry.getValue(), broadcasts, channels,
                        tuners);
                }
            }
        }
        catch(Exception e)
        {
            mLog.warn("Thinline Radio health report failed", e);
        }
    }

    /**
     * Site health reporting to one Thinline Radio server.
     */
    private class Site
    {
        private final String mServer;
        private final ThinlineRadioEndpoint mEndpoint = new ThinlineRadioEndpoint(this::onCommand, null);
        private final AtomicBoolean mReportNow = new AtomicBoolean();
        private final Set<Integer> mReportingUploads = new HashSet<>();
        private ThinlineRadioCoreConfiguration mConfiguration;
        private boolean mReporting;
        private long mLastPostAt;
        private String mLastSignature = "";

        Site(String server)
        {
            mServer = server;
        }

        void update(ThinlineRadioCoreConfiguration configuration, List<ConfiguredBroadcast> broadcasts,
                    ObjectNode channels, ObjectNode tuners)
        {
            if(mConfiguration != null && !siteKey(mConfiguration.getApiKey()).equals(siteKey(configuration.getApiKey())))
            {
                stop(broadcasts);
            }

            mConfiguration = configuration;
            mEndpoint.ensure(socketUrl(mServer), siteKey(configuration.getApiKey()));

            if(!mEndpoint.isReady())
            {
                return;
            }

            List<ConfiguredBroadcast> uploads = uploadStreams(broadcasts);
            StringBuilder signature = new StringBuilder();
            signature.append(channels.path("signature").asText(""));
            signature.append('|').append(tuners.path("signature").asText(""));
            signature.append('|').append(siteAlerts()).append(uploadAlerts());
            boolean needStop = mReportNow.getAndSet(false);

            for(ConfiguredBroadcast configured: uploads)
            {
                BroadcastConfiguration upload = configured.getBroadcastConfiguration();
                BroadcastState state = configured.broadcastStateProperty().get();
                signature.append('|').append(upload.getId()).append(':').append(state == null ? "" : state.name());

                if(!isActive(upload) && mReportingUploads.contains(upload.getId()))
                {
                    needStop = true;
                }
            }

            long now = System.currentTimeMillis();
            boolean intervalElapsed = mLastPostAt == 0 || now - mLastPostAt >= POST_INTERVAL_MS;
            boolean changed = !signature.toString().equals(mLastSignature);
            boolean gapElapsed = mLastPostAt == 0 || now - mLastPostAt >= MIN_POST_GAP_MS;

            if(!needStop && !intervalElapsed && !(changed && gapElapsed))
            {
                return;
            }

            boolean posted = false;

            for(ConfiguredBroadcast configured: uploads)
            {
                BroadcastConfiguration upload = configured.getBroadcastConfiguration();

                if(isActive(upload))
                {
                    if(sendUpload(configured, true))
                    {
                        mReportingUploads.add(upload.getId());
                        posted = true;
                    }
                }
                else if(mReportingUploads.remove(upload.getId()))
                {
                    sendUpload(configured, false);
                    posted = true;
                }
            }

            if(sendSite(true, tuners.withArray("tuners"), channels.withArray("channels"), broadcasts))
            {
                mReporting = true;
                posted = true;
            }

            if(posted)
            {
                mLastSignature = signature.toString();
            }

            if(posted || intervalElapsed || changed)
            {
                mLastPostAt = now;
            }
        }

        /**
         * Tells the server that the site and its upload streams stopped reporting, and closes the websocket.
         */
        void stop(List<ConfiguredBroadcast> broadcasts)
        {
            if(mConfiguration != null)
            {
                for(ConfiguredBroadcast configured: uploadStreams(broadcasts))
                {
                    if(mReportingUploads.contains(configured.getBroadcastConfiguration().getId()))
                    {
                        sendUpload(configured, false);
                    }
                }

                if(mReporting)
                {
                    sendSite(false, null, null, broadcasts);
                }
            }

            mReportingUploads.clear();
            mReporting = false;
            mLastPostAt = 0;
            mLastSignature = "";
            mEndpoint.close();
        }

        private void onCommand(JsonNode command)
        {
            String name = command.path("command").asText("");

            //Core streams answer for their own calls
            if("uploadCall".equals(name) || "discardCall".equals(name))
            {
                return;
            }

            boolean report = "report".equals(name);

            if(report)
            {
                mReportNow.set(true);
            }

            ObjectNode result = MAPPER.createObjectNode();
            result.put("type", "result");
            result.put("id", command.path("id").asText(""));
            result.put("command", name);
            result.put("ok", report);
            result.put("error", report ? "" : "Not supported");
            mEndpoint.send(result);
        }

        /**
         * Thinline Radio upload streams that upload to this server.
         */
        private List<ConfiguredBroadcast> uploadStreams(List<ConfiguredBroadcast> broadcasts)
        {
            List<ConfiguredBroadcast> uploads = new ArrayList<>();

            for(ConfiguredBroadcast configured: broadcasts)
            {
                if(configured.getBroadcastConfiguration() instanceof ThinlineRadioConfiguration upload &&
                    mServer.equals(serverUrl(upload.getHost())))
                {
                    uploads.add(configured);
                }
            }

            return uploads;
        }

        private boolean sendUpload(ConfiguredBroadcast configured, boolean reporting)
        {
            ThinlineRadioConfiguration upload = (ThinlineRadioConfiguration)configured.getBroadcastConfiguration();

            if(siteKey(upload.getApiKey()).isBlank())
            {
                return false;
            }

            ObjectNode body = reportBody(siteKey(upload.getApiKey()), upload.getSystemID(), reporting, "upload");
            body.put("type", "upload");
            body.set("uploader", uploaderReport(configured));
            body.set("alerts", uploadAlerts());
            return mEndpoint.isReady() && mEndpoint.send(body);
        }

        private boolean sendSite(boolean reporting, ArrayNode tuners, ArrayNode channels,
                                 List<ConfiguredBroadcast> broadcasts)
        {
            ObjectNode body = reportBody(siteKey(mConfiguration.getApiKey()), 0, reporting, "health");
            body.put("type", "health");
            body.set("alerts", siteAlerts());
            body.set("tuners", tuners == null ? MAPPER.createArrayNode() : tuners.deepCopy());
            body.set("channels", channels == null ? MAPPER.createArrayNode() : channels.deepCopy());
            body.set("streams", streamReport(broadcasts));
            return mEndpoint.isReady() && mEndpoint.send(body);
        }

        private ArrayNode siteAlerts()
        {
            ArrayNode alerts = MAPPER.createArrayNode();

            if(mConfiguration.isAlertTuner())
            {
                alerts.add("tuner_error");
            }

            if(mConfiguration.isAlertControl())
            {
                alerts.add("control_lost");
            }

            if(mConfiguration.isAlertOverflow())
            {
                alerts.add("sample_overflow");
            }

            if(mConfiguration.isAlertOffline())
            {
                alerts.add("offline");
            }

            return alerts;
        }

        private ArrayNode uploadAlerts()
        {
            ArrayNode alerts = MAPPER.createArrayNode();

            if(mConfiguration.isAlertUploader())
            {
                alerts.add("uploader_error");
            }

            return alerts;
        }

        /**
         * Thinline Radio upload and Core streams that send to this server.
         */
        private ArrayNode streamReport(List<ConfiguredBroadcast> broadcasts)
        {
            ArrayNode streams = MAPPER.createArrayNode();

            for(ConfiguredBroadcast configured: broadcasts)
            {
                if(!(configured.getBroadcastConfiguration() instanceof RdioScannerConfiguration configuration) ||
                    !(configuration instanceof ThinlineRadioConfiguration ||
                        configuration instanceof ThinlineRadioCoreConfiguration) ||
                    !mServer.equals(serverUrl(configuration.getHost())))
                {
                    continue;
                }

                ObjectNode node = streams.addObject();
                BroadcastState state = configured.broadcastStateProperty().get();
                node.put("name", configuration.getName());
                node.put("system", configuration.getSystemID());
                node.put("enabled", configuration.isEnabled());
                node.put("kind", configuration instanceof ThinlineRadioCoreConfiguration ? "Core" : "Upload");
                node.put("state", state == null ? "" : state.name());
                node.put("stateLabel", state == null ? "" : state.toString());
                node.put("error", state != null && isUploaderError(state, configured.getAudioBroadcaster() != null));
            }

            return streams;
        }
    }

    private static boolean isActive(BroadcastConfiguration configuration)
    {
        return configuration.isEnabled() && configuration.isValid();
    }

    private ObjectNode reportBody(String apiKey, int system, boolean reporting, String role)
    {
        ObjectNode body = MAPPER.createObjectNode();
        body.put("key", apiKey);
        body.put("system", system);
        body.put("reporting", reporting);
        body.put("role", role);
        body.put("version", SystemProperties.getInstance().getApplicationName());
        body.put("uptimeSeconds", Math.max(0, (System.currentTimeMillis() - mStartedAt) / 1000));
        body.put("timestamp", System.currentTimeMillis());
        return body;
    }

    private ObjectNode uploaderReport(ConfiguredBroadcast configured)
    {
        ObjectNode node = MAPPER.createObjectNode();
        BroadcastState state = configured.broadcastStateProperty().get();

        if(state == null)
        {
            state = BroadcastState.READY;
        }

        AbstractAudioBroadcaster broadcaster = configured.getAudioBroadcaster();
        node.put("name", configured.getBroadcastConfiguration().getName());
        node.put("state", state.name());
        node.put("stateLabel", state.toString());
        node.put("error", isUploaderError(state, broadcaster != null));
        node.put("queueSize", broadcaster == null ? 0 : broadcaster.getAudioQueueSize());
        node.put("streamedCount", broadcaster == null ? 0 : broadcaster.getStreamedAudioCount());
        node.put("errorCount", broadcaster == null ? 0 : broadcaster.getAudioErrorCount());
        node.put("agedOffCount", broadcaster == null ? 0 : broadcaster.getAgedOffAudioCount());
        return node;
    }

    /**
     * Indicates an upload stream problem: an error state, a lost connection, or still READY a minute after startup,
     * which means the stream never connected.
     */
    private boolean isUploaderError(BroadcastState state, boolean hasBroadcaster)
    {
        if(state.isErrorState() || state == BroadcastState.NO_SERVER || state == BroadcastState.NETWORK_UNAVAILABLE)
        {
            return true;
        }

        if(hasBroadcaster && state == BroadcastState.DISCONNECTED)
        {
            return true;
        }

        return state == BroadcastState.READY && System.currentTimeMillis() - mStartedAt > 60_000;
    }

    private ObjectNode tunerReport()
    {
        ObjectNode wrapper = MAPPER.createObjectNode();
        ArrayNode tuners = wrapper.putArray("tuners");
        StringBuilder signature = new StringBuilder();
        List<DiscoveredTuner> discovered = List.of();

        try
        {
            discovered = mTunerManager.getDiscoveredTunerModel().getDiscoveredTuners();
        }
        catch(Exception e)
        {
            mLog.debug("Unable to read tuners for health report", e);
        }

        for(DiscoveredTuner discoveredTuner: discovered)
        {
            TunerStatus status = discoveredTuner.getTunerStatus();
            ObjectNode node = tuners.addObject();
            node.put("id", text(discoveredTuner.getId()));
            node.put("status", status == null ? "" : status.name());
            node.put("statusLabel", status == null ? "" : status.toString());
            node.put("error", text(discoveredTuner.getErrorMessage()));
            signature.append(discoveredTuner.getId()).append(':').append(status).append(';');

            if(discoveredTuner.hasTuner())
            {
                Tuner tuner = discoveredTuner.getTuner();
                node.put("name", tuner.getPreferredName());
                node.put("locked", tuner.getTunerController().isLockedSampleRate());
                node.put("channelCount", tuner.getChannelSourceManager().getTunerChannelCount());
                node.put("frequencyHz", tuner.getTunerController().getFrequency());
                node.put("frequencyErrorHz", tuner.getTunerController().getMeasuredFrequencyError());
                node.put("frequencyErrorPpm", tuner.getTunerController().getPPMFrequencyError());
            }
            else
            {
                node.put("name", "");
                node.put("locked", false);
                node.put("channelCount", 0);
                node.put("frequencyHz", 0);
                node.put("frequencyErrorHz", 0);
                node.put("frequencyErrorPpm", 0);
            }
        }

        wrapper.put("signature", signature.toString());
        return wrapper;
    }

    private ObjectNode channelReport()
    {
        ObjectNode wrapper = MAPPER.createObjectNode();
        ArrayNode channels = wrapper.putArray("channels");
        StringBuilder signature = new StringBuilder();
        Set<String> seen = new HashSet<>();
        long now = System.currentTimeMillis();
        Set<Channel> processing = new HashSet<>(mChannelProcessingManager.getProcessingChannels());

        for(Channel channel: snapshotChannels())
        {
            if(channel == null || channel.isTrafficChannel())
            {
                continue;
            }

            boolean isProcessing = processing.contains(channel);

            if(!isProcessing && !channel.isAutoStart())
            {
                continue;
            }

            DecoderType decoderType = channel.getDecodeConfiguration() == null ? null :
                channel.getDecodeConfiguration().getDecoderType();
            String key = channelKey(channel);
            seen.add(key);

            ProcessingChain chain = mChannelProcessingManager.getProcessingChain(channel);
            List<State> states = new ArrayList<>();
            boolean overflow = false;

            if(chain != null && chain.getChannelState() != null)
            {
                overflow = chain.getChannelState().isOverflow();

                for(ChannelMetadata channelMetadata: chain.getChannelState().getChannelMetadata())
                {
                    ChannelStateIdentifier state = channelMetadata.getChannelStateIdentifier();

                    if(state != null && state.getValue() != null)
                    {
                        states.add(state.getValue());
                    }
                }
            }

            boolean inControl = states.contains(State.CONTROL);
            boolean trunking = isTrunked(decoderType, inControl, key);

            if(trunking && inControl)
            {
                mLastControlSeen.put(key, now);
            }
            else if(trunking)
            {
                mLastControlSeen.putIfAbsent(key, now);
            }

            long sinceControl = 0;
            boolean controlLost = false;

            if(trunking)
            {
                long last = mLastControlSeen.getOrDefault(key, now);
                sinceControl = inControl ? 0 : Math.max(0, (now - last) / 1000);
                controlLost = !inControl && now - last >= CONTROL_LOST_AFTER_MS;
            }

            boolean noTuner = decoderType != null && TRUNKING_DECODERS.contains(decoderType) && !isProcessing &&
                now - mStartedAt > CONTROL_LOST_AFTER_MS;
            ObjectNode node = channels.addObject();
            node.put("name", text(channel.getName()));
            node.put("system", text(channel.getSystem()));
            node.put("site", text(channel.getSite()));
            node.put("decoder", decoderType == null ? "" : decoderType.getDisplayString());
            node.put("trunking", trunking);
            node.put("processing", isProcessing);
            node.put("state", primaryState(states));
            ArrayNode stateNames = node.putArray("states");

            for(State state: states)
            {
                stateNames.add(state.name());
            }

            ArrayNode frequencies = node.putArray("frequencies");

            try
            {
                for(Long frequency: channel.getFrequencyList())
                {
                    if(frequency != null)
                    {
                        frequencies.add(frequency);
                    }
                }
            }
            catch(Exception e)
            {
                //The frequency list can change while it's read
            }

            node.put("secondsSinceControl", sinceControl);
            node.put("controlLost", controlLost);
            node.put("noTuner", noTuner);
            node.put("overflow", overflow);

            if(controlLost || noTuner)
            {
                signature.append(key).append(":lost=").append(controlLost).append(",noTuner=").append(noTuner)
                    .append(';');
            }
        }

        mLastControlSeen.keySet().retainAll(seen);
        wrapper.put("signature", signature.toString());
        return wrapper;
    }

    private static String primaryState(List<State> states)
    {
        if(states.contains(State.CONTROL))
        {
            return State.CONTROL.name();
        }

        return states.isEmpty() ? "" : states.get(0).name();
    }

    /**
     * A channel is trunked once it has locked onto a control channel during this run.  Conventional DMR, P25 and
     * NXDN channels never do, so they never report a lost control channel.
     */
    private boolean isTrunked(DecoderType decoderType, boolean inControl, String key)
    {
        if(decoderType == null || !TRUNKING_DECODERS.contains(decoderType))
        {
            return false;
        }

        if(inControl)
        {
            mKnownTrunked.add(key);
        }

        return mKnownTrunked.contains(key);
    }

    private static String channelKey(Channel channel)
    {
        return text(channel.getSystem()) + "\u0000" + text(channel.getSite()) + "\u0000" + text(channel.getName());
    }

    private static String text(String value)
    {
        return value == null ? "" : value;
    }

    /**
     * Site or upload key without surrounding whitespace, as the Core stream sends it, so a pasted key with a trailing
     * space shares the Core stream's socket and is accepted by the server.
     */
    private static String siteKey(String value)
    {
        return text(value).trim();
    }

    /**
     * Thinline Radio server base URL for a stream host, without the call upload path or a trailing slash.
     * @return base URL or null if the host isn't a valid http or https URL.
     */
    static String serverUrl(String host)
    {
        if(host == null || host.isBlank())
        {
            return null;
        }

        String trimmed = host.trim();

        if(trimmed.endsWith(CALL_UPLOAD_PATH))
        {
            trimmed = trimmed.substring(0, trimmed.length() - CALL_UPLOAD_PATH.length());
        }

        while(trimmed.endsWith("/"))
        {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }

        if(!trimmed.startsWith("https://") && !trimmed.startsWith("http://"))
        {
            return null;
        }

        try
        {
            return URI.create(trimmed).getHost() == null ? null : trimmed;
        }
        catch(IllegalArgumentException e)
        {
            return null;
        }
    }

    /**
     * Websocket URL for a Thinline Radio server base URL.
     */
    static String socketUrl(String server)
    {
        if(server.startsWith("https://"))
        {
            return "wss://" + server.substring("https://".length()) + SOCKET_PATH;
        }

        return "ws://" + server.substring("http://".length()) + SOCKET_PATH;
    }

    private List<ConfiguredBroadcast> snapshotBroadcasts()
    {
        try
        {
            return new ArrayList<>(mBroadcastModel.getConfiguredBroadcasts());
        }
        catch(Exception e)
        {
            mLog.debug("Unable to snapshot stream configurations", e);
            return List.of();
        }
    }

    private List<Channel> snapshotChannels()
    {
        try
        {
            return new ArrayList<>(mChannelModel.getChannels());
        }
        catch(Exception e)
        {
            mLog.debug("Unable to snapshot channels", e);
            return List.of();
        }
    }
}
