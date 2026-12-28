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

import io.github.dsheirer.audio.AudioSegment;
import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.source.tuner.Tuner;
import io.github.dsheirer.source.tuner.recording.RecordingTuner;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tools for a signal of the survey shown: listening to it, extracting its channel to a baseband recording, and
 * re-evaluating it from a recording.
 *
 * Listening and extracting from a tuner hold a channel of the tuner, which a live survey's tuner can't move with: the
 * survey calls tunerMoving() before it tunes to another window, which ends them.  A recording's signal is extracted
 * from the whole recording, replayed separately.
 *
 * Methods are synchronized and may be called from any thread.  Completion listeners are called on other threads.
 */
public class SurveySignalTools
{
    private static final Logger mLog = LoggerFactory.getLogger(SurveySignalTools.class);
    /**
     * A re-evaluation starts this long before the signal was first seen, so its start is caught
     */
    static final long REEVALUATION_LEAD_MILLIS = 1000;

    private final SurveyVoice.Context mContext;
    private final Function<Path,RecordingTuner> mRecordingTunerFactory;
    private Listener<AudioSegment> mAudioListener;
    private SurveyListen mListen;
    //Signal listened to, or null.  Read without this object's lock, which starting and stopping a channel hold.
    private volatile SurveyEntry mListening;
    //Told after listening starts, switches or stops, outside of this object's lock
    private final List<Runnable> mListeningListeners = new CopyOnWriteArrayList<>();
    private SurveyBasebandExtraction mExtraction;
    private Tuner mExtractionTuner;
    private int mExtractionId = -1;
    private long mExtractionStart;
    private Consumer<SurveyBasebandExtraction.Result> mExtractionListener;
    //Signals being extracted from a recording, and when each extraction started
    private final Map<Integer,Long> mRecordingExtractionStarts = new HashMap<>();
    //Signals being re-evaluated from a recording
    private final Map<Integer,Reevaluation> mReevaluations = new HashMap<>();
    //Told before a tuner moves, outside of this object's lock
    private final List<Consumer<Tuner>> mTunerMovingListeners = new CopyOnWriteArrayList<>();

    /**
     * Steps of a re-evaluation
     */
    public enum ReevaluationPhase
    {
        EXTRACTING("Extracting"),
        ANALYZING("Analyzing");

        private final String mLabel;

        ReevaluationPhase(String label)
        {
            mLabel = label;
        }

        @Override
        public String toString()
        {
            return mLabel;
        }
    }

    /**
     * Result of a re-evaluation
     * @param snapshot of the analysis, or null when it didn't run
     * @param file of the extracted channel baseband, or null when nothing was extracted
     * @param start of the extracted baseband, in milliseconds since the epoch
     * @param durationMillis of the extracted baseband
     * @param bytes of the extracted baseband file
     * @param error that stopped the extraction or analysis, or null
     */
    public record ReevaluationResult(AnalysisSnapshot snapshot, Path file, long start, long durationMillis, long bytes,
                                     String error)
    {
    }

    /**
     * Re-evaluation in progress
     */
    private static final class Reevaluation
    {
        private final long mStart = System.currentTimeMillis();
        private volatile ReevaluationPhase mPhase = ReevaluationPhase.EXTRACTING;
    }

    /**
     * Constructs an instance
     * @param context for the listening channel, or null when the survey can't run channels
     * @param recordingTunerFactory creates a tuner for a recording, not started
     */
    public SurveySignalTools(SurveyVoice.Context context, Function<Path,RecordingTuner> recordingTunerFactory)
    {
        mContext = context;
        mRecordingTunerFactory = recordingTunerFactory;
    }

    /**
     * Sets the audio playback that plays the signal listened to
     */
    public synchronized void setAudioListener(Listener<AudioSegment> audioListener)
    {
        mAudioListener = audioListener;
    }

    /**
     * Indicates if signals can be listened to
     */
    public synchronized boolean canListen()
    {
        return mContext != null && mAudioListener != null;
    }

    /**
     * Starts listening to the signal, stopping the signal listened to before
     * @param tuner with the signal
     * @param entry for the signal
     * @return null when listening, or why it couldn't listen
     */
    public String listen(Tuner tuner, SurveyEntry entry)
    {
        String error;

        synchronized(this)
        {
            if(!canListen())
            {
                return "Listening isn't available";
            }

            if(mListen == null)
            {
                mListen = new SurveyListen(mContext, mAudioListener);
            }

            error = mListen.listen(tuner, entry);
            //Failing to listen also stopped the signal listened to before
            mListening = error == null ? new SurveyEntry(entry) : null;
        }

        notifyListening();
        return error;
    }

