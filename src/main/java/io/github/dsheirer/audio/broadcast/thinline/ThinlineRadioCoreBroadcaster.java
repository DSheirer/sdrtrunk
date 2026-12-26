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
import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.alias.id.broadcast.BroadcastChannel;
import io.github.dsheirer.audio.broadcast.AbstractAudioBroadcaster;
import io.github.dsheirer.audio.broadcast.AudioRecording;
import io.github.dsheirer.audio.broadcast.BroadcastEvent;
import io.github.dsheirer.audio.broadcast.BroadcastState;
import io.github.dsheirer.audio.broadcast.activity.StreamStatus;
import io.github.dsheirer.audio.broadcast.rdioscanner.FormField;
import io.github.dsheirer.audio.broadcast.rdioscanner.RdioScannerBuilder;
import io.github.dsheirer.database.IdentifierRecord;
import io.github.dsheirer.database.call.CallRecord;
import io.github.dsheirer.database.call.CallState;
import io.github.dsheirer.database.call.PatchedTalkgroup;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.configuration.ConfigurationLongIdentifier;
import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.patch.PatchGroup;
import io.github.dsheirer.identifier.patch.PatchGroupIdentifier;
import io.github.dsheirer.identifier.radio.RadioIdentifier;
import io.github.dsheirer.gui.playlist.radioreference.RadioReferenceDecoder;
import io.github.dsheirer.identifier.talkgroup.LTRTalkgroup;
import io.github.dsheirer.identifier.talkgroup.TalkgroupIdentifier;
import io.github.dsheirer.identifier.talkgroup.UnknownTalkgroupIdentifier;
import io.github.dsheirer.module.decode.am.AMTalkgroup;
import io.github.dsheirer.module.decode.dmr.identifier.DMRRadio;
import io.github.dsheirer.module.decode.dmr.identifier.DMRTalkgroup;
import io.github.dsheirer.module.decode.dpmr.identifier.DPMRRadioIdentifier;
import io.github.dsheirer.module.decode.dpmr.identifier.DPMRTalkgroupIdentifier;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSRadio;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSTalkgroup;
import io.github.dsheirer.module.decode.fleetsync2.identifier.FleetsyncIdentifier;
import io.github.dsheirer.module.decode.ltrnet.identifier.LtrNetRadioIdentifier;
import io.github.dsheirer.module.decode.moto.identifier.MotorolaTypeIIRadioIdentifier;
import io.github.dsheirer.module.decode.moto.identifier.MotorolaTypeIITalkgroup;
import io.github.dsheirer.module.decode.mpt1327.identifier.MPT1327Talkgroup;
import io.github.dsheirer.module.decode.nbfm.NBFMTalkgroup;
import io.github.dsheirer.module.decode.nxdn.identifier.NXDNRadioIdentifier;
import io.github.dsheirer.module.decode.nxdn.identifier.NXDNTalkgroupIdentifier;
import io.github.dsheirer.module.decode.p25.identifier.patch.APCO25PatchGroup;
import io.github.dsheirer.module.decode.p25.identifier.radio.APCO25RadioIdentifier;
import io.github.dsheirer.module.decode.p25.identifier.talkgroup.APCO25Talkgroup;
import io.github.dsheirer.module.decode.passport.identifier.PassportRadioId;
import io.github.dsheirer.module.decode.passport.identifier.PassportTalkgroup;
import io.github.dsheirer.module.decode.tetra.identifier.TetraRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.identifier.TetraTalkgroupIdentifier;
import io.github.dsheirer.module.decode.ysf.identifier.YSFDigitalGroupIdentifier;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.util.ThreadPool;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Holds a finished recording until Thinline Radio asks this site to upload it.
 */
