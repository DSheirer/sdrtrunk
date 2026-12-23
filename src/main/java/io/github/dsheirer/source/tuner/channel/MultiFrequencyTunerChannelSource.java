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

import io.github.dsheirer.controller.channel.Channel.ChannelType;

import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.SerializedListener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.Source;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.SourceException;
import io.github.dsheirer.source.heartbeat.Heartbeat;
import io.github.dsheirer.source.tuner.channel.rotation.FrequencyLockChangeRequest;
import io.github.dsheirer.source.tuner.manager.TunerManager;
import io.github.dsheirer.util.ThreadPool;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Multiple-frequency tuner channel source.  Provides a wrapper around a tuner channel source and listens for external
 * source events requests to change frequency.  Maintains an ordered list of frequencies and automatically tears down
 * an existing tuner channel source and obtains a new one with the next frequency from the list, on request.
 */
public class MultiFrequencyTunerChannelSource extends TunerChannelSource
{
    private final static Logger mLog = LoggerFactory.getLogger(MultiFrequencyTunerChannelSource.class);

    private TunerManager mTunerManager;
    private volatile TunerChannelSource mTunerChannelSource;
    private List<Long> mFrequencies;
    private List<Long> mLockedFrequencies = new ArrayList<>();
    private int mFrequencyListPointer = 0;
    private ChannelSpecification mChannelSpecification;
    //Rotating to the next source can overlap the outgoing and incoming dispatcher threads and consumers aren't thread safe
    private final SerializedListener<ComplexSamples> mComplexSamplesListener = new SerializedListener<>();
    private Listener<Heartbeat> mHeartbeatListener;
    private String mPreferredTuner;
    private ChannelType mChannelType = ChannelType.TRAFFIC;
    private String mOwner;
    private AtomicBoolean mChangingChannels = new AtomicBoolean();
    private boolean mStarted;
    private ConsumerSourceEventAdapter mConsumerSourceEventAdapter = new ConsumerSourceEventAdapter();

    public MultiFrequencyTunerChannelSource(TunerManager tunerManager, TunerChannelSource tunerChannelSource,
                                            List<Long> frequencies, ChannelSpecification channelSpecification,
                                            String preferredTuner, String threadName)
    {
        super(null, tunerChannelSource.getTunerChannel(), threadName, null);
        mTunerManager = tunerManager;
        mTunerChannelSource = tunerChannelSource;
        mTunerChannelSource.setSourceEventListener(mConsumerSourceEventAdapter);
        mFrequencies = frequencies;
        mChannelSpecification = channelSpecification;
        mPreferredTuner = preferredTuner;
        mChannelType = tunerChannelSource.getTunerChannel().getChannelType();
        mOwner = tunerChannelSource.getTunerChannel().getOwner();
    }

    /**
     * Name of the tuner that provides the current frequency's tuner channel source, which can change as the
     * frequencies rotate.
     */
    @Override
    public String getTunerName()
    {
        TunerChannelSource source = mTunerChannelSource;
        return source != null ? source.getTunerName() : null;
    }

    /**
     * Noise density near the current frequency's tuner channel source.
     */
    @Override
    public double getNoiseDensity()
    {
        TunerChannelSource source = mTunerChannelSource;
        return source != null ? source.getNoiseDensity() : Double.NaN;
    }

    /**
     * Applies the channel decoder requested frequency correction.
     * @param correction requested by the downstream processors.
     */
    @Override
    public void setFrequencyCorrection(long correction)
    {
        mTunerChannelSource.setFrequencyCorrection(correction);
    }

    /**
     * Cycles this source to use the next frequency in the list.  If no other frequencies are available,
     * because of frequency locking, ignore the rotate request.
     */
    private void rotate()
    {
        TunerChannelSource current = mTunerChannelSource;

        //The tuner holds rotation while its gain optimizer measures this channel, whose decoder can lose sync at low
        //gain steps
        if(current != null && current.isChannelRotationHeld())
        {
            return;
        }

        if(mChangingChannels.compareAndSet(false, true))
        {
            long frequency = getNextFrequency();

            if(frequency == 0)
            {
                mChangingChannels.set(false);
                return;
            }

            if(mTunerChannelSource != null)
            {
                //Shutdown the existing tuner channel source
                mTunerChannelSource.stop();
                mTunerChannelSource.setListener(null);
                mTunerChannelSource.removeSourceEventListener();
                mTunerChannelSource.removeHeartbeatListener(mHeartbeatListener);
                mTunerChannelSource.dispose();
                mTunerChannelSource = null;
            }

            //Request the next tuner channel source
            getNextSource(getTunerChannel(frequency));
        }
    }

