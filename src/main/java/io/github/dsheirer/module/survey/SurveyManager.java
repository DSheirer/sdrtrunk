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

import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.source.tuner.ITunerErrorListener;
import io.github.dsheirer.source.tuner.Tuner;
import io.github.dsheirer.source.tuner.recording.RecordingTuner;
import io.github.dsheirer.source.tuner.recording.RecordingTunerConfiguration;
import io.github.dsheirer.source.tuner.manager.DiscoveredTuner;
import io.github.dsheirer.source.tuner.manager.TunerManager;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs one survey at a time and holds the survey shown to the user: the running survey, or the results of an earlier
 * survey reopened for review.  A live survey has its own folder in the surveys folder (Settings, Storage).  A
 * recording survey replays a baseband recording, or each recording in a folder in turn, and keeps each recording's
 * results in a folder next to the recording.
 */
public class SurveyManager
{
    private static final Logger mLog = LoggerFactory.getLogger(SurveyManager.class);
    private static final DateTimeFormatter FOLDER_TIME = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final int MAXIMUM_NAME_LENGTH = 40;

    private final TunerManager mTunerManager;
    private final Settings mSettings;
    private final SurveyVoice.Context mVoiceContext;
    private final List<Listener> mListeners = new CopyOnWriteArrayList<>();
    private SurveyEngine mEngine;
    private SurveyModel mModel;
    private Thread mRecordingThread;
    private Tuner mLiveTuner;
    private Path mRecording;
    private volatile boolean mRecordingsStopped;
    //Set when a survey starts and cleared as it ends, in step with the running notifications.  The survey threads
    //are not alive yet when a survey starts and still alive when it notifies its end, so their state can't be used.
    private boolean mRunning;
    private final SurveySignalTools mSignalTools;

    /**
     * Constructs an instance
     * @param tunerManager for the survey tuners
     * @param settings for the recordings folder
     * @param voiceContext for the voice recording channels, or null when the survey can't record voice
     */
    public SurveyManager(TunerManager tunerManager, Settings settings, SurveyVoice.Context voiceContext)
    {
        mTunerManager = tunerManager;
        mSettings = settings;
        mVoiceContext = voiceContext;
        mSignalTools = new SurveySignalTools(voiceContext, recording -> createPlaybackTuner(recording, null));
    }

    /**
     * Tools to listen to a signal of the survey shown, and to extract its channel
     */
    public SurveySignalTools getSignalTools()
    {
        return mSignalTools;
    }

    public void addListener(Listener listener)
    {
        mListeners.add(listener);
    }

    public void removeListener(Listener listener)
    {
        mListeners.remove(listener);
    }

    /**
     * Folder that holds the survey folders
     */
    public Path getSurveysFolder()
    {
        return mSettings.getDirectorySettings().getDirectorySurveys();
    }

    /**
     * Configuration of the last survey started, or a default configuration
     */
    public SurveyConfiguration getLastConfiguration()
    {
        return SurveyConfiguration.fromJson(Setting.SURVEY_CONFIGURATION.get((String)null));
    }

    /**
     * Stores the configuration as the last configuration
     */
    public void setLastConfiguration(SurveyConfiguration configuration)
    {
        Setting.SURVEY_CONFIGURATION.put(configuration.toJson());
    }

    /**
     * Preferred names of the tuners that are available for a survey: enabled, working and without channels
     */
    public List<String> getIdleTunerNames()
    {
        List<String> names = new ArrayList<>();

        for(DiscoveredTuner discoveredTuner: mTunerManager.getAvailableTuners())
        {
            if(discoveredTuner.hasTuner())
            {
                Tuner tuner = discoveredTuner.getTuner();

                if(tuner.getChannelSourceManager() != null &&
                   (tuner.getChannelSourceManager().getTunerChannelCount() == 0 ||
                    SurveyEngine.RESERVATION.equals(tuner.getReservation())))
                {
                    names.add(tuner.getPreferredName());
                }
            }
        }

        return names;
    }

    /**
     * Survey shown to the user, or null
     */
    public synchronized SurveyModel getModel()
    {
        return mModel;
    }

    /**
     * Tuner of the live survey shown, running or ended, or null when the survey shown is of a recording or was opened
     * for review.  A recording survey's tuner replays the recording for the analysis only, often faster than real
     * time, so it isn't offered for display.
     */
    public synchronized Tuner getLiveTuner()
    {
        return mLiveTuner;
    }

