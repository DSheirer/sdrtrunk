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
package io.github.dsheirer.module.decode.tonealert;

import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Writes a heartbeat file for the station alert watchdog every few seconds with the times, in epoch milliseconds,
 * that the application, the JavaFX thread and the station alert channel decoders last ran.  The watchdog restarts
 * the application when any of the times stops advancing.
 *
 * File format, one key=value per line: written, ui, samples.  A value of 0 means it hasn't happened yet.
 */
public final class StationAlertHeartbeat
{
    private static final Logger mLog = LoggerFactory.getLogger(StationAlertHeartbeat.class);
    public static final Path HEARTBEAT_FILE = Path.of(System.getProperty("user.home"), "SDRTrunk",
        "station_alert_heartbeat.txt");
    private static final long INTERVAL_SECONDS = 5;
    private static volatile long sLastSamples;
    private static volatile long sLastUi;
    private static ScheduledExecutorService sExecutor;
    private static boolean sWriteErrorLogged;

    private StationAlertHeartbeat()
    {
    }

    /**
     * Records that a station alert channel decoder processed a sample buffer.
     */
    public static void samplesProcessed()
    {
        sLastSamples = System.currentTimeMillis();
    }

    /**
     * Starts writing the heartbeat file.
     * @param fxThread true to also check the JavaFX application thread
     */
    public static synchronized void start(boolean fxThread)
    {
        if(sExecutor != null)
        {
            return;
        }

        sExecutor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "sdrtrunk station alert heartbeat");
            thread.setDaemon(true);
            return thread;
        });

        sExecutor.scheduleWithFixedDelay(() -> beat(fxThread), 0, INTERVAL_SECONDS, TimeUnit.SECONDS);
        mLog.info("Station alert heartbeat file [" + HEARTBEAT_FILE + "]");
    }

    private static void beat(boolean fxThread)
    {
        try
        {
            if(fxThread)
            {
                Platform.runLater(() -> sLastUi = System.currentTimeMillis());
            }

            String contents = "written=" + System.currentTimeMillis() + "\nui=" + (fxThread ? sLastUi : -1) +
                "\nsamples=" + sLastSamples + "\n";
            Path temp = HEARTBEAT_FILE.resolveSibling(HEARTBEAT_FILE.getFileName() + ".tmp");
            Files.createDirectories(HEARTBEAT_FILE.getParent());
            Files.writeString(temp, contents, StandardCharsets.US_ASCII);
            Files.move(temp, HEARTBEAT_FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            sWriteErrorLogged = false;
        }
        catch(Throwable t)
        {
            //The watchdog may have the file open for a moment - the next beat replaces it
            if(!sWriteErrorLogged)
            {
                sWriteErrorLogged = true;
                mLog.warn("Unable to write station alert heartbeat file - " + t);
            }
        }
    }
}
