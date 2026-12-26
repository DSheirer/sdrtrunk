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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.Source;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.heartbeat.Heartbeat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

/**
 * A frequency rotation can replace the source with one from a tuner that has a different channel sample rate, so the
 * multiple frequency source tells the consumer the new rate before the new source starts.
 */
public class MultiFrequencyTunerChannelSourceRotationTest
{
    private static final long FREQUENCY_A = 851000000L;
    private static final long FREQUENCY_B = 852000000L;
    private static final long FREQUENCY_C = 853000000L;
    private static final ChannelSpecification SPECIFICATION =
        new ChannelSpecification(25000.0, 12500, 6000.0, 7000.0);

    /**
     * Log of the consumer's sample rate events and the source starts, in order.
     */
    private final List<String> mLog = Collections.synchronizedList(new ArrayList<>());
    private final List<SourceEvent> mSampleRateEvents = Collections.synchronizedList(new ArrayList<>());

    /**
     * Tuner channel source with a fixed sample rate that logs its start.
     */
    private class TestSource extends TunerChannelSource
    {
        private final double mSampleRate;
        private volatile Listener<ComplexSamples> mListener;

        TestSource(long frequency, double sampleRate)
        {
            super(null, new TunerChannel(frequency, 12500), "test channel", null);
            mSampleRate = sampleRate;
        }

        /**
         * Claims the channel filter, which the multiple frequency source shouldn't pass on.
         */
        @Override
        public boolean isChannelFiltered()
        {
            return true;
        }

        @Override
        public void start()
        {
            mLog.add("start " + getFrequency());
        }

        @Override
        public void stop()
        {
        }

        @Override
        public void dispose()
        {
        }

        @Override
        public void addHeartbeatListener(Listener<Heartbeat> listener)
        {
        }

        @Override
        public void removeHeartbeatListener(Listener<Heartbeat> listener)
        {
        }

        @Override
        public void setFrequencyCorrection(long correction)
        {
        }

        @Override
        public void setFrequency(long frequency)
        {
        }

        @Override
        protected void setSampleRate(double sampleRate)
        {
        }

        @Override
        public void setListener(Listener<ComplexSamples> complexSamplesListener)
        {
            mListener = complexSamplesListener;
        }

        @Override
        public double getSampleRate()
        {
            return mSampleRate;
        }
    }

    /**
     * Multiple frequency source that gets the next sources from a queue instead of from the tuner manager.  An empty
     * queue, or a null entry, is a failed acquisition.
     */
    private static class TestMultiFrequencySource extends MultiFrequencyTunerChannelSource
    {
        private final LinkedList<TestSource> mNextSources = new LinkedList<>();

        TestMultiFrequencySource(TestSource initial, List<Long> frequencies)
        {
            super(null, initial, frequencies, SPECIFICATION, null, "test");
        }

        /**
         * Adds the next source to provide, or null for a failed acquisition.
         */
        void addNextSource(TestSource source)
        {
            synchronized(mNextSources)
            {
                mNextSources.add(source);
            }
        }

        @Override
        Source getSource(TunerChannel tunerChannel)
        {
            synchronized(mNextSources)
            {
                return mNextSources.poll();
            }
        }
    }

    /**
     * Starts the multiple frequency source with a consumer that logs the sample rate events.
     */
    private TestMultiFrequencySource start(TestSource initial, List<Long> frequencies)
    {
        TestMultiFrequencySource source = new TestMultiFrequencySource(initial, frequencies);
        source.setSourceEventListener(event -> {
            if(event.getEvent() == SourceEvent.Event.NOTIFICATION_SAMPLE_RATE_CHANGE)
            {
                mSampleRateEvents.add(event);
                mLog.add("rate " + event.getValue().doubleValue());
            }
        });
        source.start();
        return source;
    }

    private static void rotate(MultiFrequencyTunerChannelSource source) throws Exception
    {
        source.process(SourceEvent.frequencyRotationRequest());
    }

    /**
     * Rotates from a source at the first rate to a source at the second rate and checks that the consumer gets the
     * second rate, unfiltered, before the second source starts.
     */
    private void assertRotationNotifies(double firstRate, double secondRate) throws Exception
    {
        TestMultiFrequencySource source = start(new TestSource(FREQUENCY_A, firstRate),
            List.of(FREQUENCY_A, FREQUENCY_B));
        source.addNextSource(new TestSource(FREQUENCY_B, secondRate));
        rotate(source);

        assertEquals(List.of("start " + FREQUENCY_A, "rate " + secondRate, "start " + FREQUENCY_B), mLog);
        assertEquals(1, mSampleRateEvents.size());
        assertFalse(mSampleRateEvents.get(0).isChannelFiltered(), "multiple frequency source claimed the filter");
        assertEquals(secondRate, source.getSampleRate());
        source.stop();
    }