    /**
     * Recording of the survey shown, being surveyed or opened for review, or null for a live survey or a survey
     * whose configuration names no recording.  The recording may no longer exist.
     */
    public synchronized Path getRecording()
    {
        return mRecording;
    }

    /**
     * Recording that a survey's configuration names, or null
     */
    private static Path getRecording(SurveyModel model)
    {
        SurveyConfiguration configuration = model.getResults().getConfiguration();

        if(configuration == null || configuration.getSource() == SurveyConfiguration.Source.LIVE)
        {
            return null;
        }

        String path = configuration.getRecordingPath();

        try
        {
            //A folder survey's own results name the folder: only a recording file can be played
            Path recording = path != null && !path.isBlank() ? Path.of(path) : null;
            return recording != null && !Files.isDirectory(recording) ? recording : null;
        }
        catch(Exception e)
        {
            return null;
        }
    }

    /**
     * Creates a tuner that replays the recording in real time, looping, for display.  It's separate from the tuner
     * that a recording survey analyzes, which replays the recording once and often faster than real time.  The caller
     * starts and stops it.
     * @param recording to replay
     * @param errorListener told of errors, e.g. a recording that can't be read, or null
     */
    public RecordingTuner createPlaybackTuner(Path recording, java.util.function.Consumer<String> errorListener)
    {
        RecordingTunerConfiguration configuration = new RecordingTunerConfiguration();
        configuration.setPath(recording.toString());
        configuration.setFrequency(SurveyRecordings.getCenterFrequency(recording));
        return new RecordingTuner(mSettings, new ITunerErrorListener()
        {
            @Override
            public void setErrorMessage(String message)
            {
                mLog.warn("Survey playback of recording [" + recording + "] error: " + message);

                if(errorListener != null)
                {
                    errorListener.accept(message);
                }
            }

            @Override
            public void tunerRemoved()
            {
                //Not used
            }
        }, configuration);
    }

    /**
     * Indicates if a survey is running
     */
    public synchronized boolean isRunning()
    {
        return mRunning;
    }

    /**
     * Clears the running state and notifies the listeners that the survey ended
     */
    private void ended()
    {
        synchronized(this)
        {
            mRunning = false;
        }

        notifyRunning(false);
    }

    /**
     * Starts a survey
     * @param configuration of the survey, which is copied
     * @return model of the new survey
     * @throws IllegalStateException when a survey is running or the tuner isn't available
     * @throws IOException when the survey folder can't be created
     */
    public SurveyModel start(SurveyConfiguration configuration) throws IOException
    {
        if(configuration.getSource() != SurveyConfiguration.Source.LIVE)
        {
            startRecordings(configuration);
            return null;
        }

        SurveyModel model;

        synchronized(this)
        {
            if(isRunning())
            {
                throw new IllegalStateException("A survey is already running");
            }

            DiscoveredTuner discoveredTuner = mTunerManager.getDiscoveredTuner(configuration.getTunerName());

            if(discoveredTuner == null || !discoveredTuner.hasTuner())
            {
                throw new IllegalStateException("Tuner [" + configuration.getTunerName() + "] isn't available");
            }

            if(configuration.getRanges().isEmpty())
            {
                throw new IllegalStateException("Add a frequency range to survey");
            }

            SurveyConfiguration copy = configuration.copy();
            setLastConfiguration(copy);
            model = SurveyModel.create(getSurveysFolder().resolve(getFolderName(copy)), copy);
            mModel = model;
            mEngine = new SurveyEngine(discoveredTuner.getTuner(), model, mVoiceContext);
            Tuner liveTuner = discoveredTuner.getTuner();
            mEngine.setBeforeRetune(() -> mSignalTools.tunerMoving(liveTuner));
            mLiveTuner = discoveredTuner.getTuner();
            mRecording = null;
            mEngine.addCompletionListener(engine -> ended());
            mRunning = true;
        }

        notifyModel(model);
        notifyRunning(true);
        mEngine.start();
        return model;
    }