    /**
     * Persistently attempts to get the next tuner channel source using the next frequency in the list.  This method
     * should only be invoked by the nextFrequency() method that protects access via the mChangingChannels flag.
     *
     * Note: if this channel source is shutdown by the external consumer, the mStarted flag will be set to false and
     * the persistent attempts will stop.
     */
    private void getNextSource(TunerChannel nextChannel)
    {
        if(mStarted)
        {
            Source source = getSource(nextChannel);

            if(source instanceof TunerChannelSource)
            {
                mTunerChannelSource = (TunerChannelSource)source;
                mTunerChannelSource.setSourceEventListener(mConsumerSourceEventAdapter);
                mTunerChannelSource.setListener(mComplexSamplesListener);
                mTunerChannelSource.addHeartbeatListener(mHeartbeatListener);

                //The next source can come from a tuner with a different channel sample rate, and the processing chain
                //sends the rate only at startup, so tell the consumer before the samples start.  The consumer isn't
                //thread safe, so don't overlap a delivery still in progress from the outgoing source.  Not channel
                //filtered, to match isChannelFiltered().
                SourceEvent sampleRateChange = SourceEvent.sampleRateChange(mTunerChannelSource.getSampleRate(),
                    false, "Frequency Rotation");
                mComplexSamplesListener.runExclusively(() -> broadcastConsumerSourceEvent(sampleRateChange));

                mTunerChannelSource.start();
                mTunerChannel = nextChannel;
                mChangingChannels.set(false);

                getSourceEventListener().receive(SourceEvent.frequencyRotationSuccessNotification(this, nextChannel.getFrequency()));
            }

            //If we don't get a channel source because a tuner is not available or none of the available tuners can
            //support the frequency, then persistently attempt to get a source by iterating the frequency list
            if(mTunerChannelSource == null)
            {
                getSourceEventListener().receive(SourceEvent.frequencyRotationFailureNotification(this, nextChannel.getFrequency()));
                ThreadPool.SCHEDULED.schedule(() -> getNextSource(getTunerChannel(getNextFrequency())), 500, TimeUnit.MILLISECONDS);
            }
        }
    }

    /**
     * Obtains a tuner channel source for the channel from the tuner manager.
     * @param tunerChannel to source
     * @return source, or null if no tuner can provide the channel
     */
    Source getSource(TunerChannel tunerChannel)
    {
        return mTunerManager.getSource(tunerChannel, mChannelSpecification, mPreferredTuner, mThreadName);
    }

    @Override
    public void start()
    {
        //The initial source should not be null
        if(mTunerChannelSource != null)
        {
            mTunerChannelSource.start();
            mStarted = true;
        }
    }

    @Override
    public void stop()
    {
        mStarted = false;

        if(mTunerChannelSource != null)
        {
            mTunerChannelSource.stop();
            mTunerChannelSource.removeSourceEventListener();
            mTunerChannelSource = null;
        }
    }

    /**
     * Processes requests to lock or unlock frequencies for this source that are received over the processing chain
     * event bus.  A locked frequency will not be used in the frequency rotation list until it is unlocked.
     *
     * @param request to lock or unlock a frequency
     */
    @Subscribe
    public void process(FrequencyLockChangeRequest request)
    {
        if(request.isLockRequest() && !mLockedFrequencies.contains(request.getFrequency()))
        {
            mLockedFrequencies.add(request.getFrequency());
        }
        else if(request.isUnlockRequest() && mLockedFrequencies.contains(request.getFrequency()))
        {
            mLockedFrequencies.remove(request.getFrequency());
        }
    }