    /**
     * Signal listened to, as it was when listening started, or null when not listening
     */
    public SurveyEntry getListeningEntry()
    {
        return mListening;
    }

    /**
     * Id of the signal listened to, or of the signal that it was merged into, in the survey
     * @param model of the survey, or null
     * @return id, or -1 when not listening
     */
    public int getListeningId(SurveyModel model)
    {
        SurveyEntry listening = mListening;

        if(listening == null)
        {
            return -1;
        }

        if(model != null && model.getEntry(listening.getId()) == null)
        {
            Integer merged = model.findEntry(listening.getFrequency());

            if(merged != null)
            {
                return merged;
            }
        }

        return listening.getId();
    }

    /**
     * Adds a listener told after listening starts, switches to another signal or stops, on the thread that changed it
     */
    public void addListeningListener(Runnable listener)
    {
        mListeningListeners.add(listener);
    }

    /**
     * Removes a listening listener
     */
    public void removeListeningListener(Runnable listener)
    {
        mListeningListeners.remove(listener);
    }

    private void notifyListening()
    {
        for(Runnable listener: mListeningListeners)
        {
            try
            {
                listener.run();
            }
            catch(Exception e)
            {
                mLog.error("Error in a survey listening listener", e);
            }
        }
    }

    /**
     * Stops listening
     */
    public void stopListening()
    {
        synchronized(this)
        {
            if(mListen != null)
            {
                mListen.stop();
            }

            mListening = null;
        }

        notifyListening();
    }

    /**
     * Starts extracting the signal's channel from the tuner until stopExtraction(), the tuner moves, or the tuner
     * is no longer shown.  One extraction at a time.
     * @param tuner with the signal
     * @param entry for the signal
     * @param surveyFolder that holds the baseband folder
     * @param listener told of the result when the extraction ends
     * @return null when extracting, or why it couldn't
     */
    public synchronized String startExtraction(Tuner tuner, SurveyEntry entry, Path surveyFolder,
                                               Consumer<SurveyBasebandExtraction.Result> listener)
    {
        if(mExtraction != null)
        {
            return "A baseband extraction is running - stop it first";
        }

        long start = System.currentTimeMillis();
        SurveyBasebandExtraction extraction = new SurveyBasebandExtraction(tuner, entry.getFrequency(),
            SurveyBasebandExtraction.getFile(surveyFolder, entry.getFrequency(), start));
        String error = extraction.start();

        if(error != null)
        {
            return error;
        }

        mExtraction = extraction;
        mExtractionTuner = tuner;
        mExtractionId = entry.getId();
        mExtractionStart = start;
        mExtractionListener = listener;
        return null;
    }

    /**
     * Id of the signal being extracted from a tuner, or -1
     */
    public synchronized int getExtractionId()
    {
        return mExtractionId;
    }

    /**
     * Start of the extraction from a tuner, in milliseconds since the epoch, or 0
     */
    public synchronized long getExtractionStart()
    {
        return mExtraction != null ? mExtractionStart : 0;
    }

    /**
     * Stops the extraction from a tuner and tells its listener of the result
     */
    public void stopExtraction()
    {
        SurveyBasebandExtraction extraction;
        Consumer<SurveyBasebandExtraction.Result> listener;

        synchronized(this)
        {
            extraction = mExtraction;
            listener = mExtractionListener;
            mExtraction = null;
            mExtractionTuner = null;
            mExtractionId = -1;
            mExtractionListener = null;
        }

        if(extraction != null)
        {
            SurveyBasebandExtraction.Result result = extraction.stop();

            if(listener != null)
            {
                listener.accept(result);
            }
        }
    }

