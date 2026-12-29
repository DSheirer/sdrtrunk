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

package io.github.dsheirer.audio.broadcast.broadcastify;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.dsheirer.alias.id.broadcast.BroadcastChannel;
import io.github.dsheirer.audio.broadcast.AudioRecording;
import io.github.dsheirer.audio.broadcast.BroadcastState;
import io.github.dsheirer.audio.convert.InputAudioFormat;
import io.github.dsheirer.audio.convert.MP3Setting;
import io.github.dsheirer.identifier.IdentifierCollection;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Upload attempts to the Broadcastify Calls API.
 */
public class BroadcastifyCallBroadcasterTest
{
    private static final int MAX_ATTEMPTS = 3;
    private final AtomicInteger mUploadRequests = new AtomicInteger();
    private final AtomicInteger mFileRequests = new AtomicInteger();
    private final AtomicInteger mUploadFailures = new AtomicInteger();
    private final AtomicInteger mFileFailures = new AtomicInteger();
    private HttpServer mServer;
    private Path mAudioFile;
    private BroadcastifyCallBroadcaster mBroadcaster;

    @BeforeEach
    void startServer() throws Exception
    {
        mServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mServer.createContext("/call-upload", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);

            if(body.contains("name=\"test\""))
            {
                respond(exchange, 200, "OK");
            }
            else if(mUploadRequests.incrementAndGet() <= mUploadFailures.get())
            {
                respond(exchange, 503, "Slow down");
            }
            else
            {
                respond(exchange, 200, "0 http://127.0.0.1:" + mServer.getAddress().getPort() + "/upload");
            }
        });
        mServer.createContext("/upload", exchange -> {
            exchange.getRequestBody().readAllBytes();
            int attempt = mFileRequests.incrementAndGet();
            respond(exchange, attempt <= mFileFailures.get() ? 503 : 200, "OK");
        });
        mServer.start();
        mAudioFile = Files.createTempFile("broadcastify-call", ".mp3");
        Files.write(mAudioFile, new byte[]{1, 2, 3});
    }

    @AfterEach
    void stop()
    {
        if(mBroadcaster != null) mBroadcaster.stop();
        if(mServer != null) mServer.stop(0);
        if(mAudioFile != null) mAudioFile.toFile().delete();
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException
    {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        try(OutputStream out = exchange.getResponseBody())
        {
            out.write(bytes);
        }
    }

    private void startBroadcaster()
    {
        BroadcastifyCallConfiguration configuration = new BroadcastifyCallConfiguration();
        configuration.setName("Broadcastify");
        configuration.setSystemID(1234);
        configuration.setApiKey("secret");
        configuration.setHost("http://127.0.0.1:" + mServer.getAddress().getPort() + "/call-upload");
        configuration.setMaximumRecordingAge(60_000);
        configuration.setTestEnabled(false);
        configuration.setHealthReports(false);
        mBroadcaster = new BroadcastifyCallBroadcaster(configuration, InputAudioFormat.SR_8000, MP3Setting.CBR_16,
            null);
        mBroadcaster.start();
        assertEquals(BroadcastState.CONNECTED, mBroadcaster.getBroadcastState());
    }

    private void uploadRecording()
    {
        AudioRecording recording = new AudioRecording(mAudioFile, List.of(new BroadcastChannel("Broadcastify")),
            new IdentifierCollection(), System.currentTimeMillis(), 1000);
        recording.addBroadcaster(mBroadcaster, "Broadcastify");
        mBroadcaster.receive(recording);
    }

    private void awaitUploadOutcome() throws InterruptedException
    {
        long deadline = System.currentTimeMillis() + 15_000;

        while(mBroadcaster.getStreamedAudioCount() == 0 && mBroadcaster.getAudioErrorCount() == 0 &&
            System.currentTimeMillis() < deadline)
        {
            Thread.sleep(25);
        }
    }

    @Test
    void uploadIsRetriedAfter503() throws Exception
    {
        mUploadFailures.set(1);
        mFileFailures.set(1);
        startBroadcaster();
        uploadRecording();
        awaitUploadOutcome();
        assertEquals(1, mBroadcaster.getStreamedAudioCount());
        assertEquals(0, mBroadcaster.getAudioErrorCount());
        assertEquals(2, mUploadRequests.get());
        assertEquals(2, mFileRequests.get());
    }

    @Test
    void uploadRequestStopsRetryingAfterThree503Responses() throws Exception
    {
        mUploadFailures.set(100);
        startBroadcaster();
        uploadRecording();
        awaitUploadOutcome();
        assertEquals(1, mBroadcaster.getAudioErrorCount());
        assertEquals(0, mBroadcaster.getStreamedAudioCount());
        assertEquals(MAX_ATTEMPTS, mUploadRequests.get());
    }
}
