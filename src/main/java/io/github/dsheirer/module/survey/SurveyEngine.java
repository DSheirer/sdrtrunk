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

import io.github.dsheirer.buffer.INativeBuffer;
import io.github.dsheirer.module.analyze.MixedP25;
import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.AnalysisState;
import io.github.dsheirer.module.analyze.LiveSignalAnalysis;
import io.github.dsheirer.module.analyze.WidebandSurvey;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.SourceException;
import io.github.dsheirer.source.tuner.Tuner;
import io.github.dsheirer.source.tuner.TunerController;
import io.github.dsheirer.source.tuner.gain.GainLadder;
import io.github.dsheirer.source.tuner.gain.GainOptimizer;
import java.text.DecimalFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs a survey on a reserved tuner, or on a recording tuner that replays a baseband recording once.
 *
 * The engine parks the tuner on a window of the survey's frequency ranges and keeps listening there.  The band
 * activity detector measures the window's activity, and every half second the engine looks at the signals on the air
 * since its last look: a new signal, e.g. a traffic channel keying up, gets an entry at once.  Each signal that isn't identified
 * yet has its channel baseband captured to disk while it's on the air, from the start of the transmission that the
 * survey noticed, which it keeps in memory for the moment that takes.  Every transmission counts however short, and
 * each chunk of captured signal is analyzed from its file.  When the disk limit leaves no room for a chunk, signals are
 * analyzed live instead.  On leaving a window, the captured baseband of each signal is kept or deleted as the
 * configuration says.  Each dwell adds the measured activity to the entries.
 *
 * A survey of one window never retunes.  With several windows, the engine visits every window for a few seconds first,
 * and then returns to those with the most to gain, see {@link SurveySchedule}.  The analyses of a window's captures go
 * on after the tuner leaves it.  When the configuration turns that off, the engine leaves a window only when it has
 * accounted for every signal there (identified, or analyzed as often as the survey allows), no new signal has appeared for a
 * dwell, and nothing is being analyzed, or when the window's maximum time is up.
 */
public class SurveyEngine
{
    private static final Logger mLog = LoggerFactory.getLogger(SurveyEngine.class);
    private static final DecimalFormat MHZ = new DecimalFormat("0.000###");
    /**
     * Name of the tuner reservation
     */
    public static final String RESERVATION = "Survey";
    /**
     * Overlap of adjacent windows, so a channel on a window edge is whole in one of them
     */
    private static final long WINDOW_OVERLAP_HZ = 50000;
    private static final long SETTLE_MILLIS = 250;
    private static final long RECORDING_EDGE_HZ = 25000;
    private static final long POLL_MILLIS = 500;
    /**
     * Longest wait for a recording replayed as fast as possible to reach the next look at the activity, before the
     * engine looks anyway, e.g. to show the status
     */
    private static final long REPLAY_WAIT_MILLIS = 1000;
    /**
     * Shortest time between the status updates of a recording replayed as fast as possible
     */
    private static final long STATUS_INTERVAL_MILLIS = 250;
    /**
     * Time for the channels of a fast replay to process their queued samples at the end of the recording
     */
    private static final long REPLAY_DRAIN_MILLIS = 2000;
    /**
     * Longest time, in the recording's time, that a recording replayed as fast as possible goes on while a chunk
     * analysis runs: about as long as an analysis takes in real time
     */
    private static final long CHUNK_ANALYSIS_LAG_MILLIS = 2000;
    /**
     * A signal last active this recently is on the air
     */
    private static final long ON_AIR_MILLIS = 300;
    private static final int MAXIMUM_ANALYSES = 3;
    /**
     * Analyses of a signal that has evidence of a protocol, but not enough to identify it
     */
    private static final int MAXIMUM_PROMISING_ANALYSES = 6;
    private static final int MAXIMUM_MISSED_ANALYSES = 5;
    private static final long TUNER_RETRY_MILLIS = 30_000;
    /**
     * Widest identified signal whose range masks the detector's search for signals beside it: one 25 kHz channel
     */
    private static final double MAXIMUM_KNOWN_WIDTH_HZ = 25_000;
    /**
     * Narrowest search for a signal beside known signals: a narrowband signal and its frequency error
     */
    private static final double MINIMUM_SEARCH_HZ = 5_000;
    /**
     * A shorter chunk, e.g. the start of a transmission when the window ends, is deleted
     */
    private static final long MINIMUM_CHUNK_MILLIS = 250;
    /**
     * A shorter chunk isn't analyzed: the analyzer needs time to find the signal.  Half a second of a digital signal
     * is identified more often than not.
     */
    private static final long MINIMUM_ANALYSIS_MILLIS = 500;
    /**
     * The analysis of a shorter chunk counts only when it identifies the signal: a signal that isn't identified from a
     * moment of it still gets its analyses of longer chunks
     */
    private static final long FULL_ANALYSIS_MILLIS = 2000;
    /**
     * Kept from before the start of a transmission: the activity is measured in 100 ms periods
     */
    private static final long PRE_TRIGGER_MARGIN_MILLIS = 250;
    /**
     * Longest wait, on leaving a window, for the analyses of its captured chunks
     */
    private static final long ANALYSIS_WAIT_MILLIS = 60_000;
    /**
     * Chunk analyses for each analysis thread that may wait or run while the survey visits other windows.  With more,
     * the survey captures nothing new.  Bounds the captured baseband that waits on disk, and the wait at the end of the
     * survey.
     */
    private static final int BACKLOG_PER_THREAD = 8;
    /**
     * A signal last seen this recently is worth staying for
     */
    private static final long ACTIVE_MILLIS = 3000;
    private static final DateTimeFormatter SCHEDULE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        .withZone(ZoneId.systemDefault());

    private final Tuner mTuner;
    private final SurveyModel mModel;
    private final SurveyConfiguration mConfiguration;
    private final List<Listener<SurveyEngine>> mCompletionListeners = new ArrayList<>();
    private final Listener<INativeBuffer> mBufferListener = this::receive;
    private volatile BandActivityDetector mDetector;
    private volatile SurveyWideband mWideband;
    //Last moments of the tuner's samples, for the start of the transmissions captured
    private volatile SurveyPreTrigger mPreTrigger;
    private volatile boolean mStopped;
    //Run before the survey tunes to another window, to release channels that can't move with the tuner
    private volatile Runnable mBeforeRetune;
    private volatile boolean mSourceEnded;
    private Thread mThread;
    private final Map<Integer,RunningAnalysis> mAnalyses = new LinkedHashMap<>();
    private final Map<Integer,SurveyChannelCapture> mCaptures = new LinkedHashMap<>();
    private final Map<Integer,ChunkAnalysis> mChunkAnalyses = new LinkedHashMap<>();
    /**
     * Captured chunks not yet kept or deleted, by their path in the survey folder
     */
    private final Set<String> mUnsettled = new HashSet<>();
    private ExecutorService mAnalysisExecutor;
    private final boolean mAdaptive = Boolean.getBoolean("sdrtrunk.survey.adaptive");
    private volatile long mLastDeliveryDelay;
    private int mChunkCapacity;
    //The tuner's false copies of signals.  Only used on the survey thread.
    private final SurveyAliases mAliases = new SurveyAliases();
    //Window that the tuner is parked on, or null
    private Window mWindow;
    //Visit of the survey's schedule, or null when the survey stays on each window until it's accounted for
    private SurveySchedule.Visit mVisit;
    //Signals found and chunks analyzed, to tell if a visit was worth it
    private int mProgress;
    private final SurveyDiskBudget mDiskBudget;
    private boolean mDiskLimitReported;
    private final SurveyVoice.Context mVoiceContext;
    private SurveyVoice mVoice;
    private boolean mRecording;
    private long mRecordingStart;
    private String mSourceName;
    private volatile long mTimeOffset;
    private SurveyReplayPacer mPacer;
    private volatile long mClockStart;
    private volatile double mReplaySampleRate;
    private long mRecordingLengthMillis;
    private volatile String mStatusPrefix = "";
    private String mLastStatus;
    private long mLastStatusTime;
    //Gain optimization that is running before the survey starts, or null
    private volatile GainOptimizer mGainOptimizer;
    //Ladder that remembers the tuner's gain settings from before the auto gain, to restore when the survey ends
    private GainLadder mOriginalGain;

    /**
     * Constructs an instance
     * @param tuner to reserve for the survey
     * @param model of the survey's results
     */
    public SurveyEngine(Tuner tuner, SurveyModel model)
    {
        this(tuner, model, null);
    }

    /**
     * Constructs an instance
     * @param tuner to reserve for the survey
     * @param model of the survey's results
     * @param voiceContext for the voice recording channels, or null for no voice recording
     */
    public SurveyEngine(Tuner tuner, SurveyModel model, SurveyVoice.Context voiceContext)
    {
        mTuner = tuner;
        mVoiceContext = voiceContext;
        mModel = model;
        mConfiguration = model.getResults().getConfiguration();
        mDiskBudget = new SurveyDiskBudget(model.getFolder(), mConfiguration.getMaxDiskMB());
    }

    /**
     * Surveys a recording tuner that replays a baseband recording once: the survey covers the whole recording, ends
     * with the recording, and dates its results by the recording's time.  Call before start.
     * @param name of the recording
     * @param recordingStart time of the recording's start, in milliseconds since the epoch, or 0 when unknown
     */
    public void setRecording(String name, long recordingStart)
    {
        mRecording = true;
        mSourceName = name;
        mRecordingStart = recordingStart;
    }

    /**
     * Surveys the recording replayed as fast as possible instead of in real time: the engine paces the replay with the
     * returned gate, which the recording tuner uses, and times the survey by the samples replayed.  Not for a survey
     * that records voice, whose decoders keep time by the clock.  Call after setRecording and before start.
     * @param lengthMillis of the recording, for the progress shown, or 0 when unknown
     * @return pacer for the recording tuner's replay
     */
    public SurveyReplayPacer setFastReplay(long lengthMillis)
    {
        mPacer = new SurveyReplayPacer();
        mRecordingLengthMillis = lengthMillis;
        return mPacer;
    }