    /**
     * Extracts the signal's channel from the whole recording, on its own thread
     * @param recording to extract from
     * @param entry for the signal
     * @param surveyFolder that holds the baseband folder
     * @param listener told of the result
     * @return null when started, or why it couldn't start
     */
    public synchronized String extractRecording(Path recording, SurveyEntry entry, Path surveyFolder,
                                                Consumer<SurveyBasebandExtraction.Result> listener)
    {
        if(mRecordingExtractionStarts.putIfAbsent(entry.getId(), System.currentTimeMillis()) != null)
        {
            return "This signal is being extracted";
        }

        long start = SurveyRecordings.getStartTime(recording);
        Path file = SurveyBasebandExtraction.getFile(surveyFolder, entry.getFrequency(),
            start > 0 ? start : System.currentTimeMillis());

        Thread thread = new Thread(() -> {
            SurveyBasebandExtraction.Result result;

            try
            {
                result = SurveyBasebandExtraction.extractRecording(mRecordingTunerFactory.apply(recording),
                    entry.getFrequency(), file);
            }
            catch(InterruptedException e)
            {
                result = new SurveyBasebandExtraction.Result(null, 0, "Stopped");
            }
            catch(Exception e)
            {
                mLog.error("Error extracting baseband from recording [" + recording + "]", e);
                result = new SurveyBasebandExtraction.Result(null, 0, e.getMessage());
            }
            finally
            {
                synchronized(SurveySignalTools.this)
                {
                    mRecordingExtractionStarts.remove(entry.getId());
                }
            }

            listener.accept(result);
        }, "sdrtrunk survey baseband extraction");
        thread.setDaemon(true);
        thread.start();
        return null;
    }

    /**
     * Indicates if the signal is being extracted from a recording
     */
    public synchronized boolean isExtractingRecording(int id)
    {
        return mRecordingExtractionStarts.containsKey(id);
    }

    /**
     * Start of the signal's extraction from a recording, in milliseconds since the epoch, or 0 when it isn't being
     * extracted from a recording
     */
    public synchronized long getRecordingExtractionStart(int id)
    {
        Long start = mRecordingExtractionStarts.get(id);
        return start != null ? start : 0;
    }

    /**
     * Indicates if any signal is being extracted, from a tuner or a recording, or re-evaluated
     */
    public synchronized boolean isExtracting()
    {
        return mExtraction != null || !mRecordingExtractionStarts.isEmpty() || !mReevaluations.isEmpty();
    }

