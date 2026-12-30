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

package io.github.dsheirer.module.analyze;

import io.github.dsheirer.buffer.INativeBuffer;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.tuner.Tuner;
import io.github.dsheirer.source.tuner.TunerController;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import io.github.dsheirer.source.tuner.channel.TunerChannel;
import io.github.dsheirer.source.tuner.channel.TunerChannelSource;
import io.github.dsheirer.util.ThreadPool;
import java.util.Iterator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Live signal analysis of a frequency on a tuner: obtains a channel from the tuner, runs a SignalAnalyzer on its
 * samples for the analysis duration, then releases the channel.
 *
 * The channel has no decoder channel filter, so the tuner delivers it at 50 kHz with a wide filter (about 30 kHz) that
 * leaves room around a signal that isn't centered on the frequency.  The analyzer processes the samples on the
 * channel's thread.  Snapshots go to the listener on that thread, and the final snapshot when the analysis ends, on the
 * thread that ends it.
 */
public class LiveSignalAnalysis
{
    private static final Logger mLog = LoggerFactory.getLogger(LiveSignalAnalysis.class);
    /**
     * Channel request: at least 50 kHz, with no channel filter, so the tuner applies a wide filter
     */
    public static final ChannelSpecification CHANNEL_SPECIFICATION = new ChannelSpecification(50000.0, 25000,
        15000.0, 22500.0);
    public static final int CHANNEL_BANDWIDTH = 25000;
    /**
     * Share of the channel sample rate that the analyzer searches for the signal
     */
    public static final double USABLE_BANDWIDTH_SHARE = 0.8;

    private final Tuner mTuner;
    private final long mFrequency;
    private final long mDurationMillis;
    private final Listener<AnalysisSnapshot> mListener;
    private final double mSearchLimit;
    private TunerChannelSource mSource;
    private SignalAnalyzer mAnalyzer;
    private boolean mEnded;
    private WidebandSurvey mSurvey;
    private Listener<INativeBuffer> mSurveyListener;

    /**
     * Constructs an instance
     * @param tuner to obtain the channel from
     * @param frequency to analyze in Hertz
     * @param durationMillis of the analysis, in time of signal processed
     * @param listener for analysis snapshots
     */
    public LiveSignalAnalysis(Tuner tuner, long frequency, long durationMillis, Listener<AnalysisSnapshot> listener)
    {
        this(tuner, frequency, durationMillis, listener, 0.0);
    }

    /**
     * Constructs an instance
     * @param tuner to obtain the channel from
     * @param frequency to analyze in Hertz
     * @param durationMillis of the analysis, in time of signal processed
     * @param listener for analysis snapshots
     * @param searchLimit most distance in Hertz from the frequency to search for the signal, so that a neighboring
     * signal isn't analyzed instead, or 0 for no limit
     */
    public LiveSignalAnalysis(Tuner tuner, long frequency, long durationMillis, Listener<AnalysisSnapshot> listener,
                              double searchLimit)
    {
        mSearchLimit = searchLimit;
        mTuner = tuner;
        mFrequency = frequency;
        mDurationMillis = durationMillis;
        mListener = listener;
    }

    /**
     * Frequency being analyzed
     */
    public long getFrequency()
    {
        return mFrequency;
    }

    /**
     * Duration of the analysis in milliseconds
     */
    public long getDurationMillis()
    {
        return mDurationMillis;
    }

    /**
     * Obtains the channel and starts the analysis.  When the tuner can't provide the channel, the listener receives a
     * snapshot in the error state.
     */
    public void start()
    {
        TunerChannelSource source = null;

        try
        {
            if(mTuner != null && mTuner.getChannelSourceManager() != null)
            {
                source = mTuner.getChannelSourceManager().getSource(new TunerChannel(mFrequency, CHANNEL_BANDWIDTH),
                    CHANNEL_SPECIFICATION, "sdrtrunk signal analyzer");
            }
        }
        catch(Exception e)
        {
            mLog.error("Error obtaining a channel from the tuner for signal analysis", e);
        }

        if(source == null)
        {
            error("The tuner can't provide a channel at this frequency");
            return;
        }

        double sampleRate = source.getSampleRate();

        synchronized(this)
        {
            //Stopped while the tuner provided the channel
            if(!mEnded)
            {
                mSource = source;
                mAnalyzer = new SignalAnalyzer(sampleRate, sampleRate * USABLE_BANDWIDTH_SHARE, mSearchLimit);
                mAnalyzer.setSnapshotListener(mListener);
                mAnalyzer.setFrequency(mFrequency);
                source.setSourceEventListener(this::receiveSourceEvent);
                source.setListener(this::receive);
                source.start();
                startSurvey();
                return;
            }
        }

        source.stop();
    }