    /**
     * Tells the engine that the recording it surveys ended
     */
    public void sourceEnded()
    {
        mSourceEnded = true;

        if(mPacer != null)
        {
            mPacer.ended();
        }
    }

    /**
     * Text shown before the survey's status, e.g. the recording's place in a folder survey
     */
    public void setStatusPrefix(String prefix)
    {
        mStatusPrefix = prefix != null ? prefix : "";
    }

    /**
     * Survey model
     */
    public SurveyModel getModel()
    {
        return mModel;
    }

    /**
     * Tuner that the survey uses
     */
    public Tuner getTuner()
    {
        return mTuner;
    }

    /**
     * Sets what runs before the survey tunes to another window, e.g. to release channels of the tuner that can't
     * move with it
     */
    public void setBeforeRetune(Runnable beforeRetune)
    {
        mBeforeRetune = beforeRetune;
    }

    /**
     * Adds a listener told when the survey ends
     */
    public void addCompletionListener(Listener<SurveyEngine> listener)
    {
        mCompletionListeners.add(listener);
    }

    /**
     * Indicates if the survey is running
     */
    public boolean isRunning()
    {
        Thread thread = mThread;
        return thread != null && thread.isAlive();
    }

    /**
     * Indicates if the survey was stopped by the user
     */
    public boolean isStopped()
    {
        return mStopped;
    }

    /**
     * Starts the survey on its own thread
     */
    public synchronized void start()
    {
        if(mThread == null)
        {
            mThread = new Thread(this::run, "sdrtrunk survey");
            mThread.setDaemon(true);
            mThread.start();
        }
    }

    /**
     * Stops the survey.  The survey thread ends the current analyses and recordings, releases the tuner and saves the
     * results.
     */
    public void stop()
    {
        mStopped = true;
        GainOptimizer optimizer = mGainOptimizer;

        if(optimizer != null)
        {
            optimizer.cancel();
        }

        Thread thread = mThread;

        if(thread != null)
        {
            thread.interrupt();
        }
    }