    /**
     * Re-evaluates the signal from the recording, on its own thread: extracts a window of its channel to a baseband
     * recording in the survey's baseband folder, starting a moment before the survey first saw the signal, and
     * analyzes it as the survey analyzes a captured chunk.  When the recording has no start time, or the signal's
     * window is past its end (e.g. a folder survey's signal seen in another recording), the window starts at the
     * recording's start.  The result isn't applied: the listener decides.
     * @param recording to extract from
     * @param entry for the signal
     * @param surveyFolder that holds the baseband folder
     * @param windowMillis of the recording to analyze
     * @param listener told of the result
     * @return null when started, or why it couldn't start
     */
    public synchronized String reevaluateRecording(Path recording, SurveyEntry entry, Path surveyFolder,
                                                   long windowMillis, Consumer<ReevaluationResult> listener)
    {
        if(mReevaluations.containsKey(entry.getId()))
        {
            return "This signal is being re-evaluated";
        }

        Reevaluation reevaluation = new Reevaluation();
        mReevaluations.put(entry.getId(), reevaluation);
        SurveyEntry copy = new SurveyEntry(entry);

        Thread thread = new Thread(() -> {
            ReevaluationResult result;

            try
            {
                result = reevaluate(recording, copy, surveyFolder, windowMillis, reevaluation);
            }
            catch(InterruptedException e)
            {
                result = new ReevaluationResult(null, null, 0, 0, 0, "Stopped");
            }
            catch(Exception e)
            {
                mLog.error("Error re-evaluating the signal at " + copy.getFrequency() + " from [" + recording + "]", e);
                result = new ReevaluationResult(null, null, 0, 0, 0,
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            }
            finally
            {
                synchronized(SurveySignalTools.this)
                {
                    mReevaluations.remove(copy.getId());
                }
            }

            listener.accept(result);
        }, "sdrtrunk survey re-evaluation");
        thread.setDaemon(true);
        thread.start();
        return null;
    }

    private ReevaluationResult reevaluate(Path recording, SurveyEntry entry, Path surveyFolder, long windowMillis,
                                          Reevaluation reevaluation) throws Exception
    {
        long recordingStart = SurveyRecordings.getStartTime(recording);
        long skip = getReevaluationSkip(recordingStart, entry.getFirstSeen());
        SurveyBasebandExtraction.Result extracted = extract(recording, entry, surveyFolder, recordingStart, skip,
            windowMillis);

        //The signal's window is past the recording's end: it was seen in another recording
        if(skip > 0 && extracted.durationMillis() <= 0)
        {
            skip = 0;
            extracted = extract(recording, entry, surveyFolder, recordingStart, skip, windowMillis);
        }

        if(extracted.file() == null || extracted.durationMillis() <= 0)
        {
            return new ReevaluationResult(null, null, 0, 0, 0,
                extracted.error() != null ? extracted.error() : "No samples were extracted from the recording");
        }

        reevaluation.mPhase = ReevaluationPhase.ANALYZING;
        long start = recordingStart > 0 ? recordingStart + skip : System.currentTimeMillis();
        AnalysisSnapshot snapshot = SurveyChunkAnalysis.analyze(extracted.file(), entry.getFrequency(),
            entry.getSearchBandwidth(), start, null, () -> Thread.currentThread().isInterrupted());
        return new ReevaluationResult(snapshot, extracted.file(), start, extracted.durationMillis(),
            Files.size(extracted.file()), extracted.error());
    }

    /**
     * Extracts the window, removing the file when nothing was written to it
     */
    private SurveyBasebandExtraction.Result extract(Path recording, SurveyEntry entry, Path surveyFolder,
                                                    long recordingStart, long skip, long windowMillis)
        throws InterruptedException
    {
        Path file = SurveyBasebandExtraction.getFile(surveyFolder, entry.getFrequency(),
            recordingStart > 0 ? recordingStart + skip : System.currentTimeMillis());
        SurveyBasebandExtraction.Result result = SurveyBasebandExtraction.extractRecording(
            mRecordingTunerFactory.apply(recording), entry.getFrequency(), file, skip, windowMillis);

        if(result.file() != null && result.durationMillis() <= 0)
        {
            try
            {
                Files.deleteIfExists(result.file());
            }
            catch(Exception e)
            {
                mLog.debug("Unable to remove the empty re-evaluation extraction " + result.file(), e);
            }
        }

        return result;
    }

    /**
     * Time into the recording where a re-evaluation's window starts: a moment before the signal was first seen
     * @param recordingStart of the recording, in milliseconds since the epoch, or 0 when it isn't known
     * @param firstSeen of the signal, in milliseconds since the epoch, or 0
     * @return milliseconds from the recording's start, or 0 for its start
     */
    static long getReevaluationSkip(long recordingStart, long firstSeen)
    {
        if(recordingStart <= 0 || firstSeen <= recordingStart)
        {
            return 0;
        }

        return Math.max(0, firstSeen - recordingStart - REEVALUATION_LEAD_MILLIS);
    }

    /**
     * Phase of the signal's re-evaluation, or null when it isn't being re-evaluated
     */
    public synchronized ReevaluationPhase getReevaluationPhase(int id)
    {
        Reevaluation reevaluation = mReevaluations.get(id);
        return reevaluation != null ? reevaluation.mPhase : null;
    }

    /**
     * Start of the signal's re-evaluation, in milliseconds since the epoch, or 0 when it isn't being re-evaluated
     */
    public synchronized long getReevaluationStart(int id)
    {
        Reevaluation reevaluation = mReevaluations.get(id);
        return reevaluation != null ? reevaluation.mStart : 0;
    }

    /**
     * Adds a listener told, on the survey's thread, before a tuner tunes elsewhere or when it's no longer shown, so
     * that it releases its channels of the tuner before returning, e.g. a signal analysis on the survey's display
     */
    public void addTunerMovingListener(Consumer<Tuner> listener)
    {
        mTunerMovingListeners.add(listener);
    }

    /**
     * Removes a tuner moving listener
     */
    public void removeTunerMovingListener(Consumer<Tuner> listener)
    {
        mTunerMovingListeners.remove(listener);
    }

    /**
     * Ends listening and extracting from the tuner, and tells the tuner moving listeners, e.g. before it tunes
     * elsewhere or when it's no longer shown
     */
    public void tunerMoving(Tuner tuner)
    {
        for(Consumer<Tuner> listener: mTunerMovingListeners)
        {
            try
            {
                listener.accept(tuner);
            }
            catch(Exception e)
            {
                mLog.error("Error releasing channels of a tuner that's moving", e);
            }
        }

        boolean extracting;
        boolean stopped = false;

        synchronized(this)
        {
            if(mListen != null && mListen.getTuner() == tuner)
            {
                mListen.stop();
                mListening = null;
                stopped = true;
            }

            extracting = mExtraction != null && mExtractionTuner == tuner;
        }

        if(stopped)
        {
            notifyListening();
        }

        if(extracting)
        {
            stopExtraction();
        }
    }

    /**
     * Stops listening and extracting from a tuner
     */
    public void dispose()
    {
        stopExtraction();

        synchronized(this)
        {
            if(mListen != null)
            {
                mListen.dispose();
                mListen = null;
            }

            mListening = null;
        }

        notifyListening();
    }
}
