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
package io.github.dsheirer.source.tuner.channel;

import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.ComplexSource;
import io.github.dsheirer.source.ISourceEventProcessor;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.SourceEventListenerToProcessorAdapter;
import io.github.dsheirer.source.SourceException;
import io.github.dsheirer.source.tuner.TunerNoiseFloorEstimator;
import io.github.dsheirer.source.tuner.frequency.ChannelFrequencyErrorManager;
import io.github.dsheirer.source.tuner.frequency.TunerFrequencyErrorManager;
import java.util.function.BooleanSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public abstract class TunerChannelSource extends ComplexSource implements ISourceEventProcessor
{
    private final static Logger mLog = LoggerFactory.getLogger(TunerChannelSource.class);
    protected static final long HEARTBEAT_INTERVAL_MS = 100;
    private final SourceEventListenerToProcessorAdapter mConsumerSourceEventListenerAdapter;
    protected TunerChannel mTunerChannel;
    private Listener<SourceEvent> mProducerSourceEventListener;
    private Listener<SourceEvent> mConsumerSourceEventListener;
    protected String mThreadName;
    private final ChannelFrequencyErrorManager mChannelFrequencyErrorManager;
    private volatile long mStartTimestamp;
    private volatile String mTunerName;
    private volatile TunerNoiseFloorEstimator mNoiseFloorEstimator;
    private volatile BooleanSupplier mChannelRotationHold;

    /**
     * Tuner Channel Source is a Digital Drop Channel (DDC) abstract class that defines the minimum functionality
     * requirements for a channel sample source.
     *
     * @param producerSourceEventListener to receive source event requests (e.g. start/stop sample stream)
     * @param tunerChannel describing the desired channel frequency and bandwidth/minimum sample rate
     * @param threadName for the channel's dispatcher
     */
    public TunerChannelSource(Listener<SourceEvent> producerSourceEventListener, TunerChannel tunerChannel,
                              String threadName, TunerFrequencyErrorManager tunerErrorManager)
    {
        mProducerSourceEventListener = producerSourceEventListener;
        mTunerChannel = tunerChannel;
        mConsumerSourceEventListenerAdapter = new SourceEventListenerToProcessorAdapter(this);
        mThreadName = threadName;
        mChannelFrequencyErrorManager = new ChannelFrequencyErrorManager(this, tunerErrorManager);
    }

    /**
     * Sets a frequency correction value as requested by the downstream channel consumer.  This is normally going to be
     * the ChannelFrequencyCorrectionManager using correction measurements provided by the FeedbackDecoder.  The
     * correction process is implemented separately in each subclass extension to this base class.
     *
     * Note: this value is in addition to the PPM correction being applied at the tuner level.
     *
     * @param correction requested by the downstream processors.
     */
    public abstract void setFrequencyCorrection(long correction);

    @Override
    public long getFrequency()
    {
        return mTunerChannel.getFrequency();
    }

    /**
     * Indicates if this source applies the channel filter of the consumer's channel specification
     * (ChannelSpecification.getChannelFilter()) at the current sample rate, so that the consumer can skip its own.
     * @return false by default
     */
    public boolean isChannelFiltered()
    {
        return false;
    }

    /**
     * Signals that this tuner channel source has an error state so that any channel processing can be shutdown.
     * @param errorMessage describing the error
     */
    public void setError(String errorMessage)
    {
        broadcastConsumerSourceEvent(SourceEvent.errorState(this, errorMessage));
    }

    /**
     * Sets the center frequency for the sample streaming being sent from the producer.
     * @param frequency in hertz
     */
    public abstract void setFrequency(long frequency);

    /**
     * Sets the sample rate of the incoming sample stream from the producer
     * @param sampleRate in hertz
     */
    protected abstract void setSampleRate(double sampleRate);

    /**
     * Sets the listener to receive the complex buffer sample output from this channel
     * @param complexSamplesListener to receive complex buffers
     */
    public abstract void setListener(Listener<ComplexSamples> complexSamplesListener);

    /**
     * Tuner channel for this tuner channel source
     */
    public TunerChannel getTunerChannel()
    {
        return mTunerChannel;
    }

    /**
     * Name of the tuner that provides this channel source.
     * @return preferred name of the tuner or null if not set
     */
    public String getTunerName()
    {
        return mTunerName;
    }

    /**
     * Sets the name of the tuner that provides this channel source.
     * @param tunerName preferred name of the tuner
     */
    public void setTunerName(String tunerName)
    {
        mTunerName = tunerName;
    }

    /**
     * Sets the timestamp for the oldest samples to provide to this channel when it starts.  This only applies to
     * sources where the producer incorporates a sample delay buffer.
     * @param timestamp in milliseconds since epoch, or 0 to start with current samples.
     */
    /**
     * Tuner noise power density near this channel, in full-scale units per Hertz, where a complex tone with a
     * magnitude of 1.0 at the tuner input has a power of 1.0 (0 dBFS).  Requesting the noise density turns on the
     * tuner's noise floor measurement, which turns itself back off a few seconds after the last request.
     * @return noise density, or NaN if the tuner channel source doesn't measure it or it isn't measured yet.
     */
    public double getNoiseDensity()
    {
        TunerNoiseFloorEstimator estimator = mNoiseFloorEstimator;
        TunerChannel channel = getTunerChannel();
        return estimator != null && channel != null ?
            estimator.getNoiseDensity(channel.getFrequency(), channel.getBandwidth()) : Double.NaN;
    }

    /**
     * Sets the noise floor estimator of the tuner that sources this channel.
     */
    public void setNoiseFloorEstimator(TunerNoiseFloorEstimator noiseFloorEstimator)
    {
        mNoiseFloorEstimator = noiseFloorEstimator;
    }

    /**
     * Sets the supplier that indicates when the tuner that sources this channel holds frequency rotation, such as
     * while the tuner's gain optimizer runs.
     */
    public void setChannelRotationHold(BooleanSupplier channelRotationHold)
    {
        mChannelRotationHold = channelRotationHold;
    }

    /**
     * Indicates if the tuner that sources this channel holds frequency rotation, so that a multi-frequency channel
     * stays on this channel's frequency and tuner.
     */
    public boolean isChannelRotationHeld()
    {
        BooleanSupplier hold = mChannelRotationHold;
        return hold != null && hold.getAsBoolean();
    }

    public void setStartTimestamp(long timestamp)
    {
        mStartTimestamp = timestamp;
    }

    /**
     * Starts this tuner channel source producing sample stream.
     */
    public void start()
    {
        mChannelFrequencyErrorManager.start();

        //Broadcast current frequency so consumer can configure correctly.  The processing chain sends the sample rate.
        broadcastConsumerSourceEvent(SourceEvent.frequencyChange(this, getFrequency(), "Startup"));
        broadcastProducerSourceEvent(SourceEvent.startSampleStreamRequest(this,
            mStartTimestamp > 0 ? mStartTimestamp : System.currentTimeMillis()));
    }

    /**
     * Stops this tuner channel source from producing a sample stream.  Note: tuner channel sources are one-time usage
     * only.  Invoking this method will also tell the source manager to dispose of this source.
     */
    public void stop()
    {
        mChannelFrequencyErrorManager.stop();
        broadcastProducerSourceEvent(SourceEvent.stopSampleStreamRequest(this));
    }

    @Override
    public void reset()
    {
        //Reset is not valid for a tuner channel source - ignored
    }

    /**
     * This method is invoked after the buffer processor is completely shutdown so that this instance can perform any
     * cleanup operations needed to dispose of this instance.
     */
    protected void performDisposal()
    {
        mProducerSourceEventListener = null;
        mConsumerSourceEventListener = null;
        mConsumerSourceEventListenerAdapter.dispose();
    }

    /**
     * Processes source event notifications received from the producer/parent and source event requests received from
     * the consumer.
     *
     * @param sourceEvent to process
     * @throws SourceException if there is an error while processing the source event
     */
    @Override
    public void process(SourceEvent sourceEvent) throws SourceException
    {
        switch(sourceEvent.getEvent())
        {
            case NOTIFICATION_FREQUENCY_CHANGE:
            case NOTIFICATION_FREQUENCY_AND_SAMPLE_RATE_LOCKED:
            case NOTIFICATION_FREQUENCY_AND_SAMPLE_RATE_UNLOCKED:
            case NOTIFICATION_CARRIER_OFFSET_FREQUENCY:
            case NOTIFICATION_STOP_SAMPLE_STREAM:
            case NOTIFICATION_FREQUENCY_CORRECTION_CHANGE:
                //no-op
                break;
            case NOTIFICATION_SAMPLE_RATE_CHANGE:
                setSampleRate(sourceEvent.getValue().doubleValue());
                break;
            case NOTIFICATION_MEASURED_FREQUENCY_ERROR:
                //Ignore
                break;
            case REQUEST_FREQUENCY_CORRECTION:
                //Rebroadcast this measurement event so the producer can process it

                if(mChannelFrequencyErrorManager != null)
                {
                    mChannelFrequencyErrorManager.receive(sourceEvent);
                }

                sourceEvent.setSource(this);
                broadcastProducerSourceEvent(sourceEvent);
                break;
            case NOTIFICATION_CHANNEL_FREQUENCY_CORRECTION_STATUS:
            case NOTIFICATION_FREQUENCY_ROTATION_FAILURE:
            case NOTIFICATION_FREQUENCY_ROTATION_SUCCESS:
            case NOTIFICATION_CHANNEL_POWER:
            case NOTIFICATION_SQUELCH_THRESHOLD:
            case NOTIFICATION_SQUELCH_USER_THRESHOLD:
            case NOTIFICATION_SQUELCH_AUTO_TRACK:
            case REQUEST_CHANGE_SQUELCH_THRESHOLD:
            case REQUEST_CURRENT_SQUELCH_THRESHOLD:
            case REQUEST_CHANGE_SQUELCH_AUTO_TRACK:
            case REQUEST_CURRENT_SQUELCH_AUTO_TRACK:
                //Ignore
                break;
            default:
                mLog.error("Ignoring unrecognized source event: " + sourceEvent.getEvent() + " from [" +
                    (sourceEvent.hasSource() ? sourceEvent.getSource().getClass() : "") + "]");
                break;
        }
    }

    /**
     * Broadcasts the source event to the incoming sample stream producer.
     * @param sourceEvent to broadcast
     */
    protected void broadcastProducerSourceEvent(SourceEvent sourceEvent)
    {
        if(mProducerSourceEventListener != null)
        {
            mProducerSourceEventListener.receive(sourceEvent);
        }
    }

    /**
     * Broadcasts the source event to the outbound sample stream consumer.
     * @param sourceEvent to broadcast
     */
    public void broadcastConsumerSourceEvent(SourceEvent sourceEvent)
    {
        if(mConsumerSourceEventListener != null)
        {
            mConsumerSourceEventListener.receive(sourceEvent);
        }
    }

    /**
     * Implements the ISourceEventListener interface for receiving source events (ie requests) from a consumer.
     *
     * Note: source events are simply transferred to the process() method in this class.
     */
    @Override
    public Listener<SourceEvent> getSourceEventListener()
    {
        return mConsumerSourceEventListenerAdapter;
    }

    /**
     * Implements the ISourceEventProvider interface to set the consumer listener for source events.
     * @param listener to receive consumer source events
     */
    @Override
    public void setSourceEventListener(Listener<SourceEvent> listener)
    {
        mConsumerSourceEventListener = listener;
    }

    /**
     * Implements the ISourceEventProvider interface to remove the consumer listener for source events.
     */
    @Override
    public void removeSourceEventListener()
    {
        mConsumerSourceEventListener = null;
    }
}
