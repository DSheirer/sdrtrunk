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

import io.github.dsheirer.settings.Setting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Station alert files, all in one folder:
 * <ul>
 *     <li>one WAV recording per page and page_log.csv with a line per page</li>
 *     <li>tone_log.csv with a line per tone heard on the channel, matched or not</li>
 *     <li>transmissions: a WAV recording of each channel transmission, so that a missed page can be checked</li>
 * </ul>
 * Files and log lines older than the retention time, 72 hours, are deleted after each page and once an hour.  The
 * transmissions folder is also kept under a size limit, oldest recordings first.
 *
 * Files are written on a background thread so that the channel decoder never waits for the disk.
 */
public class StationAlertLog
{
    private static final Logger mLog = LoggerFactory.getLogger(StationAlertLog.class);
    public static final Path DEFAULT_DIRECTORY = Path.of(System.getProperty("user.home"), "SDRTrunk",
        "station_alerts");
    /**
     * System property that overrides the directory
     */
    public static final String DIRECTORY_PROPERTY = "sdrtrunk.station.alert.recordings";
    public static final Duration RETENTION = Duration.ofHours(72);
    public static final int DEFAULT_RETENTION_HOURS = 72;
    public static final int DEFAULT_TRANSMISSION_GIGABYTES = 2;
    public static final long TRANSMISSIONS_MAXIMUM_BYTES = 2L * 1024 * 1024 * 1024;
    public static final String LOG_FILE = "page_log.csv";
    public static final String TONE_LOG_FILE = "tone_log.csv";
    public static final String TRANSMISSIONS_FOLDER = "transmissions";
    static final String LOG_HEADER = "time,channel,tones,pages,seconds,file,detected";
    static final String TONE_LOG_HEADER = "time,channel,frequency_hz,seconds,closest,off_percent,match,transmission";
    private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter TONE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
    private static final DateTimeFormatter TRANSMISSION_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS");
    private static StationAlertLog sDefault;

    private final Path mDirectory;
    private final LongSupplier mClock;
    private final ZoneId mZone;
    private final ScheduledExecutorService mExecutor;
    private final long mTransmissionsMaximumBytes;
    private final Duration mRetention;

    /**
     * A saved page.
     * @param time that the recording starts, in epoch milliseconds
     * @param detected time of the first page detection, in epoch milliseconds
     * @param channel name
     * @param tones description
     * @param pages detected in the recording, more than one when dispatch sent the page again
     * @param audio 8 kHz 16-bit little-endian mono samples
     */
    public record Page(long time, long detected, String channel, String tones, int pages, byte[] audio)
    {
        public double seconds()
        {
            return audio.length / 2 / TwoToneDetector.SAMPLE_RATE;
        }
    }

    /**
     * A tone heard on the channel.
     * @param time that the tone started, in epoch milliseconds
     * @param channel name
     * @param frequency average, in hertz
     * @param seconds that the tone lasted
     * @param closest page tone, A or B
     * @param offPercent from the closest page tone
     * @param match A or B for a page tone, "A short" or "B short" for a page tone that was too short, "near A" or
     * "near B" for a tone close to a page tone, or empty
     * @param transmission file name of the transmission recording that has the tone, or empty
     */
    public record Tone(long time, String channel, double frequency, double seconds, String closest,
                       double offPercent, String match, String transmission) {}

    /**
     * Constructs an instance
     * @param directory for the recordings and the logs
     * @param clock in epoch milliseconds for the retention time
     * @param zone for the file names and log times
     * @param executor that writes the files, or null to write on the calling thread
     */
    StationAlertLog(Path directory, LongSupplier clock, ZoneId zone, ScheduledExecutorService executor)
    {
        this(directory, clock, zone, executor, TRANSMISSIONS_MAXIMUM_BYTES);
    }