    /**
     * Identifies the next frequency in the list to use, while respecting the locked frequencies list.
     *
     * @return next frequency or 0 if there currently are no other frequencies than the frequency currently in use.
     */
    private long getNextFrequency()
    {
        if(mFrequencies.size() <= 1)
        {
            return 0;
        }

        int attempts = 0;

        mFrequencyListPointer = ++mFrequencyListPointer % mFrequencies.size();

        long frequency = mFrequencies.get(mFrequencyListPointer);

        while((mLockedFrequencies.contains(frequency) || frequency == getFrequency()) && attempts < mFrequencies.size())
        {
            //If we loop through the entire list back to the current frequency, return 0;
            if(frequency == getFrequency())
            {
                return 0;
            }

            mFrequencyListPointer = ++mFrequencyListPointer % mFrequencies.size();

            frequency = mFrequencies.get(mFrequencyListPointer);

            attempts++;
        }

        return frequency;
    }

    /**
     * Provides the next tuner channel from the frequency list.
     */
    private TunerChannel getTunerChannel(long frequency)
    {
        TunerChannel tunerChannel = new TunerChannel(frequency, mChannelSpecification.getBandwidth());
        tunerChannel.setChannelType(mChannelType);
        tunerChannel.setOwner(mOwner);
        return tunerChannel;
    }

    /**
     * Adds the heartbeat listener to receive heartbeats from the enclosed tuner channel source.
     */
    @Override
    public void addHeartbeatListener(Listener<Heartbeat> listener)
    {
        mHeartbeatListener = listener;

        if(mTunerChannelSource != null)
        {
            mTunerChannelSource.addHeartbeatListener(listener);
        }
    }

    /**
     * Removes the heartbeat listener from receiving heartbeats from the enclosed tuner channel source
     */
    @Override
    public void removeHeartbeatListener(Listener<Heartbeat> listener)
    {
        mHeartbeatListener = null;

        if(mTunerChannelSource != null)
        {
            mTunerChannelSource.removeHeartbeatListener(listener);
        }
    }

    @Override
    public void setFrequency(long frequency)
    {
        if(mTunerChannelSource != null)
        {
            mTunerChannelSource.setFrequency(frequency);
        }
    }

    @Override
    protected void setSampleRate(double sampleRate)
    {
        if(mTunerChannelSource != null)
        {
            mTunerChannelSource.setSampleRate(sampleRate);
        }
    }

    @Override
    public void setListener(Listener<ComplexSamples> complexSamplesListener)
    {
        mComplexSamplesListener.setListener(complexSamplesListener);

        if(mTunerChannelSource != null)
        {
            mTunerChannelSource.setListener(mComplexSamplesListener);
        }
    }

    @Override
    public double getSampleRate()
    {
        if(mTunerChannelSource != null)
        {
            return mTunerChannelSource.getSampleRate();
        }

        return 0;
    }

    /**
     * Always false, even when the current tuner channel source applies the channel filter.  A frequency rotation
     * replaces the source with one that may not filter, so the consumer keeps its own filter, and the sample rate
     * change sent on each rotation is unfiltered too.
     */
    @Override
    public boolean isChannelFiltered()
    {
        return false;
    }

    /**
     * Overrides the parent method so that we can intercept external requests to change to the next frequency in the
     * frequency list.
     *
     * @param sourceEvent to process
     * @throws SourceException
     */
    @Override
    public void process(SourceEvent sourceEvent) throws SourceException
    {
        if(sourceEvent.getEvent() == SourceEvent.Event.REQUEST_FREQUENCY_ROTATION)
        {
            rotate();
        }
        else if(mTunerChannelSource != null)
        {
            mTunerChannelSource.process(sourceEvent);
        }
    }

    /**
     * Listener for source events produced by the enclosed tuner channel source.  This adapter receives events from
     * the wrapped tuner channel source and rebroadcasts them as consumer source events from this enclosing multi-frequency
     * tuner channel source and to the registered external consumer source event listener.
     */
    public class ConsumerSourceEventAdapter implements Listener<SourceEvent>
    {
        @Override
        public void receive(SourceEvent sourceEvent)
        {
            broadcastConsumerSourceEvent(sourceEvent);
        }
    }
}