    /**
     * Polyphase: a 2.4 MHz tuner gives 96 channels at 50,000 and a 2.048 MHz tuner gives 80 channels at 51,200.
     */
    @Test
    void polyphaseRateChange() throws Exception
    {
        assertRotationNotifies(50000.0, 51200.0);
    }

    /**
     * Overlap-save: the channel rate is a multiple of the tuner's FFT bin width.
     */
    @Test
    void overlapSaveRateChange() throws Exception
    {
        assertRotationNotifies(25000.0, 25600.0);
    }

    /**
     * The consumer gets the rate on every rotation, also when it doesn't change.
     */
    @Test
    void sameRateRotation() throws Exception
    {
        assertRotationNotifies(50000.0, 50000.0);
    }

    /**
     * A failed acquisition doesn't notify, and the retry that succeeds notifies before its source starts.
     */
    @Test
    void failedAcquisitionThenRetry() throws Exception
    {
        TestMultiFrequencySource source = start(new TestSource(FREQUENCY_A, 50000.0),
            List.of(FREQUENCY_A, FREQUENCY_B, FREQUENCY_C));
        source.addNextSource(null);
        source.addNextSource(new TestSource(FREQUENCY_C, 51200.0));
        rotate(source);

        //The retry runs 500 ms after the failure
        long deadline = System.currentTimeMillis() + 5000;
        while(mLog.size() < 3 && System.currentTimeMillis() < deadline)
        {
            Thread.sleep(20);
        }

        assertEquals(List.of("start " + FREQUENCY_A, "rate 51200.0", "start " + FREQUENCY_C), mLog);
        assertFalse(mSampleRateEvents.get(0).isChannelFiltered(), "multiple frequency source claimed the filter");
        assertEquals(51200.0, source.getSampleRate());
        source.stop();
    }

    /**
     * The consumer isn't thread safe, so the rate change waits for a delivery still in progress from the outgoing
     * source.
     */
    @Test
    void rateChangeWaitsForDeliveryInProgress() throws Exception
    {
        TestSource initial = new TestSource(FREQUENCY_A, 50000.0);
        TestMultiFrequencySource source = start(initial, List.of(FREQUENCY_A, FREQUENCY_B));
        source.addNextSource(new TestSource(FREQUENCY_B, 51200.0));

        CountDownLatch deliveryEntered = new CountDownLatch(1);
        CountDownLatch releaseDelivery = new CountDownLatch(1);
        source.setListener(samples -> {
            deliveryEntered.countDown();
            await(releaseDelivery);
        });

        //The outgoing source's dispatcher is still inside the consumer
        Thread delivery = new Thread(() -> initial.mListener.receive(null));
        delivery.start();
        assertTrue(deliveryEntered.await(5, TimeUnit.SECONDS));

        Thread rotation = new Thread(() -> {
            try
            {
                rotate(source);
            }
            catch(Exception e)
            {
                throw new RuntimeException(e);
            }
        });
        rotation.start();
        Thread.sleep(200);
        assertEquals(List.of("start " + FREQUENCY_A), mLog, "rate change overlapped the delivery");

        releaseDelivery.countDown();
        rotation.join(5000);
        delivery.join(5000);
        assertEquals(List.of("start " + FREQUENCY_A, "rate 51200.0", "start " + FREQUENCY_B), mLog);
        source.stop();
    }

    /**
     * While the current source's tuner holds rotation (gain optimization), rotation requests are ignored, and once
     * released the next request rotates.
     */
    @Test
    void rotationHeldByTuner() throws Exception
    {
        AtomicBoolean held = new AtomicBoolean(true);
        TestSource initial = new TestSource(FREQUENCY_A, 50000.0);
        initial.setChannelRotationHold(held::get);
        TestMultiFrequencySource source = start(initial, List.of(FREQUENCY_A, FREQUENCY_B));
        source.addNextSource(new TestSource(FREQUENCY_B, 50000.0));

        rotate(source);
        rotate(source);
        assertEquals(List.of("start " + FREQUENCY_A), mLog, "held rotation was ignored");
        assertEquals(FREQUENCY_A, source.getTunerChannel().getFrequency());

        held.set(false);
        rotate(source);
        assertEquals(List.of("start " + FREQUENCY_A, "rate 50000.0", "start " + FREQUENCY_B), mLog);
        source.stop();
    }

    private static void await(CountDownLatch latch)
    {
        try
        {
            latch.await(10, TimeUnit.SECONDS);
        }
        catch(InterruptedException ie)
        {
            Thread.currentThread().interrupt();
        }
    }
}