    /**
     * Constructs an instance
     * @param transmissionsMaximumBytes size limit of the transmissions folder
     */
    StationAlertLog(Path directory, LongSupplier clock, ZoneId zone, ScheduledExecutorService executor,
                    long transmissionsMaximumBytes)
    {
        this(directory, clock, zone, executor, transmissionsMaximumBytes, RETENTION);
    }

    /**
     * Constructs an instance
     * @param directory for the recordings and the logs
     * @param clock in epoch milliseconds for the retention time
     * @param zone for the file names and log times
     * @param executor that writes the files, or null to write on the calling thread
     * @param transmissionsMaximumBytes size limit of the transmissions folder
     * @param retention time that recordings and log lines are kept
     */
    StationAlertLog(Path directory, LongSupplier clock, ZoneId zone, ScheduledExecutorService executor,
                    long transmissionsMaximumBytes, Duration retention)
    {
        mDirectory = directory;
        mClock = clock;
        mZone = zone;
        mExecutor = executor;
        mTransmissionsMaximumBytes = transmissionsMaximumBytes;
        mRetention = retention != null && !retention.isZero() && !retention.isNegative() ? retention : RETENTION;
    }

    /**
     * Log in the SDRTrunk station_alerts folder, or the folder in the system property, that deletes old files hourly.
     */
    public static synchronized StationAlertLog getDefault()
    {
        Path directory = configuredDirectory();
        int hours = configuredRetentionHours();
        long maximumBytes = configuredTransmissionBytes();

        //A channel that is already running keeps the log it started with.  The next channel start uses the new
        //folder, retention and size limit.
        if(sDefault == null || !sDefault.mDirectory.equals(directory) || sDefault.mRetention.toHours() != hours ||
            sDefault.mTransmissionsMaximumBytes != maximumBytes)
        {
            ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "sdrtrunk station alert log");
                thread.setDaemon(true);
                return thread;
            });
            sDefault = new StationAlertLog(directory, System::currentTimeMillis, ZoneId.systemDefault(), executor,
                maximumBytes, Duration.ofHours(hours));
            executor.scheduleWithFixedDelay(sDefault::deleteExpired, 0, 1, TimeUnit.HOURS);
            mLog.info("Station alert pages, tones and transmissions are saved for " + hours +
                " hours in [" + directory + "]");
        }

        return sDefault;
    }

    public Path getDirectory()
    {
        return mDirectory;
    }

    /**
     * Hours that recordings and log lines are kept.
     */
    public long getRetentionHours()
    {
        return mRetention.toHours();
    }

    /**
     * Recordings folder.  The system property wins, then the saved setting, then the default folder.
     */
    public static Path configuredDirectory()
    {
        String property = System.getProperty(DIRECTORY_PROPERTY);

        if(property != null && !property.isBlank())
        {
            return Path.of(property);
        }

        String saved = Setting.APPLICATION_STATION_ALERT_DIRECTORY.get("");
        return saved != null && !saved.isBlank() ? Path.of(saved) : DEFAULT_DIRECTORY;
    }

    /**
     * Hours that recordings and log lines are kept.  Values below 1 use the default.
     */
    public static int configuredRetentionHours()
    {
        int hours = Setting.APPLICATION_STATION_ALERT_RETENTION_HOURS.getInt(DEFAULT_RETENTION_HOURS);
        return hours > 0 ? hours : DEFAULT_RETENTION_HOURS;
    }

    /**
     * Size limit of the transmissions folder, in bytes.
     */
    public static long configuredTransmissionBytes()
    {
        int gigabytes = Setting.APPLICATION_STATION_ALERT_TRANSMISSION_GIGABYTES.getInt(DEFAULT_TRANSMISSION_GIGABYTES);

        if(gigabytes < 1)
        {
            gigabytes = DEFAULT_TRANSMISSION_GIGABYTES;
        }

        return gigabytes * 1024L * 1024L * 1024L;
    }

    /**
     * File name for a page recording that starts at the time.
     */
    public String fileName(long time, String channel)
    {
        return FILE_TIME.format(Instant.ofEpochMilli(time).atZone(mZone)) + "_" + safe(channel) + ".wav";
    }

    /**
     * File name for a transmission recording that starts at the time.
     */
    public String transmissionFileName(long time, String channel)
    {
        return TRANSMISSION_TIME.format(Instant.ofEpochMilli(time).atZone(mZone)) + "_" + safe(channel) + ".wav";
    }

    /**
     * Saves the page recording, adds it to the page log and deletes expired files.
     * @param page to save
     * @param fileName from fileName()
     */
    public void save(Page page, String fileName)
    {
        run(() -> {
            write(page, fileName);
            deleteExpired();
        });
    }

    /**
     * Saves a transmission recording.
     * @param audio 8 kHz 16-bit little-endian mono samples
     * @param fileName from transmissionFileName()
     */
    public void saveTransmission(byte[] audio, String fileName)
    {
        run(() -> {
            try
            {
                writeWave(mDirectory.resolve(TRANSMISSIONS_FOLDER), fileName, audio);
            }
            catch(Throwable t)
            {
                mLog.error("Station alert - unable to save the transmission recording [" + fileName + "]", t);
            }
        });
    }

    /**
     * Adds a tone to the tone log.
     */
    public void saveTone(Tone tone)
    {
        run(() -> {
            try
            {
                append(TONE_LOG_FILE, TONE_LOG_HEADER, String.join(",",
                    TONE_TIME.format(Instant.ofEpochMilli(tone.time()).atZone(mZone)), csv(tone.channel()),
                    String.format("%.1f", tone.frequency()), String.format("%.2f", tone.seconds()), tone.closest(),
                    String.format("%+.1f", tone.offPercent()), csv(tone.match()), csv(tone.transmission())));
            }
            catch(Throwable t)
            {
                mLog.error("Station alert - unable to write the tone log", t);
            }
        });
    }

    private void run(Runnable task)
    {
        if(mExecutor != null)
        {
            mExecutor.execute(task);
        }
        else
        {
            task.run();
        }
    }

    private void write(Page page, String fileName)
    {
        try
        {
            Path file = writeWave(mDirectory, fileName, page.audio());
            append(LOG_FILE, LOG_HEADER, String.join(",",
                LOG_TIME.format(Instant.ofEpochMilli(page.time()).atZone(mZone)), csv(page.channel()),
                csv(page.tones()), String.valueOf(page.pages()), String.format("%.1f", page.seconds()), csv(fileName),
                LOG_TIME.format(Instant.ofEpochMilli(page.detected()).atZone(mZone))));
            mLog.info("Station alert - page saved [" + file + "] " + String.format("%.1f", page.seconds()) + " s");
        }
        catch(Throwable t)
        {
            mLog.error("Station alert - unable to save the page recording [" + fileName + "]", t);
        }
    }

    private Path writeWave(Path directory, String fileName, byte[] audio) throws IOException
    {
        Files.createDirectories(directory);
        Path file = directory.resolve(fileName);
        Path temp = directory.resolve(fileName + ".tmp");
        AudioFormat format = new AudioFormat((float)TwoToneDetector.SAMPLE_RATE, 16, 1, true, false);

        try(AudioInputStream stream = new AudioInputStream(new ByteArrayInputStream(audio), format, audio.length / 2))
        {
            AudioSystem.write(stream, AudioFileFormat.Type.WAVE, temp.toFile());
        }

        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        return file;
    }

    private void append(String logFile, String header, String line) throws IOException
    {
        Files.createDirectories(mDirectory);
        Path log = mDirectory.resolve(logFile);
        String text = Files.exists(log) ? line + "\n" : header + "\n" + line + "\n";
        Files.writeString(log, text, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    /**
     * Deletes recordings and log lines older than the retention time, then the oldest transmission recordings over
     * the size limit.
     */
    void deleteExpired()
    {
        try
        {
            if(!Files.isDirectory(mDirectory))
            {
                return;
            }

            long cutoff = mClock.getAsLong() - mRetention.toMillis();
            deleteExpiredRecordings(mDirectory, cutoff);
            Path transmissions = mDirectory.resolve(TRANSMISSIONS_FOLDER);

            if(Files.isDirectory(transmissions))
            {
                deleteExpiredRecordings(transmissions, cutoff);
                limitSize(transmissions);
            }

            deleteExpiredLines(LOG_FILE, LOG_HEADER, LOG_TIME, cutoff);
            deleteExpiredLines(TONE_LOG_FILE, TONE_LOG_HEADER, TONE_TIME, cutoff);
        }
        catch(Throwable t)
        {
            mLog.warn("Station alert - unable to delete expired files - " + t);
        }
    }

    private static void deleteExpiredRecordings(Path directory, long cutoff) throws IOException
    {
        try(DirectoryStream<Path> files = Files.newDirectoryStream(directory, "*.wav"))
        {
            for(Path file : files)
            {
                if(Files.getLastModifiedTime(file).toMillis() < cutoff)
                {
                    Files.deleteIfExists(file);
                }
            }
        }
    }

    private void limitSize(Path directory) throws IOException
    {
        record Recording(Path file, long modified, long size) {}
        List<Recording> recordings = new ArrayList<>();
        long total = 0;

        try(DirectoryStream<Path> files = Files.newDirectoryStream(directory, "*.wav"))
        {
            for(Path file : files)
            {
                Recording recording = new Recording(file, Files.getLastModifiedTime(file).toMillis(), Files.size(file));
                recordings.add(recording);
                total += recording.size();
            }
        }

        recordings.sort(Comparator.comparingLong(Recording::modified));

        for(Recording recording : recordings)
        {
            if(total <= mTransmissionsMaximumBytes)
            {
                break;
            }

            Files.deleteIfExists(recording.file());
            total -= recording.size();
        }
    }

    /**
     * Rewrites the log without the lines older than the cutoff.  The first line is the header, which is replaced with
     * the current header.
     */
    private void deleteExpiredLines(String logFile, String header, DateTimeFormatter format, long cutoff)
        throws IOException
    {
        Path log = mDirectory.resolve(logFile);

        if(!Files.exists(log))
        {
            return;
        }

        List<String> lines = Files.readAllLines(log, StandardCharsets.UTF_8);
        List<String> kept = new ArrayList<>();
        kept.add(header);

        for(int x = 1; x < lines.size(); x++)
        {
            String line = lines.get(x);

            if(!line.isBlank() && !isBefore(line, format, cutoff))
            {
                kept.add(line);
            }
        }

        if(!kept.equals(lines))
        {
            Path temp = mDirectory.resolve(logFile + ".tmp");
            Files.write(temp, kept, StandardCharsets.UTF_8);
            Files.move(temp, log, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Indicates if the log line has a time before the cutoff.  A line without a readable time is kept.
     */
    private boolean isBefore(String line, DateTimeFormatter format, long cutoff)
    {
        int comma = line.indexOf(',');

        try
        {
            LocalDateTime time = LocalDateTime.parse(comma > 0 ? line.substring(0, comma) : line, format);
            return time.atZone(mZone).toInstant().toEpochMilli() < cutoff;
        }
        catch(DateTimeParseException e)
        {
            return false;
        }
    }

    private static String safe(String channel)
    {
        return channel.replaceAll("[^A-Za-z0-9.-]+", "_");
    }

    private static String csv(String value)
    {
        if(value == null)
        {
            return "";
        }

        if(value.contains(",") || value.contains("\"") || value.contains("\n"))
        {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }

        return value;
    }

    /**
     * Waits for queued saves to finish, for tests.
     */
    void flush() throws Exception
    {
        if(mExecutor != null)
        {
            mExecutor.submit(() -> {}).get(10, TimeUnit.SECONDS);
        }
    }
}