    /**
     * Stops the survey and waits for it to end
     */
    public void stopAndWait(long timeoutMillis)
    {
        stop();
        Thread thread = mThread;

        if(thread != null)
        {
            try
            {
                thread.join(timeoutMillis);
            }
            catch(InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Survey time: the clock, or for a recording the time in the recording
     */
    private long now()
    {
        SurveyReplayPacer pacer = mPacer;
        double sampleRate = mReplaySampleRate;

        if(pacer != null && sampleRate > 0)
        {
            return mClockStart + Math.round(pacer.getFramesSent() * 1000.0 / sampleRate);
        }

        return System.currentTimeMillis() + mTimeOffset;
    }

    /**
     * Waits for the next look at the window's activity: half a second of the clock, or for a recording replayed as fast
     * as possible, half a second of the recording
     */
    private void pause() throws InterruptedException
    {
        SurveyReplayPacer pacer = mPacer;
        double sampleRate = mReplaySampleRate;

        if(pacer != null && sampleRate > 0)
        {
            awaitChunkAnalyses();

            //The replay waits for the slowest channel, so this waits as long as that takes
            pacer.advance(Math.round(sampleRate * POLL_MILLIS / 1000.0), REPLAY_WAIT_MILLIS);
        }
        else
        {
            Thread.sleep(POLL_MILLIS);
        }
    }

    /**
     * Waits, for a recording replayed as fast as possible, until no chunk analysis has run longer than the lag allowed
     * in the recording's time.  The analyses take processor time, not recording time: without the wait, the replay
     * outruns them, so that fewer chunks are analyzed and signals found late in the recording aren't analyzed at all.
     */
    private void awaitChunkAnalyses() throws InterruptedException
    {
        while(!mStopped)
        {
            long time = now();
            boolean lagging = false;

            synchronized(mChunkAnalyses)
            {
                for(ChunkAnalysis analysis: mChunkAnalyses.values())
                {
                    if(!analysis.future().isDone() && time - analysis.started() >= CHUNK_ANALYSIS_LAG_MILLIS)
                    {
                        lagging = true;
                        break;
                    }
                }
            }

            if(!lagging)
            {
                return;
            }

            Thread.sleep(10);
        }
    }

    private void run()
    {
        TunerController controller = mTuner.getTunerController();
        boolean reserved = false;
        SurveyResults.State endState = SurveyResults.State.STOPPED;
        String endMessage = "Stopped";

        try
        {
            if(controller == null)
            {
                throw new SurveyException("The tuner isn't available");
            }

            if(!mRecording && mConfiguration.getRunMode() == SurveyConfiguration.RunMode.SCHEDULED)
            {
                waitForSchedule();
            }

            if(mTuner.getChannelSourceManager().getTunerChannelCount() > 0)
            {
                throw new SurveyException("The tuner is in use by " +
                    mTuner.getChannelSourceManager().getTunerChannelCount() + " channel(s). Choose an idle tuner.");
            }

            if(!mTuner.reserve(RESERVATION))
            {
                throw new SurveyException("The tuner is reserved by " + mTuner.getReservation());
            }

            reserved = true;
            int threads = Math.max(1, mConfiguration.getMaxConcurrentAnalyses());
            AtomicInteger threadNumber = new AtomicInteger();
            ThreadFactory factory = runnable -> {
                Thread thread = new Thread(runnable, "sdrtrunk survey analysis " + threadNumber.incrementAndGet());
                thread.setDaemon(true);
                //The tuner and its channels come first
                thread.setPriority(Thread.MIN_PRIORITY);
                return thread;
            };
            //Reserve space for every current capture to finish even if the previous batch is queued.
            mChunkCapacity = 2 * getCaptureLimit();
            mAnalysisExecutor = mAdaptive ? new SurveyAnalysisPool(threads, mChunkCapacity, factory) :
                Executors.newFixedThreadPool(threads, factory);
            long wallStart = System.currentTimeMillis();

            if(mPacer != null)
            {
                //The replayed buffers carry the recording's time
                mClockStart = mRecordingStart > 0 ? mRecordingStart : wallStart;
                mReplaySampleRate = controller.getSampleRate();
                mTimeOffset = 0;
            }
            else
            {
                mTimeOffset = mRecording && mRecordingStart > 0 ? mRecordingStart - wallStart : 0;
            }

            long start = now();
            long end = mRecording ? 0 : getEndTime(wallStart);
            String sourceName = mSourceName != null ? mSourceName : mTuner.getPreferredName();
            mModel.updateSurvey(results -> {
                results.setStartTime(start);
                results.setEndTime(0);
                results.setPlannedEndTime(end);
                results.setTunerName(sourceName);
            });

            List<Window> windows;

            if(mRecording)
            {
                //The recording's band edges hold filter roll-off and aliases, not signals.  A narrow channel
                //recording loses at most a tenth of its bandwidth.
                long center = controller.getFrequency();
                long usable = controller.getUsableBandwidth();
                long edge = Math.min(Math.max(RECORDING_EDGE_HZ, Math.round(controller.getSampleRate() * 0.01)),
                    usable / 10);
                long half = usable / 2 - edge;
                windows = List.of(new Window(center, center - half, center + half));
            }
            else
            {
                windows = plan(mConfiguration.getRanges(), controller.getUsableBandwidth(),
                    controller.getMinimumFrequency(), controller.getMaximumFrequency());
            }

            if(windows.isEmpty())
            {
                throw new SurveyException("No frequency range that the tuner can tune");
            }

            //Starts the tuner's sample stream, which the auto gain measures.  It ignores the samples until a window's
            //detector is running.
            controller.addBufferListener(mBufferListener);

            if(!mRecording && mConfiguration.isAutoGain())
            {
                optimizeGain(windows);

                if(mStopped)
                {
                    throw new InterruptedException();
                }
            }

            if(mConfiguration.isVoiceRecording() && mVoiceContext != null && mPacer == null)
            {
                mVoice = new SurveyVoice(mTuner, mVoiceContext, mModel, mDiskBudget, this::addRecording, mTimeOffset);
            }

            int pass = 0;
            SurveySchedule schedule = null;

            if(windows.size() > 1 && mConfiguration.isMultiPass())
            {
                schedule = new SurveySchedule(windows.size(), mConfiguration.getDwellSeconds() * 1000L,
                    mConfiguration.getMaxWindowMinutes() * 60_000L);
                visitWindows(windows, schedule, end);
            }
            else if(windows.size() == 1)
            {
                Window window = windows.getFirst();
                surveyWindow(window, "Window " + describe(window), end, false);
            }
            else
            {
                while(!mStopped && !isExpired(end))
                {
                    pass++;

                    for(int x = 0; x < windows.size() && !mStopped && !isExpired(end); x++)
                    {
                        surveyWindow(windows.get(x), "Pass " + pass + ", window " + (x + 1) + " of " +
                            windows.size() + ": " + describe(windows.get(x)), end, true);
                    }
                }
            }

            if(mSourceEnded && !mStopped)
            {
                endState = SurveyResults.State.COMPLETE;
                endMessage = "Complete at the end of the recording";
            }
            else if(!mStopped)
            {
                endState = SurveyResults.State.COMPLETE;
                endMessage = pass > 1 ? "Complete after " + pass + " passes" : "Complete";

                if(schedule != null && schedule.getCovered() < windows.size())
                {
                    endMessage = "Complete - time for " + schedule.getCovered() + " of " + windows.size() + " windows";
                }
            }
        }
        catch(SurveyException e)
        {
            endState = SurveyResults.State.ERROR;
            endMessage = e.getMessage();
        }
        catch(InterruptedException e)
        {
            //Stopped
        }
        catch(Exception e)
        {
            mLog.error("Survey error", e);
            endState = SurveyResults.State.ERROR;
            endMessage = "Error: " + e.getMessage();
        }
        finally
        {
            stopAnalyses();
            finishCaptures();

            try
            {
                removeAliases();
            }
            catch(RuntimeException e)
            {
                //The steps after this release the tuner
                mLog.error("Error removing the survey's aliases", e);
            }

            mDetector = null;

            if(mPacer != null)
            {
                //Nothing waits for the replay any more
                mPacer.open();
            }

            if(mAnalysisExecutor != null)
            {
                mAnalysisExecutor.shutdownNow();
                mAnalysisExecutor = null;
            }

            if(mVoice != null)
            {
                mVoice.dispose();
                mVoice = null;
            }

            if(controller != null)
            {
                controller.removeBufferListener(mBufferListener);
            }

            restoreGain();

            if(reserved)
            {
                mTuner.release(RESERVATION);
            }

            long time = now();
            long usage = mDiskBudget.measure();
            mModel.updateSurvey(results -> {
                results.setEndTime(time);
                results.setDiskUsageBytes(usage);
            });
            mModel.setState(endState, mStatusPrefix + endMessage);
            mModel.save();

            for(Listener<SurveyEngine> listener: mCompletionListeners)
            {
                listener.receive(this);
            }
        }
    }

    /**
     * Visits the windows as the schedule says, until the survey ends
     */
    private void visitWindows(List<Window> windows, SurveySchedule schedule, long end) throws Exception
    {
        while(!mStopped && !isExpired(end))
        {
            collectChunkAnalyses();
            List<List<SurveyEntry>> unresolved = new ArrayList<>();

            for(Window window: windows)
            {
                unresolved.add(getUnresolved(window));
            }

            SurveySchedule.Visit visit = schedule.next(unresolved);
            Window window = windows.get(visit.window());
            int progress = mProgress;
            mVisit = visit;

            try
            {
                surveyWindow(window, visit.kind() + ", window " + (visit.window() + 1) + " of " + windows.size() + ": " +
                    describe(window), end, true);
            }
            finally
            {
                mVisit = null;
            }

            schedule.visited(visit, mProgress > progress);
        }
    }

    /**
     * Signals of the window that the survey wants to capture (again), except those being analyzed
     */
    private List<SurveyEntry> getUnresolved(Window window)
    {
        List<SurveyEntry> unresolved = new ArrayList<>();

        for(SurveyEntry entry: mModel.getEntries(window.low(), window.high()))
        {
            if(entry.getStatus() != SurveyEntry.Status.ANALYZING && !isAccounted(entry) &&
               isReachable(entry.getFrequency(), window))
            {
                unresolved.add(entry);
            }
        }

        return unresolved;
    }

    /**
     * Indicates if a visit of the schedule is over: its time is up, or it had its shortest time and there's no signal
     * to stay for.  A refinement visit also stays for signals that are off the air.
     * @param window visited
     * @param millis that the visit lasted
     */
    private boolean isVisitOver(Window window, long millis)
    {
        if(millis >= mVisit.maximumMillis())
        {
            return true;
        }

        if(mVisit.kind() == SurveySchedule.Kind.DISCOVERY || millis < mVisit.minimumMillis() ||
           (mVoice != null && mVoice.getChannelCount() > 0))
        {
            return false;
        }

        synchronized(mAnalyses)
        {
            if(!mAnalyses.isEmpty())
            {
                return false;
            }
        }

        long active = now() - ACTIVE_MILLIS;

        for(SurveyEntry entry: getUnresolved(window))
        {
            if(mVisit.kind() == SurveySchedule.Kind.REFINEMENT || entry.getLastSeen() >= active)
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Indicates if so many chunk analyses wait, while the survey visits its windows, that more captures would only wait
     * longer
     */
    private boolean isBacklogged()
    {
        if(mVisit == null)
        {
            return false;
        }

        synchronized(mChunkAnalyses)
        {
            return mChunkAnalyses.size() >= BACKLOG_PER_THREAD * Math.max(1, mConfiguration.getMaxConcurrentAnalyses());
        }
    }

    private static String describe(Window window)
    {
        return MHZ.format(window.low() / 1E6) + " - " + MHZ.format(window.high() / 1E6) + " MHz";
    }

    /**
     * Sets the tuner's manual gain for the survey's windows before the survey starts.  The gain optimizer measures the
     * strongest narrowband signal in each window over the tuner's gain steps.  The survey uses the lowest gain chosen
     * for any window, so that no window overloads the tuner.  When no window gives a result, the tuner keeps its gain
     * settings.  The settings from before are restored when the survey ends.
     * @param windows of the survey
     */
    private void optimizeGain(List<Window> windows) throws InterruptedException
    {
        TunerController controller = mTuner.getTunerController();
        GainLadder original = controller.getGainLadder();

        if(original == null)
        {
            mLog.info("Survey auto gain skipped - the tuner doesn't support manual gain optimization");
            return;
        }

        try
        {
            //Remembers the gain settings for the end of the survey
            original.prepare();
        }
        catch(SourceException e)
        {
            mLog.warn("Survey auto gain skipped - couldn't switch the tuner to manual gain: " + e.getMessage());
            return;
        }

        mOriginalGain = original;
        int lowest = -1;

        try
        {
            for(int x = 0; x < windows.size() && !mStopped; x++)
            {
                Window window = windows.get(x);
                String position = "Auto gain" + (windows.size() > 1 ? ", window " + (x + 1) + " of " +
                    windows.size() : "") + ": " + describe(window);

                if(controller.getFrequency() != window.center())
                {
                    try
                    {
                        controller.setFrequency(window.center());
                    }
                    catch(SourceException e)
                    {
                        mLog.warn("Survey auto gain unable to tune to " + window.center() + ": " + e.getMessage());
                        continue;
                    }

                    Thread.sleep(SETTLE_MILLIS);
                }

                GainOptimizer optimizer = new GainOptimizer(controller.getGainLadder(),
                    controller.getNoiseFloorEstimator(), Collections::emptySortedSet,
                    message -> setStatus(position + " - " + message));
                mGainOptimizer = optimizer;

                if(mStopped)
                {
                    break;
                }

                setStatus(position);
                GainOptimizer.Result result = optimizer.run();
                mGainOptimizer = null;
                mLog.info("Survey auto gain " + describe(window) + " - " + result.message());

                if(result.status() == GainOptimizer.Status.OPTIMIZED)
                {
                    lowest = lowest < 0 ? result.step() : Math.min(lowest, result.step());
                }
            }

            if(mStopped)
            {
                return;
            }

            if(lowest >= 0)
            {
                GainLadder ladder = controller.getGainLadder();
                ladder.setStep(lowest);
                setStatus("Auto gain set to " + ladder.getStepLabel(lowest));
            }
            else
            {
                restoreGain();
                setStatus("Auto gain found no usable signal - the tuner keeps its gain settings");
            }
        }
        catch(SourceException e)
        {
            mLog.warn("Survey auto gain couldn't apply the gain: " + e.getMessage());
            restoreGain();
        }
        finally
        {
            mGainOptimizer = null;
        }
    }

    /**
     * Restores the tuner's gain settings from before the auto gain, if it changed them
     */
    private void restoreGain()
    {
        GainLadder original = mOriginalGain;
        mOriginalGain = null;

        if(original != null)
        {
            try
            {
                original.restore();
            }
            catch(Exception e)
            {
                mLog.warn("Survey couldn't restore the tuner's gain settings: " + e.getMessage());
            }
        }
    }

    /**
     * Waits for the scheduled start time, and then for the tuner when it is in use, until the scheduled end time
     */
    private void waitForSchedule() throws SurveyException, InterruptedException
    {
        long start = mConfiguration.getScheduleStart();
        long end = mConfiguration.getScheduleEnd();

        if(end <= System.currentTimeMillis())
        {
            throw new SurveyException("The scheduled end time has passed");
        }

        if(System.currentTimeMillis() < start)
        {
            mModel.setState(SurveyResults.State.WAITING, "Starts at " + SCHEDULE_TIME.format(Instant.ofEpochMilli(start)) +
                ", ends at " + SCHEDULE_TIME.format(Instant.ofEpochMilli(end)));

            while(!mStopped && System.currentTimeMillis() < start)
            {
                Thread.sleep(Math.min(1000, Math.max(1, start - System.currentTimeMillis())));
            }
        }

        //An unattended survey waits for the tuner rather than failing
        while(!mStopped && (mTuner.getChannelSourceManager().getTunerChannelCount() > 0 ||
            (mTuner.isReserved() && !RESERVATION.equals(mTuner.getReservation()))))
        {
            if(System.currentTimeMillis() >= end)
            {
                throw new SurveyException("The tuner was in use for the whole schedule");
            }

            mModel.setState(SurveyResults.State.WAITING, "Waiting for the tuner, which is in use - ends at " +
                SCHEDULE_TIME.format(Instant.ofEpochMilli(end)));
            Thread.sleep(TUNER_RETRY_MILLIS);
        }
    }

    /**
     * End time of the survey, or 0 when it runs until stopped
     */
    private long getEndTime(long start)
    {
        return switch(mConfiguration.getRunMode())
        {
            case DURATION -> start + mConfiguration.getDurationMinutes() * 60_000L;
            case SCHEDULED -> mConfiguration.getScheduleEnd();
            default -> 0;
        };
    }

    private static boolean isExpired(long end)
    {
        return end > 0 && System.currentTimeMillis() >= end;
    }

    /**
     * Parks the tuner on a window and surveys it: finds the signals on the air, analyzes and records them while
     * they're on the air, and adds each dwell's activity.  Returns when the survey ends, or when it may leave the
     * window and has accounted for its signals.
     * @param window to survey
     * @param position of the window, for the status
     * @param end time of the survey, or 0
     * @param mayLeave true when the survey has other windows to go to
     */
    private void surveyWindow(Window window, String position, long end, boolean mayLeave) throws Exception
    {
        TunerController controller = mTuner.getTunerController();

        if(!mRecording && controller.getFrequency() != window.center())
        {
            //Voice channels can't move with the tuner
            if(mVoice != null)
            {
                mVoice.stopAll();
            }

            Runnable beforeRetune = mBeforeRetune;

            if(beforeRetune != null)
            {
                beforeRetune.run();
            }

            try
            {
                controller.setFrequency(window.center());
            }
            catch(SourceException e)
            {
                mLog.warn("Survey unable to tune to " + window.center() + ": " + e.getMessage());
                setStatus(position + " - unable to tune");
                Thread.sleep(POLL_MILLIS);
                return;
            }

            Thread.sleep(SETTLE_MILLIS);
        }

        if(!mRecording)
        {
            //Otherwise a channel at the edge of the window, or beside the tuner's center, moves the tuner to fit it in,
            //and every frequency detected after that is wrong
            controller.setFrequencyHeld(true);
        }

        mWindow = window;
        long dwellMillis = mConfiguration.getDwellSeconds() * 1000L;
        long windowStart = System.currentTimeMillis();
        long lastNewSignal = windowStart;
        long cycleStart = windowStart;
        int dwells = 0;
        long center = controller.getFrequency();
        double sampleRate = controller.getSampleRate();
        BandActivityDetector detector = createDetector(controller);
        mWideband = new SurveyWideband(controller.getSampleRate(), controller.getFrequency());
        mPreTrigger = new SurveyPreTrigger(controller.getSampleRate(), controller.getFrequency());
        mDetector = detector;
        long lastElapsed = 0;
        boolean drained = false;

        try
        {
            while(true)
            {
                pause();
                boolean finishing = mStopped || isExpired(end) || mSourceEnded;

                //A fast replay is ahead of its channels: let them process the samples still queued, and look once more
                //at the captures and analyses, but not for new signals, which the recording's last moments don't have
                boolean draining = false;

                if(finishing && !mStopped && mSourceEnded && mPacer != null && !drained)
                {
                    drained = true;
                    draining = true;
                    finishing = false;
                    Thread.sleep(REPLAY_DRAIN_MILLIS);
                }

                List<BandActivityDetector.DetectedSignal> signals = new ArrayList<>();
                long elapsed;
                long samplePosition;

                synchronized(detector)
                {
                    elapsed = detector.getElapsedMillis();
                    samplePosition = mPreTrigger.getPosition();

                    for(BandActivityDetector.DetectedSignal signal: detector.getSignals())
                    {
                        if(signal.frequency() >= window.low() && signal.frequency() <= window.high() &&
                            !mAliases.isAlias(signal.frequency(), center, sampleRate))
                        {
                            signals.add(signal);
                        }
                    }
                }

                //A transmission that began and ended since the last look counts too
                long recentMillis = Math.max(ON_AIR_MILLIS, elapsed - lastElapsed);
                lastElapsed = elapsed;
                int onAirCount = 0;

                //Signals beside the identified signals in each detection, which the detection didn't split apart, with
                //the width of the gap they're in
                List<BandActivityDetector.DetectedSignal> residuals = new ArrayList<>();
                List<Double> searchBandwidths = new ArrayList<>();

                if(!finishing && !draining)
                {
                    for(BandActivityDetector.DetectedSignal signal: signals)
                    {
                        if(signal.quietMillis() <= recentMillis)
                        {
                            List<long[]> known = getKnownSignals(signal);
                            List<BandActivityDetector.DetectedSignal> beside;

                            synchronized(detector)
                            {
                                beside = detector.getResiduals(signal, known);
                            }

                            for(BandActivityDetector.DetectedSignal residual: beside)
                            {
                                if(mAliases.isAlias(residual.frequency(), center, sampleRate))
                                {
                                    continue;
                                }

                                residuals.add(residual);
                                searchBandwidths.add(getResidualSearchBandwidth(residual.frequency(), known));
                            }
                        }
                    }
                }

                if(!finishing)
                {
                    Set<Integer> recent = new LinkedHashSet<>();
                    Set<Integer> onAir = new LinkedHashSet<>();
                    Map<Integer,Long> onsets = new HashMap<>();

                    for(BandActivityDetector.DetectedSignal signal: signals)
                    {
                        if(!draining && signal.quietMillis() <= recentMillis)
                        {
                            mAliases.heard(signal.frequency(), center, sampleRate);
                            SurveyModel.Tracked tracked = mModel.track(signal, now());
                            noteActivity(tracked.id(), signal, elapsed, samplePosition, recent, onAir, onsets);

                            if(tracked.created())
                            {
                                lastNewSignal = System.currentTimeMillis();
                                mProgress++;
                            }
                        }
                    }

                    for(int x = 0; x < residuals.size(); x++)
                    {
                        if(residuals.get(x).quietMillis() <= recentMillis)
                        {
                            mAliases.heard(residuals.get(x).frequency(), center, sampleRate);
                            SurveyModel.Tracked tracked = mModel.track(residuals.get(x), now(), searchBandwidths.get(x));
                            noteActivity(tracked.id(), residuals.get(x), elapsed, samplePosition, recent, onAir, onsets);

                            if(tracked.created())
                            {
                                lastNewSignal = System.currentTimeMillis();
                                mProgress++;
                            }
                        }
                    }

                    onAirCount = onAir.size();
                    collectAnalyses();
                    collectChunkAnalyses();
                    updateCaptures(recent, onsets);

                    //A live analysis takes longer than a discovery visit
                    if(!isBacklogged() && (mVisit == null || mVisit.kind() != SurveySchedule.Kind.DISCOVERY))
                    {
                        startAnalyses(onAir);
                    }

                    if(mAnalysisExecutor instanceof SurveyAnalysisPool pool)
                    {
                        int live;

                        synchronized(mAnalyses)
                        {
                            live = mAnalyses.size();
                        }

                        boolean delayed = mLastDeliveryDelay != 0 &&
                            System.nanoTime() - mLastDeliveryDelay < TimeUnit.SECONDS.toNanos(2);
                        pool.adjust(live, delayed, mDiskBudget.isFull(0));
                    }

                    updateVoice(window);
                }

                boolean leaving = mVisit != null && isVisitOver(window, System.currentTimeMillis() - windowStart);

                if(elapsed >= dwellMillis || finishing || leaving)
                {
                    if(elapsed > 0)
                    {
                        List<BandActivityDetector.DetectedSignal> detections = new ArrayList<>(signals);
                        detections.addAll(residuals);
                        mModel.addDetections(detections, window.low(), window.high(), elapsed, now());
                        mModel.consolidate(window.low(), window.high());
                        dwells++;
                    }

                    long usage = mDiskBudget.measure();
                    mModel.updateSurvey(results -> results.setDiskUsageBytes(usage));

                    if(finishing || leaving)
                    {
                        return;
                    }

                    detector = createDetector(controller);
                    mDetector = detector;
                    lastElapsed = 0;
                    cycleStart = System.currentTimeMillis();
                }
                else if(elapsed == 0 && System.currentTimeMillis() - cycleStart > dwellMillis * 2 + 5000)
                {
                    setStatus(position + " - no samples from the tuner");

                    if(mayLeave)
                    {
                        return;
                    }

                    continue;
                }

                long now = System.currentTimeMillis();
                boolean timeUp = mConfiguration.getMaxWindowMinutes() > 0 &&
                    now - windowStart >= mConfiguration.getMaxWindowMinutes() * 60_000L;

                if(mVisit == null && mayLeave && dwells > 0 && (timeUp ||
                    (now - lastNewSignal >= dwellMillis && isAccounted(window))))
                {
                    return;
                }

                setStatus(position + describeProgress() + " - " + describeActivity(onAirCount, window));
            }
        }
        finally
        {
            mDetector = null;
            mWideband = null;
            mPreTrigger = null;
            stopAnalyses();

            if(mVisit != null)
            {
                leaveCaptures();
            }
            else
            {
                finishCaptures();
            }

            mWindow = null;
            controller.setFrequencyHeld(false);
        }
    }

    /**
     * Indicates if the tuner can deliver the frequency's channel while it's tuned to the window: the whole channel is
     * within the tuner's usable bandwidth, and clear of its center where that isn't usable.  Always true for a
     * recording.
     */
    private boolean isReachable(long frequency, Window window)
    {
        if(mRecording || window == null)
        {
            return true;
        }

        TunerController controller = mTuner.getTunerController();
        long distance = Math.abs(frequency - window.center());
        long half = LiveSignalAnalysis.CHANNEL_BANDWIDTH / 2;
        return distance + half <= controller.getUsableHalfBandwidth() && (!controller.hasMiddleUnusableBandwidth() ||
            distance - half > controller.getMiddleUnusableHalfBandwidth());
    }

    /**
     * Notes a signal active since the last look
     * @param id of the signal's entry
     * @param signal detected
     * @param elapsed time of the detector
     * @param position in the kept tuner samples at the look
     * @param recent signals active since the last look, to add to
     * @param onAir signals still on the air, to add to
     * @param onsets positions of the starts of the transmissions, to add to
     */
    private void noteActivity(int id, BandActivityDetector.DetectedSignal signal, long elapsed, long position,
                              Set<Integer> recent, Set<Integer> onAir, Map<Integer,Long> onsets)
    {
        recent.add(id);

        if(signal.quietMillis() <= ON_AIR_MILLIS)
        {
            onAir.add(id);
        }

        //A signal that was on when the detector started has no start to go back to
        if(signal.onsetMillis() < elapsed)
        {
            double sampleRate = mTuner.getTunerController().getSampleRate();
            onsets.put(id, position - Math.round(signal.onsetMillis() * sampleRate / 1000.0));
        }
    }

    private BandActivityDetector createDetector(TunerController controller)
    {
        double dcGuard = controller.hasMiddleUnusableBandwidth() ? controller.getMiddleUnusableHalfBandwidth() * 2.0 : 0;
        return new BandActivityDetector(controller.getSampleRate(), controller.getFrequency(),
            controller.getUsableBandwidth(), dcGuard, mConfiguration.getThresholdDb());
    }

    /**
     * Status of the window's activity
     */
    private String describeActivity(int onAir, Window window)
    {
        int analyzing;
        int capturing;

        synchronized(mAnalyses)
        {
            analyzing = mAnalyses.size();
        }

        synchronized(mChunkAnalyses)
        {
            analyzing += mChunkAnalyses.size();
        }

        synchronized(mCaptures)
        {
            capturing = mCaptures.size();
        }

        int pending = 0;

        for(SurveyEntry entry: mModel.getEntries(window.low(), window.high()))
        {
            if(!isAccounted(entry))
            {
                pending++;
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append(onAir).append(" on the air");

        if(analyzing > 0)
        {
            sb.append(", analyzing ").append(analyzing);
        }

        if(capturing > 0)
        {
            sb.append(", capturing ").append(capturing);
        }

        if(pending > 0)
        {
            sb.append(", ").append(pending).append(" waiting to be on the air");
        }

        if(mVoice != null && mVoice.getChannelCount() > 0)
        {
            sb.append(", ").append(mVoice.getChannelCount()).append(" voice channel")
                .append(mVoice.getChannelCount() == 1 ? "" : "s");
        }

        return sb.toString();
    }

    /**
     * Place in a recording replayed as fast as possible, e.g. ", at 12:30 of 45:00 (27%)", or empty
     */
    private String describeProgress()
    {
        double sampleRate = mReplaySampleRate;

        if(mPacer == null || sampleRate <= 0)
        {
            return "";
        }

        long elapsed = Math.round(mPacer.getFramesSent() * 1000.0 / sampleRate);
        StringBuilder sb = new StringBuilder(", at ").append(formatDuration(elapsed));

        if(mRecordingLengthMillis > 0)
        {
            sb.append(" of ").append(formatDuration(mRecordingLengthMillis)).append(" (")
                .append(Math.min(100, Math.round(100.0 * elapsed / mRecordingLengthMillis))).append("%)");
        }

        return sb.toString();
    }

    /**
     * Duration as m:ss, or h:mm:ss
     */
    static String formatDuration(long millis)
    {
        long seconds = Math.max(0, millis) / 1000;
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long remainder = seconds % 60;
        return hours > 0 ? String.format("%d:%02d:%02d", hours, minutes, remainder) :
            String.format("%d:%02d", minutes, remainder);
    }

    /**
     * Shows the survey's status, when it changed
     */
    private void setStatus(String status)
    {
        String text = mStatusPrefix + status;
        long wall = System.currentTimeMillis();

        //A fast replay's progress changes many times a second
        if(!Objects.equals(text, mLastStatus) && (mPacer == null || wall - mLastStatusTime >= STATUS_INTERVAL_MILLIS))
        {
            mLastStatus = text;
            mLastStatusTime = wall;
            mModel.setState(SurveyResults.State.RUNNING, text);
        }
    }

    /**
     * Indicates if the survey accounted for every signal in the window, and isn't analyzing any
     */
    private boolean isAccounted(Window window)
    {
        synchronized(mAnalyses)
        {
            if(!mAnalyses.isEmpty())
            {
                return false;
            }
        }

        synchronized(mChunkAnalyses)
        {
            if(!mChunkAnalyses.isEmpty())
            {
                return false;
            }
        }

        for(SurveyEntry entry: mModel.getEntries(window.low(), window.high()))
        {
            if(!isAccounted(entry) && isReachable(entry.getFrequency(), window))
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Indicates if the survey is done with the entry: it needs no more analyses, and no more captured baseband while
     * there's room for it
     */
    private boolean isAccounted(SurveyEntry entry)
    {
        if(entry.getStatus() == SurveyEntry.Status.ANALYZING || needsAnalysis(entry))
        {
            return false;
        }

        return !wantsCapture(entry, mConfiguration) || mDiskBudget.getRoomFor(getChunkBytes()) == 0;
    }

    /**
     * Expected size of a chunk
     */
    private long getChunkBytes()
    {
        return SurveyChannelCapture.estimateBytes(mConfiguration.getAnalysisSeconds() * 1000L);
    }

    /**
     * Runs voice channels for the identified signals in the window
     */
    private void updateVoice(Window window)
    {
        if(mVoice != null)
        {
            mVoice.update(mModel.getEntries(window.low(), window.high()), mConfiguration.getMaxVoiceChannels());
        }
    }

    /**
     * Adds a call recording to the entry at its channel frequency
     */
    private void addRecording(long frequency, SurveyRecording recording)
    {
        Integer id = mModel.findEntry(frequency);

        if(id != null)
        {
            mModel.updateEntry(id, entry -> entry.getRecordings().add(recording));
        }
        else
        {
            mLog.debug("Survey call recording at " + frequency + " has no entry: " + recording.path());
        }
    }

    /**
     * Indicates if the survey keeps the captured baseband of the entry: a signal that no decoder identified, or one that
     * a decoder identified, as the configuration says.  Not a wideband signal, which a 50 kHz channel doesn't capture
     * usefully.
     */
    static boolean isKept(SurveyEntry entry, SurveyConfiguration configuration)
    {
        if(SurveyFingerprint.WIDEBAND.equals(entry.getProtocol()))
        {
            return false;
        }

        return entry.getStatus() == SurveyEntry.Status.IDENTIFIED ? configuration.isKeepIdentifiedBaseband() :
            configuration.isKeepUnknownBaseband();
    }

    /**
     * Captured baseband of the entry, in milliseconds of signal
     */
    static long getBasebandMillis(SurveyEntry entry)
    {
        long millis = 0;

        for(SurveyRecording recording: entry.getRecordings())
        {
            if(recording.type() == SurveyRecording.Type.BASEBAND)
            {
                millis += recording.durationMillis();
            }
        }

        return millis;
    }

    /**
     * Indicates if the entry's channel baseband is captured: it needs analysis, or it's analyzed and the survey keeps
     * more of its baseband than it has
     */
    static boolean wantsCapture(SurveyEntry entry, SurveyConfiguration configuration)
    {
        if(needsAnalysis(entry))
        {
            return true;
        }

        if(entry.getStatus() == SurveyEntry.Status.ANALYZING || entry.getAnalyses() == 0)
        {
            return false;
        }

        return isKept(entry, configuration) &&
            getBasebandMillis(entry) < configuration.getBasebandSeconds() * 1000L;
    }

    /**
     * Updates the captures: tells them which signals are on the air, takes their finished chunks, finishes those no
     * longer wanted or all of them at the disk limit, and starts captures of the signals on the air that want one
     * @param onAir signals active since the last look
     * @param onsets positions in the kept tuner samples where the signals' transmissions start, for those that have one
     */
    private void updateCaptures(Set<Integer> onAir, Map<Integer,Long> onsets)
    {
        //The samples' own time, without the offset to a recording's time
        long time = now() - mTimeOffset;
        Map<Integer,SurveyChannelCapture> finished = new LinkedHashMap<>();
        Map<Integer,SurveyChannelCapture> running;

        synchronized(mCaptures)
        {
            running = new LinkedHashMap<>(mCaptures);
        }

        long pendingBytes = 0;

        for(Map.Entry<Integer,SurveyChannelCapture> entry: running.entrySet())
        {
            SurveyChannelCapture capture = entry.getValue();
            capture.setOnAir(onAir.contains(entry.getKey()), time);

            for(SurveyChannelCapture.Chunk chunk: capture.takeChunks())
            {
                addChunk(entry.getKey(), capture, chunk);
            }

            pendingBytes += capture.getPendingBytes();
            SurveyEntry surveyEntry = mModel.getEntry(entry.getKey());
            boolean analyzing;

            synchronized(mChunkAnalyses)
            {
                analyzing = mChunkAnalyses.containsKey(entry.getKey());
            }

            //A chunk being analyzed may not be the last: keep capturing until its result is in
            if(surveyEntry == null || (!analyzing && !wantsCapture(surveyEntry, mConfiguration)))
            {
                finished.put(entry.getKey(), capture);
            }
        }

        boolean full = !running.isEmpty() && mDiskBudget.isFull(pendingBytes);

        if(full)
        {
            finished.putAll(running);
        }

        if(!finished.isEmpty())
        {
            synchronized(mCaptures)
            {
                mCaptures.keySet().removeAll(finished.keySet());
            }

            finishCaptures(finished);
        }

        if(full)
        {
            mDiskBudget.measure();
            reportDiskLimit();
            return;
        }

        long chunkMillis = mConfiguration.getAnalysisSeconds() * 1000L;
        int limit = getCaptureLimit();
        List<SurveyEntry> waiting = new ArrayList<>();

        for(Integer id: onAir)
        {
            SurveyEntry entry = mModel.getEntry(id);

            synchronized(mCaptures)
            {
                if(entry != null && !mCaptures.containsKey(id) && wantsCapture(entry, mConfiguration) &&
                   isReachable(entry.getFrequency(), mWindow))
                {
                    waiting.add(entry);
                }
            }
        }

        if(isBacklogged())
        {
            return;
        }

        waiting.sort(CAPTURE_ORDER);
        yieldCaptures(waiting, limit);

        for(SurveyEntry entry: waiting)
        {
            synchronized(mCaptures)
            {
                if(mCaptures.size() >= limit)
                {
                    return;
                }

                if(mAdaptive)
                {
                    synchronized(mChunkAnalyses)
                    {
                        //Defer admission before opening a file. Existing captures can drain without blocking.
                        if(mChunkAnalyses.size() + mCaptures.size() >= mChunkCapacity)
                        {
                            return;
                        }
                    }
                }

                if(mDiskBudget.getRoomFor(getChunkBytes()) <= mCaptures.size())
                {
                    reportDiskLimit();
                    return;
                }

                SurveyChannelCapture capture = new SurveyChannelCapture(mTuner, entry.getFrequency(),
                    mModel.getFolder(), mTimeOffset, chunkMillis);

                Long onset = onsets.get(entry.getId());
                //Null when the transmission started longer ago than the samples are kept
                SurveyPreTrigger.Segment preTrigger = onset != null ? mPreTrigger.open(onset, PRE_TRIGGER_MARGIN_MILLIS) :
                    null;
                capture.setOnAir(true, time);

                if(capture.start(mWideband, preTrigger))
                {
                    mCaptures.put(entry.getId(), capture);
                }
                else if(preTrigger != null)
                {
                    preTrigger.discard();
                }
            }
        }
    }

    /**
     * Most signals captured at once.  A recording replayed as fast as possible waits for its captures and their
     * analyses, so it captures every signal it can, up to the hard limit.  A live tuner, or a recording replayed in
     * real time, keeps up with the clock, so the configured limit applies.
     */
    private int getCaptureLimit()
    {
        return mPacer != null ? SurveyConfiguration.MAXIMUM_CONCURRENT_CAPTURES :
            Math.max(1, mConfiguration.getMaxConcurrentCaptures());
    }

    /**
     * Number of analyses tried on the signal, whether or not they found it
     */
    static int getAttempts(SurveyEntry entry)
    {
        return entry.getAnalyses() + entry.getMissedAnalyses();
    }

    /**
     * Ranges in Hertz, {low, high}, of the identified signals that overlap the detected signal
     */
    private List<long[]> getKnownSignals(BandActivityDetector.DetectedSignal signal)
    {
        long half = Math.round(signal.bandwidth() / 2.0);
        long reach = Math.round(MAXIMUM_KNOWN_WIDTH_HZ / 2.0);
        List<long[]> known = new ArrayList<>();

        for(SurveyEntry entry: mModel.getEntries(signal.frequency() - half - reach,
            signal.frequency() + half + reach))
        {
            long[] range = getKnownRange(entry);

            if(range != null && range[1] >= signal.frequency() - half && range[0] <= signal.frequency() + half)
            {
                known.add(range);
            }
        }

        return known;
    }

    /**
     * Range in Hertz, {low, high}, that an identified signal occupies, or null when the entry isn't identified
     */
    static long[] getKnownRange(SurveyEntry entry)
    {
        String protocol = entry.getProtocol();

        if((entry.getStatus() != SurveyEntry.Status.IDENTIFIED && entry.getStatus() != SurveyEntry.Status.POSSIBLE) ||
           protocol == null || protocol.equals(SurveyFingerprint.UNKNOWN) || protocol.equals(SurveyFingerprint.CARRIER) ||
           protocol.equals(SurveyFingerprint.WIDEBAND) || !(entry.getBandwidth() > 0))
        {
            return null;
        }

        long half = Math.round(Math.min(SurveyFingerprint.getOccupiedBandwidth(entry), MAXIMUM_KNOWN_WIDTH_HZ) / 2.0);
        return new long[]{entry.getFrequency() - half, entry.getFrequency() + half};
    }

    /**
     * Width that a signal found beside known signals searches: the gap between them, centered on the signal, so its
     * analyses don't find its stronger neighbors, and at least MINIMUM_SEARCH_HZ.  0, the whole analysis channel, when
     * the known signals are far enough away to be outside it anyway.
     * @param frequency of the signal in Hertz
     * @param known ranges in Hertz of the identified signals beside it
     */
    static double getResidualSearchBandwidth(long frequency, List<long[]> known)
    {
        long nearest = Long.MAX_VALUE;

        for(long[] range: known)
        {
            long distance = frequency < range[0] ? range[0] - frequency : frequency > range[1] ? frequency - range[1] : 0;
            nearest = Math.min(nearest, distance);
        }

        double width = Math.max(MINIMUM_SEARCH_HZ, 2.0 * nearest);
        return width >= LiveSignalAnalysis.CHANNEL_SPECIFICATION.getMinimumSampleRate() *
            LiveSignalAnalysis.USABLE_BANDWIDTH_SHARE ? 0 : width;
    }

    /**
     * Order in which waiting signals get a capture: the signals not yet analyzed first, then those tried least, and
     * among equals the one waiting longest
     */
    static final Comparator<SurveyEntry> CAPTURE_ORDER = Comparator.comparingInt(SurveyEngine::getAttempts)
        .thenComparingLong(SurveyEntry::getFirstSeen);

    /**
     * Finishes captures of signals already analyzed, e.g. retries of an unidentified signal or baseband kept of an
     * identified one, to make room for the waiting signals that haven't been analyzed at all.  A capture whose chunk
     * is being analyzed is left to finish.
     * @param waiting signals that want a capture, in capture order
     * @param limit of captures at once
     */
    private void yieldCaptures(List<SurveyEntry> waiting, int limit)
    {
        int untried = 0;

        for(SurveyEntry entry: waiting)
        {
            if(getAttempts(entry) == 0)
            {
                untried++;
            }
        }

        Map<Integer,SurveyChannelCapture> yielded = new LinkedHashMap<>();

        synchronized(mCaptures)
        {
            int needed = untried - (limit - mCaptures.size());

            if(needed <= 0)
            {
                return;
            }

            List<SurveyEntry> tried = new ArrayList<>();

            for(Integer id: mCaptures.keySet())
            {
                SurveyEntry entry = mModel.getEntry(id);
                boolean analyzing;

                synchronized(mChunkAnalyses)
                {
                    analyzing = mChunkAnalyses.containsKey(id);
                }

                if(entry != null && !analyzing && getAttempts(entry) > 0)
                {
                    tried.add(entry);
                }
            }

            //The signals tried most give way first
            tried.sort(CAPTURE_ORDER.reversed());

            for(int x = 0; x < Math.min(needed, tried.size()); x++)
            {
                int id = tried.get(x).getId();
                yielded.put(id, mCaptures.remove(id));
            }
        }

        if(!yielded.isEmpty())
        {
            finishCaptures(yielded);
        }
    }

    /**
     * Stops the captures and takes their last chunks
     */
    private void finishCaptures(Map<Integer,SurveyChannelCapture> captures)
    {
        for(Map.Entry<Integer,SurveyChannelCapture> entry: captures.entrySet())
        {
            entry.getValue().stop();

            for(SurveyChannelCapture.Chunk chunk: entry.getValue().takeChunks())
            {
                addChunk(entry.getKey(), entry.getValue(), chunk);
            }
        }
    }

    /**
     * Ends the window's captures: stops them, waits for the analyses of their chunks, and keeps or deletes the
     * captured baseband
     */
    private void finishCaptures()
    {
        stopCaptures();
        long deadline = System.currentTimeMillis() + ANALYSIS_WAIT_MILLIS;

        while(!mStopped && System.currentTimeMillis() < deadline)
        {
            collectChunkAnalyses();

            //Live work has stopped. Keep adjusting while the final queued recordings drain.
            if(mAnalysisExecutor instanceof SurveyAnalysisPool pool)
            {
                pool.adjust(0, false, false);
            }

            synchronized(mChunkAnalyses)
            {
                if(mChunkAnalyses.isEmpty())
                {
                    break;
                }
            }

            try
            {
                Thread.sleep(100);
            }
            catch(InterruptedException e)
            {
                Thread.currentThread().interrupt();
                break;
            }
        }

        cancelChunkAnalyses();
        settleBaseband();
    }

    /**
     * Ends a visit's captures: stops them, and keeps or deletes the captured baseband of the signals that aren't being
     * analyzed.  The analyses go on while the tuner is on other windows.  The captures' channels are released, so
     * nothing of them moves with the tuner.
     */
    private void leaveCaptures()
    {
        stopCaptures();
        collectChunkAnalyses();
        settleBaseband();
    }

    private void stopCaptures()
    {
        Map<Integer,SurveyChannelCapture> captures;

        synchronized(mCaptures)
        {
            captures = new LinkedHashMap<>(mCaptures);
            mCaptures.clear();
        }

        finishCaptures(captures);
    }

    /**
     * Adds a finished chunk to its entry as a baseband recording, and analyzes it when the entry needs analysis
     */
    private void addChunk(int id, SurveyChannelCapture capture, SurveyChannelCapture.Chunk chunk)
    {
        if(chunk.durationMillis() < MINIMUM_CHUNK_MILLIS)
        {
            delete(chunk.file());
            return;
        }

        mDiskBudget.recorded(chunk.bytes());
        String relative = mModel.getFolder().relativize(chunk.file()).toString().replace('\\', '/');
        SurveyRecording recording = new SurveyRecording(SurveyRecording.Type.BASEBAND, relative, chunk.start(),
            chunk.durationMillis(), chunk.bytes());
        Integer target = id;

        //The entry may have been merged into another row while it was captured
        if(!mModel.updateEntry(id, entry -> entry.getRecordings().add(recording)))
        {
            target = mModel.findEntry(capture.getFrequency());

            if(target == null || !mModel.updateEntry(target, entry -> entry.getRecordings().add(recording)))
            {
                delete(chunk.file());
                return;
            }
        }

        synchronized(mUnsettled)
        {
            mUnsettled.add(relative);
        }

        SurveyEntry entry = mModel.getEntry(target);

        if(entry == null || !needsAnalysis(entry) || chunk.durationMillis() < MINIMUM_ANALYSIS_MILLIS ||
           mAnalysisExecutor == null || mStopped)
        {
            return;
        }

        synchronized(mChunkAnalyses)
        {
            if(mChunkAnalyses.containsKey(target))
            {
                return;
            }

            long frequency = capture.getFrequency();
            double searchBandwidth = entry.getSearchBandwidth();
            WidebandSurvey.Result wideband = capture.getWideband();
            String previous = previousProtocol(entry, frequency, chunk.start());
            Future<AnalysisSnapshot> future = mAnalysisExecutor.submit(() -> SurveyChunkAnalysis.analyze(chunk.file(),
                frequency, searchBandwidth, chunk.start(), wideband,
                () -> mStopped || Thread.currentThread().isInterrupted(), previous));
            //A signal that a short chunk or a discovery visit doesn't identify still gets all its analyses
            boolean provisional = chunk.durationMillis() < FULL_ANALYSIS_MILLIS ||
                (mVisit != null && mVisit.kind() == SurveySchedule.Kind.DISCOVERY);
            mChunkAnalyses.put(target, new ChunkAnalysis(future, frequency, now(), provisional, relative,
                chunk.start(), chunk.durationMillis()));
            mProgress++;
        }

        mModel.updateEntry(target, e -> e.setStatus(SurveyEntry.Status.ANALYZING));
    }

    /**
     * Use the existing entry as a short-lived hint. Earlier or overlapping chunks and corrected
     * frequencies must establish their own evidence. No counts or metadata enter the new decoder.
     */
    static String previousProtocol(SurveyEntry entry, long frequency, long start)
    {
        long age = start - entry.getLastAnalyzed();

        if(entry.getFrequency() == frequency && entry.getLastAnalyzed() > 0 && age > 0 &&
            age <= TimeUnit.MINUTES.toMillis(2) && entry.getMissedAnalyses() == 0 &&
            entry.getConfidence() >= SurveyFingerprint.POSSIBLE_SCORE &&
            entry.getBandwidth() <= 25000)
        {
            return entry.getProtocol();
        }

        return null;
    }

    /**
     * Applies the results of the chunk analyses that finished
     */
    private void collectChunkAnalyses()
    {
        Map<Integer,ChunkAnalysis> finished = new LinkedHashMap<>();

        synchronized(mChunkAnalyses)
        {
            Iterator<Map.Entry<Integer,ChunkAnalysis>> it = mChunkAnalyses.entrySet().iterator();

            while(it.hasNext())
            {
                Map.Entry<Integer,ChunkAnalysis> entry = it.next();

                if(entry.getValue().future().isDone())
                {
                    finished.put(entry.getKey(), entry.getValue());
                    it.remove();
                }
            }
        }

        if(finished.isEmpty())
        {
            return;
        }

        long time = now();

        for(Map.Entry<Integer,ChunkAnalysis> entry: finished.entrySet())
        {
            AnalysisSnapshot snapshot = null;

            try
            {
                snapshot = entry.getValue().future().get();
            }
            catch(Exception e)
            {
                mLog.warn("Survey analysis of the captured signal at " + entry.getValue().frequency() + " failed: " +
                    e.getMessage());
            }

            applyAnalysis(entry.getKey(), entry.getValue().frequency(), snapshot, time, entry.getValue().start(),
                entry.getValue().durationMillis(), entry.getValue().provisional());
        }

        mModel.consolidate(Long.MIN_VALUE, Long.MAX_VALUE);
        removeAliases();
    }

    /**
     * Removes the entries that are the tuner's aliases of other entries, with their recordings.  Call only from the
     * survey thread.
     */
    private void removeAliases()
    {
        for(SurveyAliases.Alias alias: mAliases.find(mModel.getEntries(Long.MIN_VALUE, Long.MAX_VALUE)))
        {
            SurveyEntry removed = mModel.removeEntry(alias.entry().getId());

            if(removed != null)
            {
                mLog.info("Survey removed " + removed.getFrequency() + " Hz (" + removed.getProtocol() +
                    "): an alias of the stronger signal at " + alias.source().getFrequency() + " Hz");

                for(SurveyRecording recording: removed.getRecordings())
                {
                    delete(mModel.getFolder().resolve(recording.path()));
                }
            }
        }
    }

    /**
     * Gives up on the chunk analyses still running.  An analysis cut short doesn't count.
     */
    private void cancelChunkAnalyses()
    {
        Map<Integer,ChunkAnalysis> analyses;

        synchronized(mChunkAnalyses)
        {
            analyses = new LinkedHashMap<>(mChunkAnalyses);
            mChunkAnalyses.clear();
        }

        for(Map.Entry<Integer,ChunkAnalysis> entry: analyses.entrySet())
        {
            entry.getValue().future().cancel(true);
            mModel.updateEntry(entry.getKey(), SurveyFingerprint::restoreStatus);
        }

        if(mAnalysisExecutor instanceof SurveyAnalysisPool pool)
        {
            pool.purge();
        }
    }

    /**
     * Keeps or deletes the captured chunks: an entry whose baseband the survey keeps keeps its chunks in time order up
     * to the configured length of signal, and the rest are deleted
     */
    private void settleBaseband()
    {
        Set<String> unsettled;

        synchronized(mUnsettled)
        {
            if(mUnsettled.isEmpty())
            {
                return;
            }

            unsettled = new HashSet<>(mUnsettled);
            mUnsettled.clear();
        }

        Set<String> analyzing = new HashSet<>();

        synchronized(mChunkAnalyses)
        {
            for(ChunkAnalysis analysis: mChunkAnalyses.values())
            {
                analyzing.add(analysis.path());
            }
        }

        long limit = mConfiguration.getBasebandSeconds() * 1000L;
        Set<String> seen = new HashSet<>();

        for(SurveyEntry entry: mModel.getEntries(Long.MIN_VALUE, Long.MAX_VALUE))
        {
            //The analysis reads its chunk, and decides whether the entry's baseband is kept
            if(entry.getRecordings().stream().anyMatch(recording -> analyzing.contains(recording.path())))
            {
                for(SurveyRecording recording: entry.getRecordings())
                {
                    if(unsettled.remove(recording.path()))
                    {
                        synchronized(mUnsettled)
                        {
                            mUnsettled.add(recording.path());
                        }
                    }
                }

                continue;
            }

            boolean keep = isKept(entry, mConfiguration);
            long kept = 0;
            List<SurveyRecording> candidates = new ArrayList<>();

            for(SurveyRecording recording: entry.getRecordings())
            {
                if(recording.type() != SurveyRecording.Type.BASEBAND)
                {
                    continue;
                }

                if(unsettled.contains(recording.path()))
                {
                    candidates.add(recording);
                    seen.add(recording.path());
                }
                else
                {
                    kept += recording.durationMillis();
                }
            }

            candidates.sort(Comparator.comparingLong(SurveyRecording::start));
            Set<String> removed = new HashSet<>();

            for(SurveyRecording recording: candidates)
            {
                if(keep && kept < limit)
                {
                    kept += recording.durationMillis();
                }
                else
                {
                    removed.add(recording.path());
                    delete(mModel.getFolder().resolve(recording.path()));
                }
            }

            if(!removed.isEmpty())
            {
                mModel.updateEntry(entry.getId(), e -> e.getRecordings().removeIf(recording ->
                    recording.type() == SurveyRecording.Type.BASEBAND && removed.contains(recording.path())));
            }
        }

        //Chunks of entries that no longer exist
        for(String path: unsettled)
        {
            if(!seen.contains(path))
            {
                delete(mModel.getFolder().resolve(path));
            }
        }

        long usage = mDiskBudget.measure();
        mModel.updateSurvey(results -> results.setDiskUsageBytes(usage));
    }

    private static void delete(java.nio.file.Path file)
    {
        try
        {
            java.nio.file.Files.deleteIfExists(file);
        }
        catch(Exception e)
        {
            mLog.debug("Unable to delete the survey capture " + file, e);
        }
    }

    /**
     * Tells the user, once, that the survey stopped making recordings at its disk limit
     */
    private void reportDiskLimit()
    {
        if(!mDiskLimitReported)
        {
            mDiskLimitReported = true;
            mLog.info("Survey folder " + mModel.getFolder() + " reached its disk limit of " +
                mConfiguration.getMaxDiskMB() + " MB - no more recordings");
        }
    }

    /**
     * Processes tuner samples on the tuner's thread
     */
    private void receive(INativeBuffer buffer)
    {
        SurveyPreTrigger preTrigger = mPreTrigger;
        BandActivityDetector detector = mDetector;

        if(detector == null)
        {
            return;
        }

        if(mAdaptive && !mRecording && buffer.getTimestamp() > 0 &&
            System.currentTimeMillis() - buffer.getTimestamp() > 100)
        {
            mLastDeliveryDelay = System.nanoTime();
        }

        synchronized(detector)
        {
            if(preTrigger != null)
            {
                preTrigger.receive(buffer);
            }

            SurveyWideband wideband = mWideband;

            if(wideband != null && detector == mDetector)
            {
                wideband.beginBuffer();
            }
            else
            {
                wideband = null;
            }

            Iterator<ComplexSamples> iterator = buffer.iterator();

            while(iterator.hasNext())
            {
                ComplexSamples samples = iterator.next();
                detector.receive(samples);

                if(wideband != null)
                {
                    wideband.receive(samples);
                }
            }
        }
    }

    /**
     * Starts analyses of the signals on the air that need one, up to the concurrency limit, those never analyzed
     * first
     */
    private void startAnalyses(Set<Integer> onAir)
    {
        List<SurveyEntry> pending = new ArrayList<>();

        for(Integer id: onAir)
        {
            SurveyEntry entry = mModel.getEntry(id);

            boolean captured;

            synchronized(mCaptures)
            {
                captured = mCaptures.containsKey(id);
            }

            synchronized(mChunkAnalyses)
            {
                captured |= mChunkAnalyses.containsKey(id);
            }

            //Signals that can't be captured, e.g. at the disk limit, are analyzed live
            if(entry != null && needsAnalysis(entry) && !captured && isReachable(entry.getFrequency(), mWindow))
            {
                pending.add(entry);
            }
        }

        pending.sort(Comparator.comparingInt(SurveyEngine::getAttempts)
            .thenComparing(Comparator.comparingDouble(SurveyEntry::getPeakSnrDb).reversed()));
        int maximum = Math.max(1, mConfiguration.getMaxConcurrentAnalyses());
        long durationMillis = mConfiguration.getAnalysisSeconds() * 1000L;

        for(SurveyEntry entry: pending)
        {
            synchronized(mAnalyses)
            {
                if(mAnalyses.size() >= maximum)
                {
                    return;
                }

                if(mAnalyses.containsKey(entry.getId()))
                {
                    continue;
                }

                AtomicReference<AnalysisSnapshot> result = new AtomicReference<>();
                LiveSignalAnalysis analysis = new LiveSignalAnalysis(mTuner, entry.getFrequency(), durationMillis,
                    snapshot -> {
                        if(snapshot.state() == AnalysisState.COMPLETE || snapshot.state() == AnalysisState.ERROR)
                        {
                            result.compareAndSet(null, snapshot);
                        }
                    });
                mAnalyses.put(entry.getId(), new RunningAnalysis(analysis, System.currentTimeMillis(), result));
                mModel.updateEntry(entry.getId(), e -> e.setStatus(SurveyEntry.Status.ANALYZING));
                analysis.start();
            }
        }
    }

    /**
     * Applies the results of the analyses that finished, and gives up on those that ran far too long
     */
    private void collectAnalyses()
    {
        long timeout = mConfiguration.getAnalysisSeconds() * 3000L + 10_000;
        long wall = System.currentTimeMillis();
        Map<Integer,RunningAnalysis> finished = new LinkedHashMap<>();

        synchronized(mAnalyses)
        {
            Iterator<Map.Entry<Integer,RunningAnalysis>> it = mAnalyses.entrySet().iterator();

            while(it.hasNext())
            {
                Map.Entry<Integer,RunningAnalysis> entry = it.next();
                RunningAnalysis running = entry.getValue();

                if(running.result().get() != null || wall - running.started() > timeout)
                {
                    finished.put(entry.getKey(), running);
                    it.remove();
                }
            }
        }

        long time = now();

        for(Map.Entry<Integer,RunningAnalysis> entry: finished.entrySet())
        {
            entry.getValue().analysis().stop();
            applyAnalysis(entry.getKey(), entry.getValue().analysis().getFrequency(),
                entry.getValue().result().get(), time, entry.getValue().started() + mTimeOffset,
                wall - entry.getValue().started(), false);
        }

        //An analysis gives the signal's channel frequency, which may show it's the same signal as another row
        if(!finished.isEmpty())
        {
            mModel.consolidate(Long.MIN_VALUE, Long.MAX_VALUE);
            removeAliases();
        }
    }

    /**
     * Applies an analysis result to its entry, or to the entry at its frequency when the entry was merged into another
     * row during the analysis.  An analysis that doesn't identify the signal by itself does when it adds enough to the
     * evidence of the analyses before it.
     * @param start time of the first sample analyzed
     * @param durationMillis of the samples analyzed
     * @param provisional true when the analysis only counts if it identifies the signal.  Its evidence counts anyway.
     */
    private void applyAnalysis(int id, long frequency, AnalysisSnapshot snapshot, long time, long start,
                               long durationMillis, boolean provisional)
    {
        java.util.function.Consumer<SurveyEntry> change = e -> {
            boolean usable = snapshot != null && snapshot.state() == AnalysisState.COMPLETE &&
                isWithinSearch(e, snapshot);
            AnalysisSnapshot combined = usable ? SurveyEvidence.accumulate(e, snapshot, start, durationMillis) : null;

            if(provisional && (combined == null || !SurveyChunkAnalysis.isIdentified(combined)))
            {
                SurveyFingerprint.restoreStatus(e);
                return;
            }

            if(combined != null && SurveyFingerprint.hasSignal(combined))
            {
                SurveyFingerprint.apply(e, combined, time, mConfiguration.isTakingOpcodeInventory());
            }
            else
            {
                e.setMissedAnalyses(e.getMissedAnalyses() + 1);
                e.setLastAnalyzed(time);
            }

            SurveyFingerprint.restoreStatus(e);
        };

        if(!mModel.updateEntry(id, change))
        {
            Integer other = mModel.findEntry(frequency);

            if(other != null)
            {
                mModel.updateEntry(other, change);
            }
        }
    }

    /**
     * Indicates if the analysis found the entry's signal: for a signal beside identified signals, a signal within the
     * gap between them, not one of its neighbors
     */
    static boolean isWithinSearch(SurveyEntry entry, AnalysisSnapshot snapshot)
    {
        return entry.getSearchBandwidth() <= 0 || snapshot.channelFrequency() <= 0 ||
            Math.abs(snapshot.channelFrequency() - entry.getFrequency()) <= entry.getSearchBandwidth() / 2.0;
    }

    /**
     * Indicates if the entry is analyzed (again)
     */
    static boolean needsAnalysis(SurveyEntry entry)
    {
        return switch(entry.getStatus())
        {
            //A subsequent capture can reveal the other phase on a P25 traffic frequency.
            case IDENTIFIED -> MixedP25.isSinglePhase(entry.getProtocol()) &&
                ("Traffic".equals(entry.getChannelType()) || "Voice".equals(entry.getChannelType())) &&
                entry.getAnalyses() < MAXIMUM_ANALYSES && entry.getMissedAnalyses() < MAXIMUM_MISSED_ANALYSES;
            case DETECTED, POSSIBLE, UNIDENTIFIED -> entry.getAnalyses() <
                (SurveyEvidence.isPromising(entry) ? MAXIMUM_PROMISING_ANALYSES : MAXIMUM_ANALYSES) &&
                entry.getMissedAnalyses() < MAXIMUM_MISSED_ANALYSES;
            default -> false;
        };
    }

    /**
     * Stops the running analyses, which release their tuner channels.  An analysis cut short doesn't count.
     */
    private void stopAnalyses()
    {
        Map<Integer,RunningAnalysis> analyses;

        synchronized(mAnalyses)
        {
            analyses = new LinkedHashMap<>(mAnalyses);
            mAnalyses.clear();
        }

        for(Map.Entry<Integer,RunningAnalysis> entry: analyses.entrySet())
        {
            entry.getValue().analysis().stop();
            mModel.updateEntry(entry.getKey(), SurveyFingerprint::restoreStatus);
        }
    }

    /**
     * Analysis of a captured chunk
     * @param future of the analysis
     * @param frequency of the signal in Hertz
     * @param started survey time of the analysis' start, in milliseconds since the epoch
     * @param provisional true when the result only counts if it identifies the signal
     * @param path of the chunk in the survey folder
     * @param start time of the chunk's first sample
     * @param durationMillis of the chunk
     */
    private record ChunkAnalysis(Future<AnalysisSnapshot> future, long frequency, long started, boolean provisional,
                                 String path, long start, long durationMillis)
    {
    }

    /**
     * An analysis being run
     */
    private record RunningAnalysis(LiveSignalAnalysis analysis, long started, AtomicReference<AnalysisSnapshot> result)
    {
    }

    /**
     * Plans the tuner windows that cover the ranges.  A range that fits the usable bandwidth has one window at its
     * center.  A wider range has overlapping windows, spread evenly across it.  The windows leave half a channel at the
     * edges of the tuner's bandwidth, so that the channels at the edges of the range are whole.
     *
     * @param ranges to cover
     * @param usableBandwidth of the tuner in Hertz
     * @param minimumFrequency that the tuner can tune
     * @param maximumFrequency that the tuner can tune
     * @return windows, lowest first within each range
     */
    public static List<Window> plan(List<SurveyConfiguration.FrequencyRange> ranges, long usableBandwidth,
                                    long minimumFrequency, long maximumFrequency)
    {
        List<Window> windows = new ArrayList<>();

        if(ranges == null || usableBandwidth <= 0)
        {
            return windows;
        }

        //A tuner with less bandwidth than a few channels has no room for a margin
        long usable = usableBandwidth > 4 * LiveSignalAnalysis.CHANNEL_BANDWIDTH ?
            usableBandwidth - LiveSignalAnalysis.CHANNEL_BANDWIDTH : usableBandwidth;
        long half = usable / 2;

        for(SurveyConfiguration.FrequencyRange range: ranges)
        {
            long low = Math.max(range.minimum(), minimumFrequency);
            long high = Math.min(range.maximum(), maximumFrequency);

            if(high <= low)
            {
                continue;
            }

            long width = high - low;

            if(width <= usable)
            {
                long center = low + width / 2;
                windows.add(new Window(center, low, high));
                continue;
            }

            long step = usable - WINDOW_OVERLAP_HZ;
            int count = (int)Math.ceil((double)(width - usable) / step) + 1;
            double spacing = (double)(width - usable) / (count - 1);

            for(int x = 0; x < count; x++)
            {
                long center = low + half + Math.round(spacing * x);
                windows.add(new Window(center, Math.max(low, center - half), Math.min(high, center + half)));
            }
        }

        return windows;
    }

    /**
     * A tuner window
     * @param center frequency to tune, in Hertz
     * @param low frequency of the window's survey range, in Hertz
     * @param high frequency of the window's survey range, in Hertz
     */
    public record Window(long center, long low, long high)
    {
    }

    /**
     * A survey problem to show the user
     */
    private static class SurveyException extends Exception
    {
        SurveyException(String message)
        {
            super(message);
        }
    }
}