    /**
     * Starts a survey of a recording, or of each recording in a folder
     * @param configuration of the survey, which is copied
     * @throws IllegalStateException when a survey is running or there's no recording to survey
     * @throws IOException when the folder can't be searched
     */
    private void startRecordings(SurveyConfiguration configuration) throws IOException
    {
        String pathText = configuration.getRecordingPath();

        if(pathText == null || pathText.isBlank())
        {
            throw new IllegalStateException(configuration.getSource() == SurveyConfiguration.Source.FOLDER ?
                "Choose a folder of baseband recordings" : "Choose a baseband recording");
        }

        Path path = Path.of(pathText);
        List<Path> recordings = new ArrayList<>();

        if(configuration.getSource() == SurveyConfiguration.Source.FOLDER)
        {
            if(!Files.isDirectory(path))
            {
                throw new IllegalStateException("Folder [" + path + "] doesn't exist");
            }

            for(Path recording: SurveyRecordings.find(path, configuration.isIncludeSubfolders()))
            {
                if(!configuration.isSkipSurveyed() || !SurveyRecordings.isSurveyed(recording))
                {
                    recordings.add(recording);
                }
            }

            if(recordings.isEmpty())
            {
                throw new IllegalStateException("No tuner baseband recordings " +
                    (configuration.isSkipSurveyed() ? "without a completed survey " : "") + "in [" + path + "]" +
                    (configuration.isIncludeSubfolders() ? " or its subfolders" : ""));
            }
        }
        else
        {
            if(!Files.isRegularFile(path))
            {
                throw new IllegalStateException("Recording [" + path + "] doesn't exist");
            }

            if(SurveyRecordings.getCenterFrequency(path) <= 0)
            {
                throw new IllegalStateException("Can't find the center frequency in the recording's file name.  " +
                    "Expected a tuner recording, e.g. TUNER_851000000_baseband_20260101_120000.wav, a channel " +
                    "recording, e.g. 20260101_120000_851000000_System_Site_Channel_1_baseband.wav, or an SDR# .iq " +
                    "recording.");
            }

            recordings.add(path);
        }

        SurveyConfiguration copy = configuration.copy();

        synchronized(this)
        {
            if(isRunning())
            {
                throw new IllegalStateException("A survey is already running");
            }

            setLastConfiguration(copy);
            mRecordingsStopped = false;
            mRecordingThread = new Thread(() -> runRecordings(copy, recordings), "sdrtrunk survey recordings");
            mRecordingThread.setDaemon(true);
            mRunning = true;
        }

        notifyRunning(true);
        mRecordingThread.start();
    }

    /**
     * Surveys the recordings one at a time
     */
    private void runRecordings(SurveyConfiguration configuration, List<Path> recordings)
    {
        try
        {
            for(int x = 0; x < recordings.size() && !mRecordingsStopped; x++)
            {
                String prefix = recordings.size() > 1 ? "Recording " + (x + 1) + " of " + recordings.size() + ": " : "";
                surveyRecording(configuration, recordings.get(x), prefix);
            }
        }
        catch(InterruptedException e)
        {
            //Stopped
        }
        catch(Exception e)
        {
            mLog.error("Error surveying recordings", e);
        }
        finally
        {
            synchronized(this)
            {
                mEngine = null;
            }

            ended();
        }
    }