    /**
     * Surveys the tuner's full bandwidth around the signal, for signals wider than the channel such as LTE or digital
     * TV.  Takes a fraction of a second of tuner samples.  Called while synchronized.
     */
    private void startSurvey()
    {
        TunerController controller = mTuner.getTunerController();

        if(controller == null || controller.getSampleRate() <= 0)
        {
            return;
        }

        mSurvey = new WidebandSurvey(controller.getSampleRate(), mFrequency - controller.getFrequency());
        mSurveyListener = this::receiveTunerBuffer;
        controller.addBufferListener(mSurveyListener);
    }

    /**
     * Processes tuner samples for the wideband survey, on the tuner's thread
     */
    private void receiveTunerBuffer(INativeBuffer buffer)
    {
        WidebandSurvey survey;

        synchronized(this)
        {
            survey = mSurvey;
        }

        if(survey == null || survey.isComplete())
        {
            return;
        }

        Iterator<ComplexSamples> iterator = buffer.iterator();

        while(iterator.hasNext() && !survey.isComplete())
        {
            survey.receive(iterator.next());
        }

        if(survey.isComplete())
        {
            WidebandSurvey.Result result = survey.measure();

            synchronized(this)
            {
                if(mSurvey == survey && mAnalyzer != null)
                {
                    mAnalyzer.setWideband(result);
                }
            }

            //Not on the tuner's own thread, which is broadcasting to the listeners
            ThreadPool.CACHED.execute(this::stopSurvey);
        }
    }

    /**
     * Stops receiving tuner samples for the wideband survey
     */
    private void stopSurvey()
    {
        Listener<INativeBuffer> listener;

        synchronized(this)
        {
            listener = mSurveyListener;
            mSurveyListener = null;
            mSurvey = null;
        }

        if(listener != null && mTuner.getTunerController() != null)
        {
            mTuner.getTunerController().removeBufferListener(listener);
        }
    }

    /**
     * Processes channel samples and ends the analysis after its duration
     */
    private void receive(ComplexSamples samples)
    {
        boolean done;

        synchronized(this)
        {
            if(mEnded || mAnalyzer == null)
            {
                return;
            }

            mAnalyzer.receive(samples);
            done = mAnalyzer.getElapsedMillis() >= mDurationMillis || mAnalyzer.getState() == AnalysisState.ERROR;
        }

        if(done)
        {
            //Not on the channel's own thread, which stopping the channel shuts down
            ThreadPool.CACHED.execute(this::stop);
        }
    }

    /**
     * Ends the analysis when the tuner stops providing the channel, e.g. the tuner was removed
     */
    private void receiveSourceEvent(SourceEvent event)
    {
        switch(event.getEvent())
        {
            case NOTIFICATION_STOP_SAMPLE_STREAM, NOTIFICATION_TUNER_SHUTDOWN, NOTIFICATION_ERROR_STATE ->
                ThreadPool.CACHED.execute(this::stop);
            default ->
            {
                //Other notifications don't affect the analysis
            }
        }
    }

    /**
     * Ends the analysis and releases the channel.  The listener receives the final snapshot.  Safe to call more than
     * once and from any thread.
     */
    public void stop()
    {
        TunerChannelSource source;

        synchronized(this)
        {
            if(mEnded)
            {
                return;
            }

            mEnded = true;
            source = mSource;
            mSource = null;

            if(mAnalyzer != null)
            {
                mAnalyzer.complete();
            }
        }

        stopSurvey();

        if(source != null)
        {
            source.setListener(null);
            source.removeSourceEventListener();
            source.stop();
        }
    }

    /**
     * Indicates if the analysis has ended
     */
    public synchronized boolean isEnded()
    {
        return mEnded;
    }

    private void error(String message)
    {
        synchronized(this)
        {
            mEnded = true;
        }

        if(mListener != null)
        {
            mListener.receive(new AnalysisSnapshot(AnalysisState.ERROR, 0, 0.0, 0.0, Double.NaN, List.of(),
                List.of(), message, 0));
        }
    }
}