public class ThinlineRadioCoreBroadcaster extends AbstractAudioBroadcaster<ThinlineRadioCoreConfiguration> implements io.github.dsheirer.audio.broadcast.CoreCallListener
{
    private static final Logger mLog = LoggerFactory.getLogger(ThinlineRadioCoreBroadcaster.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String CALL_UPLOAD_PATH = "/api/call-upload";
    private static final long MAINTENANCE_INTERVAL_SECONDS = 5;
    //A finished call can reach Core before its recording.  Cancel the start only after the recording has had time
    //to arrive.
    private static final long RECORDING_GRACE_MS = 10_000;
    private static final Map<String, ThinlineRadioCoreBroadcaster> BY_RECORDING = new ConcurrentHashMap<>();
    private static final java.util.Set<ThinlineRadioCoreBroadcaster> LIVE = ConcurrentHashMap.newKeySet();
    private static final AtomicLong SEQUENCE = new AtomicLong();

    private final AliasModel mAliasModel;
    // Both attempts together stay under the server's 15 second wait for a requested upload.
    private static final int UPLOAD_ATTEMPTS = 2;
    private static final Duration UPLOAD_TIMEOUT = Duration.ofSeconds(6);

    private final HttpClient mHttpClient = newHttpClient();
    private final Map<Long, Started> mStarted = new ConcurrentHashMap<>();
    private final AtomicBoolean mHealth = new AtomicBoolean();
    private final Map<String, Held> mHeld = new ConcurrentHashMap<>();
    private final AtomicBoolean mRunning = new AtomicBoolean();
    private final AtomicBoolean mStopped = new AtomicBoolean();
    //Orders the streams that share a socket, so only one of them answers a command for a recording none of them hold
    private final long mSequence = SEQUENCE.incrementAndGet();
    //Each stream registers its own listeners, since the socket keeps a listener only once and removes it on close
    private final Consumer<JsonNode> mOnCommand = this::dispatchCommand;
    private final Runnable mOnReady = this::announce;
    private final Runnable mOnClosed = this::disconnected;
    private final ThinlineRadioEndpoint mEndpoint = new ThinlineRadioEndpoint(mOnCommand, mOnReady, mOnClosed);
    private volatile String mServer;
    private ScheduledFuture<?> mMaintenance;

    /**
     * Recording ID sent in call.started, and the call details needed to match the recording or cancel the start.
     */
    private static final class Started
    {
        private final String recordingId;
        private final String talkgroup;
        private final String radioId;
        private final long frequency;
        private final int timeslot;
        private final long start;
        private final String patches;
        private volatile long completedAt;

        private Started(String recordingId, String talkgroup, String radioId, long frequency, int timeslot, long start,
                        String patches)
        {
            this.recordingId = recordingId;
            this.talkgroup = talkgroup;
            this.radioId = radioId;
            this.frequency = frequency;
            this.timeslot = timeslot;
            this.start = start;
            this.patches = patches;
        }
    }

    private enum Stage
    {
        HELD,
        UPLOADING,
        DONE
    }

    private static final class Held
    {
        private final AudioRecording recording;
        private final String talkgroup;
        private final String radioId;
        private final long frequency;
        private final String patches;
        private final int quality;
        private final int frames;
        private volatile Stage stage = Stage.HELD;

        private Held(AudioRecording recording, String talkgroup, String radioId, long frequency, String patches)
        {
            this.recording = recording;
            this.talkgroup = talkgroup;
            this.radioId = radioId;
            this.frequency = frequency;
            this.patches = patches;
            //Voice quality lived on the live audio segment.  The recording does not keep that segment, so quality is
            //left out of call.ready unless a later API puts it on the call record.
            this.quality = -1;
            this.frames = 0;
        }
    }

    public ThinlineRadioCoreBroadcaster(ThinlineRadioCoreConfiguration configuration, AliasModel aliasModel)
    {
        super(configuration);
        mAliasModel = aliasModel;
    }

    @Override
    public void start()
    {
        if(mStopped.get())
        {
            return;
        }
        mServer = ThinlineRadioHealthReporter.serverUrl(getBroadcastConfiguration().getHost());
        if(siteKey().isBlank() || mServer == null)
        {
            mRunning.set(false);
            setBroadcastState(BroadcastState.CONFIGURATION_ERROR);
            return;
        }
        mRunning.set(true);
        LIVE.add(this);
        if(mHealth.compareAndSet(false, true))
        {
            ThinlineRadioHealthReporter.acquire();
        }
        setBroadcastState(BroadcastState.CONNECTING);
        connect();
        mMaintenance = ThreadPool.SCHEDULED.scheduleAtFixedRate(this::maintain, MAINTENANCE_INTERVAL_SECONDS,
            MAINTENANCE_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    @Override
    public void stop()
    {
        if(!mStopped.compareAndSet(false, true))
        {
            return;
        }
        mRunning.set(false);
        LIVE.remove(this);
        if(mHealth.compareAndSet(true, false))
        {
            ThinlineRadioHealthReporter.release();
        }
        if(mMaintenance != null)
        {
            mMaintenance.cancel(false);
            mMaintenance = null;
        }
        for(Started started: List.copyOf(mStarted.values()))
        {
            BY_RECORDING.remove(started.recordingId);
            sendCancelled(started);
        }
        mStarted.clear();
        //The server can't ask a stopped stream for its copies, so it gets no more commands for them and each held
        //recording is uploaded instead, so a call heard only here isn't lost
        List<String> pending = List.copyOf(mHeld.keySet());
        pending.forEach(BY_RECORDING::remove);
        sendBye();
        mEndpoint.close();
        setBroadcastState(BroadcastState.DISCONNECTED);
        if(!pending.isEmpty())
        {
            // Uploading here used to run on the window thread. Switching the stream calls stop() from
            // that thread, and each held file is a blocking HTTP post, so the window froze and died.
            ThreadPool.CACHED.submit(() -> {
                for(String recordingId: pending)
                {
                    upload(recordingId);
                }
                //Uploads that failed are released rather than held by a stopped stream
                for(String recordingId: pending)
                {
                    Held held = mHeld.get(recordingId);
                    if(held != null)
                    {
                        release(recordingId, held, false);
                    }
                }
            });
        }
    }

    @Override
    public void dispose()
    {
        stop();
    }

    @Override
    public int getAudioQueueSize()
    {
        return mHeld.size();
    }

    /**
     * A live call snapshot.  The first snapshot of a call this stream serves is announced.  A completed call is left
     * announced until its recording arrives, or until the grace period ends.
     */
    public void callUpdated(CallRecord call)
    {
        if(!mRunning.get() || call == null || call.getCallKey() == 0)
        {
            return;
        }

        Started started = mStarted.get(call.getCallKey());

        if(started == null)
        {
            if(call.getCallState() != CallState.ACTIVE || !streamsHere(call))
            {
                return;
            }

            String recordingId = UUID.randomUUID().toString();
            started = new Started(recordingId, talkgroup(call), radioId(call), call.getFrequency(), call.getTimeslot(),
                call.getStartTime(), patches(call));
            mStarted.put(call.getCallKey(), started);
            BY_RECORDING.put(recordingId, this);
            connect();

            if(mEndpoint.isReady())
            {
                mEndpoint.send(baseReport("call.started", started));
            }

            return;
        }

        if(!call.isActive() && started.completedAt == 0)
        {
            started.completedAt = System.currentTimeMillis();
        }
    }

    @Override
    public void receive(AudioRecording audioRecording)
    {
        if(audioRecording == null)
        {
            return;
        }

        if(!mRunning.get())
        {
            audioRecording.release(this);
            return;
        }

        String talkgroup = talkgroup(audioRecording.getIdentifierCollection());
        long frequency = frequency(audioRecording.getIdentifierCollection());
        Started started = claim(audioRecording.getStartTime(), frequency, audioRecording.getIdentifierCollection());
        String recordingId;
        if(started != null && started.talkgroup.equals(talkgroup))
        {
            recordingId = started.recordingId;
        }
        else
        {
            //A patch group streamed as its patched talkgroups makes one recording per talkgroup, none of them the
            //talkgroup announced in call.started, so that call is cancelled and each recording gets its own ID
            if(started != null)
            {
                BY_RECORDING.remove(started.recordingId);
                sendCancelled(started);
            }
            recordingId = UUID.randomUUID().toString();
        }

        String radioId = radioId(audioRecording.getIdentifierCollection());
        String patches = patches(audioRecording.getIdentifierCollection());
        Held held = new Held(audioRecording, talkgroup, radioId, frequency, patches);
        mHeld.put(recordingId, held);
        BY_RECORDING.put(recordingId, this);
        connect();

        if(!mEndpoint.isReady())
        {
            audioRecording.setStatus(this, StreamStatus.PENDING,
                "Waiting for Thinline Radio to connect (" + getBroadcastState() + ")");
            return;
        }

        audioRecording.setStatus(this, StreamStatus.PENDING, null);
        mEndpoint.send(readyReport(recordingId, held));
    }

    private ObjectNode readyReport(String recordingId, Held held)
    {
        ObjectNode body = MAPPER.createObjectNode();
        body.put("type", "call.ready");
        body.put("recordingId", recordingId);
        body.put("system", getBroadcastConfiguration().getSystemID());
        body.put("talkgroup", parseInt(held.talkgroup));
        body.put("radioId", parseInt(held.radioId));
        body.put("frequency", held.frequency);
        body.put("start", held.recording.getStartTime());
        body.put("duration", held.recording.getRecordingLength());
        body.set("patches", patchArray(held.patches));
        if(held.quality >= 0)
        {
            body.put("quality", held.quality);
            body.put("frames", held.frames);
        }
        return body;
    }

    private void connect()
    {
        String server = mServer;
        if(server != null)
        {
            mEndpoint.ensure(ThinlineRadioHealthReporter.socketUrl(server), siteKey());
        }
    }

    /**
     * The socket dropped.  Held recordings stay held: they're announced again when the socket reconnects, so the
     * server can still ask for them, and they age out if it never does.
     */
    private void disconnected()
    {
        if(mRunning.get())
        {
            setBroadcastState(BroadcastState.CONNECTING);
        }
    }

    /**
     * Reconnects a dropped socket without waiting for the next call, and releases held recordings older than the
     * maximum recording age that the server never asked for.
     */
    void maintain()
    {
        try
        {
            if(!mRunning.get())
            {
                return;
            }

            if(!mEndpoint.isReady())
            {
                connect();
            }

            long now = System.currentTimeMillis();
            long oldest = now - getBroadcastConfiguration().getMaximumRecordingAge();
            for(Map.Entry<String, Held> entry: List.copyOf(mHeld.entrySet()))
            {
                if(entry.getValue().recording.getStartTime() < oldest)
                {
                    release(entry.getKey(), entry.getValue(), true);
                }
            }

            for(Map.Entry<Long, Started> entry: List.copyOf(mStarted.entrySet()))
            {
                Started started = entry.getValue();
                if(startExpired(started.start, started.completedAt, now, getBroadcastConfiguration().getMaximumRecordingAge()) &&
                    mStarted.remove(entry.getKey(), started))
                {
                    BY_RECORDING.remove(started.recordingId);
                    sendCancelled(started);
                }
            }
        }
        catch(Throwable t)
        {
            mLog.warn("Thinline Radio Core maintenance failed", t);
        }
    }

    /**
     * A started call whose recording never arrived is cancelled once the recording has had time to arrive after the
     * call ended, or once it is older than the maximum recording age in case the call is never seen to end.  Until
     * then the server holds the talkgroup for it.
     */
    static boolean startExpired(long start, long completedAt, long now, long maximumAgeMs)
    {
        if(completedAt > 0 && now - completedAt >= RECORDING_GRACE_MS)
        {
            return true;
        }
        return start > 0 && maximumAgeMs > 0 && now - start >= maximumAgeMs;
    }

    /**
     * Stops holding a recording that wasn't uploaded and deletes its temporary file.
     * @param tellServer to send call.cancelled so the server asks another site's copy
     */
    private void release(String recordingId, Held held, boolean tellServer)
    {
        synchronized(held)
        {
            if(held.stage != Stage.HELD)
            {
                return;
            }
            held.stage = Stage.DONE;
        }
        mHeld.remove(recordingId);
        BY_RECORDING.remove(recordingId);
        // Final statuses also release the recording for deletion.
        if(tellServer)
        {
            held.recording.setStatus(this, StreamStatus.AGED_OFF, "Aged off without an upload request");
            ObjectNode cancelled = readyReport(recordingId, held);
            cancelled.put("type", "call.cancelled");
            mEndpoint.send(cancelled);
        }
        else
        {
            held.recording.setStatus(this, StreamStatus.DUPLICATE, "Thinline Radio kept another copy of this call");
        }
    }

    private void announce()
    {
        if(!mRunning.get())
        {
            return;
        }
        setBroadcastState(BroadcastState.CONNECTED);
        ObjectNode hello = MAPPER.createObjectNode();
        hello.put("type", "core.hello");
        hello.put("system", getBroadcastConfiguration().getSystemID());
        mEndpoint.send(hello);
        for(Started started: mStarted.values())
        {
            mEndpoint.send(baseReport("call.started", started));
        }
        for(Map.Entry<String, Held> entry: mHeld.entrySet())
        {
            if(entry.getValue().stage == Stage.HELD)
            {
                mEndpoint.send(readyReport(entry.getKey(), entry.getValue()));
            }
        }
    }

    private void sendBye()
    {
        ObjectNode bye = MAPPER.createObjectNode();
        bye.put("type", "core.bye");
        bye.put("system", getBroadcastConfiguration().getSystemID());
        mEndpoint.send(bye);
    }

    /**
     * Sends call.cancelled with the call's talkgroup and start, which the server needs to find the call.
     */
    private void sendCancelled(Started started)
    {
        mEndpoint.send(baseReport("call.cancelled", started));
    }

    /**
     * Command from the server on this stream's socket, which other streams with the same server and site key share.
     * The stream holding the recording answers it; a command for a recording no stream holds is answered once, by
     * the first of the streams on this socket.
     */
    private void dispatchCommand(JsonNode command)
    {
        String name = command.path("command").asText("");
        if(!"uploadCall".equals(name) && !"discardCall".equals(name))
        {
            return;
        }

        String recordingId = command.path("recordingId").asText("");
        ThinlineRadioCoreBroadcaster owner = BY_RECORDING.get(recordingId);
        if(owner == this)
        {
            onCommand(command);
        }
        else if(owner == null && answersForSocket())
        {
            reply(command, false, "Recording is not held");
        }
    }

    /**
     * True if this is the first running stream on its server and site key.
     */
    private boolean answersForSocket()
    {
        if(!mRunning.get())
        {
            return false;
        }
        for(ThinlineRadioCoreBroadcaster other: LIVE)
        {
            if(other.mSequence < mSequence && other.mRunning.get() && sameSocket(other))
            {
                return false;
            }
        }
        return true;
    }

    private boolean sameSocket(ThinlineRadioCoreBroadcaster other)
    {
        return java.util.Objects.equals(mServer, other.mServer) && siteKey().equals(other.siteKey());
    }

    private void reply(JsonNode command, boolean ok, String error)
    {
        ObjectNode result = MAPPER.createObjectNode();
        result.put("type", "result");
        result.put("id", command.path("id").asText(""));
        result.put("ok", ok);
        result.put("error", error);
        mEndpoint.send(result);
    }

    private void onCommand(JsonNode command)
    {
        String name = command.path("command").asText("");
        String recordingId = command.path("recordingId").asText("");
        boolean ok = false;
        String error = "";
        if("uploadCall".equals(name))
        {
            ok = mHeld.containsKey(recordingId);
            if(ok)
            {
                ThreadPool.CACHED.submit(() -> upload(recordingId));
            }
            else
            {
                error = "Recording is not held";
            }
        }
        else if("discardCall".equals(name))
        {
            ok = discard(recordingId);
            if(!ok)
            {
                error = "Recording is not held";
            }
        }
        else
        {
            return;
        }

        reply(command, ok, error);
    }

    private boolean discard(String recordingId)
    {
        Held held = mHeld.get(recordingId);
        if(held == null)
        {
            BY_RECORDING.remove(recordingId);
            return false;
        }
        release(recordingId, held, false);
        return true;
    }

    private void upload(String recordingId)
    {
        Held held = mHeld.get(recordingId);
        if(held == null)
        {
            return;
        }
        synchronized(held)
        {
            if(held.stage != Stage.HELD)
            {
                return;
            }
            held.stage = Stage.UPLOADING;
        }
        held.recording.setStatus(this, StreamStatus.UPLOADING, null);

        byte[] audio = null;
        try
        {
            audio = Files.readAllBytes(held.recording.getPath());
        }
        catch(Exception e)
        {
            mLog.warn("Thinline Radio Core upload failed: {}", e.toString());
        }

        for(int attempt = 1; audio != null && attempt <= UPLOAD_ATTEMPTS; attempt++)
        {
            // A pooled connection the network silently dropped hangs until the timeout, so the
            // retry goes out on a new connection.
            HttpClient client = attempt == 1 ? mHttpClient : newHttpClient();
            try
            {
                HttpResponse<String> response = client.send(uploadRequest(recordingId, held, audio),
                    HttpResponse.BodyHandlers.ofString());
                if(response.statusCode() == 200 && response.body() != null &&
                    response.body().contains("Call imported successfully."))
                {
                    incrementStreamedAudioCount();
                    broadcast(new BroadcastEvent(this, BroadcastEvent.Event.BROADCASTER_STREAMED_COUNT_CHANGE));
                    finish(recordingId, held);
                    return;
                }

                mLog.warn("Thinline Radio Core upload failed [{}] {}", response.statusCode(), response.body());
                if(response.statusCode() < 500)
                {
                    break;
                }
            }
            catch(InterruptedException e)
            {
                Thread.currentThread().interrupt();
                break;
            }
            catch(Exception e)
            {
                mLog.warn("Thinline Radio Core upload failed (attempt {} of {}): {}", attempt, UPLOAD_ATTEMPTS,
                    e.toString());
            }
            finally
            {
                if(client != mHttpClient)
                {
                    client.close();
                }
            }
        }

        incrementErrorAudioCount();
        broadcast(new BroadcastEvent(this, BroadcastEvent.Event.BROADCASTER_ERROR_COUNT_CHANGE));
        held.stage = Stage.HELD;
        // PENDING (not ERROR): a final status would release the recording file while Core still holds it.
        held.recording.setStatus(this, StreamStatus.PENDING, "Upload failed - waiting for Thinline Radio");
        sendUploadFailed(recordingId);
    }

    private HttpRequest uploadRequest(String recordingId, Held held, byte[] audio)
    {
        RdioScannerBuilder body = new RdioScannerBuilder();
        body.addPart(FormField.KEY, siteKey())
            .addPart(FormField.SYSTEM, getBroadcastConfiguration().getSystemID())
            .addPart(FormField.TALKGROUP_ID, held.talkgroup)
            .addPart(FormField.SOURCE, held.radioId)
            .addPart(FormField.FREQUENCY, held.frequency)
            //Milliseconds: Thinline Radio reads 13 or more digits as milliseconds, and Core matches the copies from
            //each site by start time to the millisecond
            .addPart(FormField.DATE_TIME, String.valueOf(held.recording.getStartTime()))
            .addPart(FormField.DURATION, String.valueOf(held.recording.getRecordingLength()))
            .addPart(FormField.RECORDING_ID, recordingId)
            .addPart(FormField.PATCHES, held.patches)
            .addAudioName(held.recording.getPath().getFileName().toString())
            .addFile(audio);

        return HttpRequest.newBuilder()
            .uri(URI.create(mServer + CALL_UPLOAD_PATH))
            .header("Content-Type", "multipart/form-data; boundary=" + body.getBoundary())
            .header("User-Agent", "sdrtrunk")
            .timeout(UPLOAD_TIMEOUT)
            .POST(body.build())
            .build();
    }

    private static HttpClient newHttpClient()
    {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    /**
     * Tells the server this site could not upload the recording, so it asks another site's copy.
     */
    private void sendUploadFailed(String recordingId)
    {
        if(!mEndpoint.isReady())
        {
            return;
        }
        ObjectNode body = MAPPER.createObjectNode();
        body.put("type", "call.uploadFailed");
        body.put("recordingId", recordingId);
        body.put("system", getBroadcastConfiguration().getSystemID());
        mEndpoint.send(body);
    }

    private void finish(String recordingId, Held held)
    {
        held.stage = Stage.DONE;
        mHeld.remove(recordingId);
        BY_RECORDING.remove(recordingId);
        // SENT is final and releases the recording for deletion.
        held.recording.setStatus(this, StreamStatus.SENT, null);
    }

    private ObjectNode baseReport(String type, Started started)
    {
        ObjectNode body = MAPPER.createObjectNode();
        body.put("type", type);
        body.put("recordingId", started.recordingId);
        body.put("system", getBroadcastConfiguration().getSystemID());
        body.put("talkgroup", parseInt(started.talkgroup));
        body.put("radioId", parseInt(started.radioId));
        body.put("frequency", started.frequency);
        body.put("start", started.start);
        body.put("duration", 0);
        body.set("patches", patchArray(started.patches));
        return body;
    }

    /**
     * The announced call this recording belongs to, or null.  The source audio segment is not kept on the recording,
     * so the match is the call start and the frequency.
     */
    private Started claim(long start, long frequency, IdentifierCollection identifiers)
    {
        int timeslot = identifiers == null ? 0 : identifiers.getTimeslot();

        for(Map.Entry<Long, Started> entry: mStarted.entrySet())
        {
            Started started = entry.getValue();

            if(started.start == start && started.frequency == frequency &&
                (timeslot == 0 || started.timeslot == timeslot) && mStarted.remove(entry.getKey(), started))
            {
                return started;
            }
        }

        return null;
    }

    private ArrayNode patchArray(String patches)
    {
        ArrayNode array = MAPPER.createArrayNode();
        if(patches == null || patches.isBlank() || "[]".equals(patches))
        {
            return array;
        }
        String trimmed = patches.trim();
        if(trimmed.startsWith("["))
        {
            trimmed = trimmed.substring(1);
        }
        if(trimmed.endsWith("]"))
        {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        for(String part: trimmed.split(","))
        {
            int value = parseInt(part.trim());
            if(value > 0)
            {
                array.add(value);
            }
        }
        return array;
    }

    /**
     * True when an alias of this call streams to this Core configuration.
     */
    private boolean streamsHere(CallRecord call)
    {
        String stream = getBroadcastConfiguration().getName();

        if(mAliasModel == null || stream == null || stream.isBlank() || call.getAliasList() == null)
        {
            return false;
        }

        AliasList aliasList = mAliasModel.getAliasList(call.getAliasList());

        if(aliasList == null)
        {
            return false;
        }

        MutableIdentifierCollection identifiers = new MutableIdentifierCollection(call.getTimeslot());
        Identifier to = toIdentifier(call);

        if(to != null)
        {
            identifiers.update(to);
        }

        if(call.getFromValue() != null && call.getFromValue() > 0)
        {
            Identifier from = fromIdentifier(call);

            if(from != null)
            {
                identifiers.update(from);
            }
        }

        for(PatchedTalkgroup patched: call.getPatchedTalkgroups())
        {
            identifiers.update(talkgroupIdentifier(protocol(call), (int) patched.value(), Role.TO));
        }

        for(BroadcastChannel channel: aliasList.getBroadcastChannels(identifiers))
        {
            if(channel.getChannelName() != null && channel.getChannelName().equals(stream))
            {
                return true;
            }
        }

        return false;
    }

    private String talkgroup(CallRecord call)
    {
        if(call.getToValue() == null || call.getToValue() <= 0)
        {
            return "0";
        }

        Identifier identifier = toIdentifier(call);

        if(mAliasModel != null && identifier != null && call.getAliasList() != null)
        {
            AliasList aliasList = mAliasModel.getAliasList(call.getAliasList());

            if(aliasList != null)
            {
                for(Alias alias: aliasList.getAliases(identifier))
                {
                    if(alias != null && alias.getStreamTalkgroupAlias() != null)
                    {
                        return String.valueOf(alias.getStreamTalkgroupAlias().getValue());
                    }
                }
            }
        }

        int value = call.getToValue().intValue();

        if(call.isToTalkgroup())
        {
            return String.valueOf(RadioReferenceDecoder.convertToRadioReferenceTalkgroup(value, protocol(call)));
        }

        return String.valueOf(value);
    }

    private static String radioId(CallRecord call)
    {
        return call.getFromValue() == null ? "0" : String.valueOf(call.getFromValue());
    }

    private static String patches(CallRecord call)
    {
        if(!IdentifierRecord.FORM_PATCH_GROUP.equals(call.getToForm()) && call.getPatchedTalkgroups().isEmpty())
        {
            return "[]";
        }

        StringBuilder builder = new StringBuilder();
        builder.append("[");

        if(call.getToValue() != null)
        {
            builder.append(call.getToValue());
        }

        for(PatchedTalkgroup patched: call.getPatchedTalkgroups())
        {
            builder.append(",").append(patched.value());
        }

        builder.append("]");
        return builder.toString();
    }

    private static Protocol protocol(CallRecord call)
    {
        if(call.getProtocol() == null)
        {
            return Protocol.UNKNOWN;
        }

        try
        {
            Protocol protocol = Protocol.valueOf(call.getProtocol());
            return protocol == Protocol.APCO25_PHASE2 ? Protocol.APCO25 : protocol;
        }
        catch(IllegalArgumentException e)
        {
            return Protocol.UNKNOWN;
        }
    }

    private static Identifier toIdentifier(CallRecord call)
    {
        if(call.getToValue() == null || call.getToValue() <= 0)
        {
            return null;
        }

        int value = call.getToValue().intValue();
        Protocol protocol = protocol(call);

        if(call.isToRadio())
        {
            return radioIdentifier(protocol, value, Role.TO);
        }

        if(IdentifierRecord.FORM_PATCH_GROUP.equals(call.getToForm()))
        {
            TalkgroupIdentifier patch = talkgroupIdentifier(protocol, value, Role.TO);
            PatchGroup group = new PatchGroup(patch);

            for(PatchedTalkgroup patched: call.getPatchedTalkgroups())
            {
                group.addPatchedTalkgroup(talkgroupIdentifier(protocol, (int) patched.value(), Role.TO));
            }

            return protocol == Protocol.APCO25 ? APCO25PatchGroup.create(group) : new PatchGroupIdentifier(group) {
                @Override
                public Protocol getProtocol()
                {
                    return protocol;
                }
            };
        }

        return talkgroupIdentifier(protocol, value, Role.TO);
    }

    private static Identifier fromIdentifier(CallRecord call)
    {
        int value = call.getFromValue().intValue();
        Protocol protocol = protocol(call);

        if(IdentifierRecord.FORM_TALKGROUP.equals(call.getFromForm()))
        {
            return talkgroupIdentifier(protocol, value, Role.FROM);
        }

        return radioIdentifier(protocol, value, Role.FROM);
    }

    private static TalkgroupIdentifier talkgroupIdentifier(Protocol protocol, int value, Role role)
    {
        return switch(protocol)
        {
            case APCO25, APCO25_PHASE2 -> new APCO25Talkgroup(value, role);
            case DMR -> new DMRTalkgroup(value, role);
            case DPMR -> new DPMRTalkgroupIdentifier(value, role);
            case EDACS -> new EDACSTalkgroup(value);
            case FLEETSYNC -> new FleetsyncIdentifier(value, role);
            case LTR -> new LTRTalkgroup(value, role);
            case LTR_NET -> new LtrNetRadioIdentifier(value, role);
            case MOTOROLA_TYPE_II -> new MotorolaTypeIITalkgroup(value);
            case MPT1327 -> new MPT1327Talkgroup(value, role);
            case NBFM -> new NBFMTalkgroup(value);
            case NXDN -> new NXDNTalkgroupIdentifier(value, role);
            case PASSPORT -> new PassportTalkgroup(value);
            case TETRA -> new TetraTalkgroupIdentifier(value, 0, 0, role);
            case YSF -> new YSFDigitalGroupIdentifier(value, role);
            case AM -> new AMTalkgroup(value);
            default -> UnknownTalkgroupIdentifier.create(value);
        };
    }

    private static Identifier radioIdentifier(Protocol protocol, int value, Role role)
    {
        return switch(protocol)
        {
            case APCO25, APCO25_PHASE2 -> new APCO25RadioIdentifier(value, role);
            case DMR -> new DMRRadio(value, role);
            case DPMR -> new DPMRRadioIdentifier(value, role);
            case EDACS -> new EDACSRadio(value, role);
            case MOTOROLA_TYPE_II -> new MotorolaTypeIIRadioIdentifier(value, role);
            case NXDN -> new NXDNRadioIdentifier(value, role);
            case PASSPORT -> new PassportRadioId(value);
            case TETRA -> new TetraRadioIdentifier(value, 0, 0, role);
            case LTR_NET -> new LtrNetRadioIdentifier(value, role);
            default -> radioIdentifierFallback(protocol, value, role);
        };
    }

    private static Identifier radioIdentifierFallback(Protocol protocol, int value, Role role)
    {
        if(protocol == Protocol.DPMR)
        {
            return new DPMRTalkgroupIdentifier(value, role);
        }

        return new RadioIdentifier(value, role) {
            @Override
            public Protocol getProtocol()
            {
                return protocol;
            }
        };
    }

    private String talkgroup(IdentifierCollection identifiers)
    {
        if(identifiers == null)
        {
            return "0";
        }
        Identifier identifier = identifiers.getToIdentifier();
        if(identifier == null)
        {
            return "0";
        }
        if(mAliasModel != null)
        {
            AliasList aliasList = mAliasModel.getAliasList(identifiers);
            if(aliasList != null)
            {
                List<Alias> aliases = aliasList.getAliases(identifier);
                Optional<Alias> streamAs = aliases.stream().filter(alias -> alias.getStreamTalkgroupAlias() != null).findFirst();
                if(streamAs.isPresent())
                {
                    return String.valueOf(streamAs.get().getStreamTalkgroupAlias().getValue());
                }
            }
        }
        if(identifier instanceof PatchGroupIdentifier patchGroupIdentifier)
        {
            return patchGroupIdentifier.getValue().getPatchGroup().getValue().toString();
        }
        if(identifier instanceof TalkgroupIdentifier talkgroupIdentifier)
        {
            return String.valueOf(RadioReferenceDecoder.convertToRadioReferenceTalkgroup(
                talkgroupIdentifier.getValue(), talkgroupIdentifier.getProtocol()));
        }
        if(identifier instanceof RadioIdentifier radioIdentifier)
        {
            return radioIdentifier.getValue().toString();
        }
        return "0";
    }

    private static String radioId(IdentifierCollection identifiers)
    {
        if(identifiers == null)
        {
            return "0";
        }
        for(Identifier identifier: identifiers.getIdentifiers(Role.FROM))
        {
            if(identifier instanceof RadioIdentifier radioIdentifier)
            {
                return radioIdentifier.getValue().toString();
            }
        }
        return "0";
    }

    private static long frequency(IdentifierCollection identifiers)
    {
        if(identifiers == null)
        {
            return 0;
        }
        Identifier identifier = identifiers.getIdentifier(IdentifierClass.CONFIGURATION, Form.CHANNEL_FREQUENCY, Role.ANY);
        if(identifier instanceof ConfigurationLongIdentifier configurationLongIdentifier &&
            configurationLongIdentifier.getValue() != null)
        {
            return configurationLongIdentifier.getValue();
        }
        return 0;
    }

    private static String patches(IdentifierCollection identifiers)
    {
        if(identifiers == null || !(identifiers.getToIdentifier() instanceof PatchGroupIdentifier patchGroupIdentifier))
        {
            return "[]";
        }
        PatchGroup patchGroup = patchGroupIdentifier.getValue();
        StringBuilder builder = new StringBuilder();
        builder.append("[").append(patchGroup.getPatchGroup().getValue());
        for(TalkgroupIdentifier patched: patchGroup.getPatchedTalkgroupIdentifiers())
        {
            builder.append(",").append(patched.getValue());
        }
        for(RadioIdentifier patched: patchGroup.getPatchedRadioIdentifiers())
        {
            builder.append(",").append(patched.getValue());
        }
        builder.append("]");
        return builder.toString();
    }

    private static int parseInt(String value)
    {
        try
        {
            return Integer.parseInt(value.trim());
        }
        catch(Exception e)
        {
            return 0;
        }
    }

    private String siteKey()
    {
        String key = getBroadcastConfiguration().getApiKey();
        return key == null ? "" : key.trim();
    }
}