    /**
     * Surveys a recording, and waits until it ends
     */
    private void surveyRecording(SurveyConfiguration configuration, Path recording, String prefix) throws Exception
    {
        SurveyConfiguration copy = configuration.copy();
        copy.setSource(SurveyConfiguration.Source.RECORDING);
        copy.setRecordingPath(recording.toString());
        SurveyModel model = SurveyModel.create(SurveyRecordings.getSurveyFolder(recording), copy);
        CountDownLatch done = new CountDownLatch(1);
        SurveyEngine[] engineHolder = new SurveyEngine[1];

        RecordingTunerConfiguration tunerConfiguration = new RecordingTunerConfiguration();
        tunerConfiguration.setPath(recording.toString());
        tunerConfiguration.setFrequency(SurveyRecordings.getCenterFrequency(recording));
        RecordingTuner tuner = new RecordingTuner(mSettings, new ITunerErrorListener()
        {
            @Override
            public void setErrorMessage(String message)
            {
                mLog.warn("Survey recording [" + recording + "] error: " + message);
                SurveyEngine engine = engineHolder[0];

                if(engine != null)
                {
                    engine.sourceEnded();
                }
            }

            @Override
            public void tunerRemoved()
            {
                //Not used
            }
        }, tunerConfiguration);
        SurveyEngine engine = new SurveyEngine(tuner, model, mVoiceContext);
        engineHolder[0] = engine;
        boolean fast = isFastReplay(copy);
        long startTime = SurveyRecordings.getStartTime(recording);

        //The survey and the replayed buffers keep the same time
        if(fast && startTime <= 0)
        {
            startTime = System.currentTimeMillis();
        }

        engine.setRecording(recording.getFileName().toString(), startTime);
        Runnable endListener = () -> {
            SurveyEngine ended = engineHolder[0];

            if(ended != null)
            {
                ended.sourceEnded();
            }
        };

        //A survey that records voice replays in real time: the decoders and call recording keep time by the clock
        if(fast)
        {
            SurveyReplayPacer pacer = engine.setFastReplay(SurveyRecordings.getLengthMillis(recording));
            tuner.getTunerController().setFastPlayOnce(endListener, pacer, startTime);
        }
        else
        {
            tuner.getTunerController().setPlayOnce(endListener);
        }

        engine.setStatusPrefix(prefix);
        engine.addCompletionListener(e -> done.countDown());

        synchronized(this)
        {
            mModel = model;
            mEngine = engine;
            mLiveTuner = null;
            mRecording = recording;
        }

        notifyModel(model);

        try
        {
            tuner.start();

            if(tuner.getTunerController().getSampleRate() <= 0)
            {
                model.setState(SurveyResults.State.ERROR, prefix + "Unable to read the recording");
                model.save();
                return;
            }

            engine.start();
            done.await();
        }
        finally
        {
            tuner.stop();
        }
    }

    /**
     * Indicates if a recording survey replays its recordings as fast as possible: all but those that record voice,
     * which replay in real time
     */
    boolean isFastReplay(SurveyConfiguration configuration)
    {
        return !configuration.isVoiceRecording() || mVoiceContext == null;
    }

    /**
     * Stops the running survey
     */
    public void stop()
    {
        SurveyEngine engine;

        synchronized(this)
        {
            mRecordingsStopped = true;
            engine = mEngine;
        }

        if(engine != null)
        {
            engine.stop();
        }
    }

    /**
     * Opens an earlier survey for review
     * @param path of a results file or survey folder
     * @throws IllegalStateException while a survey is running
     */
    public SurveyModel open(Path path) throws IOException
    {
        SurveyModel model;

        synchronized(this)
        {
            if(isRunning())
            {
                throw new IllegalStateException("Stop the running survey before opening another");
            }

            model = SurveyModel.open(path);
            mModel = model;
            mEngine = null;
            mLiveTuner = null;
            mRecording = getRecording(model);
        }

        notifyModel(model);
        return model;
    }

    /**
     * Stops a running survey and waits for it to release its tuner and save its results.  Called at shutdown.
     */
    public void dispose()
    {
        mSignalTools.dispose();
        SurveyEngine engine;
        Thread recordingThread;

        synchronized(this)
        {
            mRecordingsStopped = true;
            engine = mEngine;
            recordingThread = mRecordingThread;
        }

        if(engine != null)
        {
            engine.stopAndWait(10_000);
        }

        if(recordingThread != null)
        {
            try
            {
                recordingThread.join(5_000);
            }
            catch(InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Folder name of a new survey: its start time and name
     */
    static String getFolderName(SurveyConfiguration configuration)
    {
        String folder = LocalDateTime.now().format(FOLDER_TIME);
        String name = configuration.getName();

        if(name != null && !name.isBlank())
        {
            String safe = name.trim().replaceAll("[^A-Za-z0-9._-]+", "-").replaceAll("^[-.]+|-+$", "");

            if(safe.length() > MAXIMUM_NAME_LENGTH)
            {
                safe = safe.substring(0, MAXIMUM_NAME_LENGTH);
            }

            if(!safe.isEmpty())
            {
                folder += "_" + safe;
            }
        }

        return folder;
    }

    private void notifyModel(SurveyModel model)
    {
        for(Listener listener: mListeners)
        {
            listener.modelChanged(model);
        }
    }

    private void notifyRunning(boolean running)
    {
        for(Listener listener: mListeners)
        {
            listener.runningChanged(running);
        }
    }

    /**
     * Receives survey manager changes
     */
    public interface Listener
    {
        /**
         * The survey shown changed: a new survey started, or an earlier survey was opened
         */
        void modelChanged(SurveyModel model);

        /**
         * A survey started or ended
         */
        void runningChanged(boolean running);
    }
}
