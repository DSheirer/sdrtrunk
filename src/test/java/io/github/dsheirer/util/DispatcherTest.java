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
package io.github.dsheirer.util;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies dispatcher queue limits.
 */
public class DispatcherTest
{
    private static final int MAXIMUM_QUEUE_SIZE = 4;

    /**
     * Sends the count of elements while the dispatcher's listener is blocked on the first element.
     * @return elements received by the listener after it is unblocked
     */
    private static List<Integer> dispatchWhileBlocked(Dispatcher<Integer> dispatcher, int count) throws Exception
    {
        List<Integer> received = new CopyOnWriteArrayList<>();
        CountDownLatch blocked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        dispatcher.setListener(element -> {
            received.add(element);
            blocked.countDown();

            try
            {
                release.await();
            }
            catch(InterruptedException ie)
            {
                Thread.currentThread().interrupt();
            }
        });

        dispatcher.start();
        dispatcher.receive(0);
        assertTrue(blocked.await(5, TimeUnit.SECONDS), "Listener did not receive the first element");

        for(int x = 1; x <= count; x++)
        {
            dispatcher.receive(x);
        }

        release.countDown();
        return received;
    }

    private static void awaitSize(List<Integer> list, int size) throws Exception
    {
        long timeout = System.currentTimeMillis() + 5000;

        while(list.size() < size && System.currentTimeMillis() < timeout)
        {
            Thread.sleep(5);
        }
    }

    /**
     * Test: elements received while a bounded queue is full are dropped and the queued elements stay in order.
     */
    @Test
    void boundedQueueDropsNewestElementsWhenFull() throws Exception
    {
        Dispatcher<Integer> dispatcher = new Dispatcher<>("test", 1, MAXIMUM_QUEUE_SIZE);
        List<Integer> received = dispatchWhileBlocked(dispatcher, MAXIMUM_QUEUE_SIZE + 10);
        awaitSize(received, MAXIMUM_QUEUE_SIZE + 1);
        Thread.sleep(50);
        dispatcher.stop();

        assertEquals(List.of(0, 1, 2, 3, 4), received);
    }

    /**
     * Test: a bounded dispatcher resumes delivery after an overflow.
     */
    @Test
    void boundedQueueRecoversAfterOverflow() throws Exception
    {
        Dispatcher<Integer> dispatcher = new Dispatcher<>("test", 1, MAXIMUM_QUEUE_SIZE);
        List<Integer> received = dispatchWhileBlocked(dispatcher, MAXIMUM_QUEUE_SIZE + 10);
        awaitSize(received, MAXIMUM_QUEUE_SIZE + 1);
        dispatcher.receive(99);
        awaitSize(received, MAXIMUM_QUEUE_SIZE + 2);
        dispatcher.stop();

        assertEquals(99, received.get(received.size() - 1));
    }

    /**
     * Test: an unbounded dispatcher doesn't drop elements.
     */
    @Test
    void unboundedQueueKeepsAllElements() throws Exception
    {
        Dispatcher<Integer> dispatcher = new Dispatcher<>("test", 1);
        List<Integer> received = dispatchWhileBlocked(dispatcher, 100);
        awaitSize(received, 101);
        dispatcher.stop();

        assertEquals(101, received.size());
    }

    /**
     * Test: a weight-bounded queue drops elements that would exceed the maximum weight and keeps lighter ones.
     */
    @Test
    void weightBoundedQueueDropsElementsOverMaximumWeight() throws Exception
    {
        //Each element weighs its own value: 1 + 2 + 3 = 6 is queued, then 4 would exceed 6 and is dropped, then 0 fits
        Dispatcher<Integer> dispatcher = new Dispatcher<>("test", 1, Integer::longValue, 6);
        List<Integer> received = dispatchWhileBlocked(dispatcher, 4);
        dispatcher.receive(0);
        awaitSize(received, 5);
        Thread.sleep(50);
        dispatcher.stop();

        assertEquals(List.of(0, 1, 2, 3, 0), received);
    }

    /**
     * Test: an element heavier than the maximum weight is delivered when nothing else is queued.
     */
    @Test
    void weightBoundedQueueAcceptsHeavyElementWhenEmpty() throws Exception
    {
        Dispatcher<Integer> dispatcher = new Dispatcher<>("test", 1, Integer::longValue, 6);
        List<Integer> received = dispatchWhileBlocked(dispatcher, 0);
        dispatcher.receive(100);
        dispatcher.receive(1);
        awaitSize(received, 2);
        Thread.sleep(50);
        dispatcher.stop();

        assertEquals(List.of(0, 100), received);
    }

    /**
     * Test: processed elements release their weight so that the queue accepts new elements after an overflow.
     */
    @Test
    void weightBoundedQueueRecoversAfterOverflow() throws Exception
    {
        Dispatcher<Integer> dispatcher = new Dispatcher<>("test", 1, Integer::longValue, 6);
        List<Integer> received = dispatchWhileBlocked(dispatcher, 10);
        awaitSize(received, 4);
        Thread.sleep(50);

        for(int x = 0; x < 3; x++)
        {
            //The listener sees each element before the dispatcher releases its weight, so retry until it's accepted
            long timeout = System.currentTimeMillis() + 5000;

            while(!dispatcher.offer(5) && System.currentTimeMillis() < timeout)
            {
                Thread.sleep(5);
            }

            awaitSize(received, 5 + x);
        }

        dispatcher.stop();

        assertEquals(List.of(0, 1, 2, 3, 5, 5, 5), received);
    }

    /**
     * Sends the elements from a new lossless producer thread
     * @return the producer thread, started
     */
    private static Thread produceLossless(Dispatcher<Integer> dispatcher, int count, List<Boolean> accepted)
    {
        Thread producer = new Thread(() -> {
            Dispatcher.setLosslessThread(true);

            for(int x = 0; x < count; x++)
            {
                accepted.add(dispatcher.offer(x));
            }
        });
        producer.start();
        return producer;
    }

    /**
     * Listener that receives the elements slowly
     */
    private static void receiveSlowly(Dispatcher<Integer> dispatcher, List<Integer> received)
    {
        dispatcher.setListener(element -> {
            received.add(element);

            try
            {
                Thread.sleep(1);
            }
            catch(InterruptedException ie)
            {
                Thread.currentThread().interrupt();
            }
        });
    }

    private static List<Integer> range(int count)
    {
        List<Integer> values = new ArrayList<>();

        for(int x = 0; x < count; x++)
        {
            values.add(x);
        }

        return values;
    }

    /**
     * Test: a lossless producer waits for room in a full bounded queue instead of dropping elements.
     */
    @Test
    void losslessProducerWaitsForRoom() throws Exception
    {
        Dispatcher<Integer> dispatcher = new Dispatcher<>("test", 1, MAXIMUM_QUEUE_SIZE);
        List<Integer> received = new CopyOnWriteArrayList<>();
        receiveSlowly(dispatcher, received);
        dispatcher.start();
        List<Boolean> accepted = new CopyOnWriteArrayList<>();
        Thread producer = produceLossless(dispatcher, 200, accepted);
        producer.join(10000);
        awaitSize(received, 200);
        dispatcher.stop();

        assertFalse(accepted.contains(Boolean.FALSE), "A lossless producer's element was dropped");
        assertEquals(range(200), received);
    }

    /**
     * Test: a lossless producer waits for a weighted queue, which it fills to a share of the maximum weight.
     */
    @Test
    void losslessProducerWaitsForWeightedRoom() throws Exception
    {
        Dispatcher<Integer> dispatcher = new Dispatcher<>("test", 1, value -> 1L, 40);
        List<Integer> received = new CopyOnWriteArrayList<>();
        receiveSlowly(dispatcher, received);
        dispatcher.start();
        List<Boolean> accepted = new CopyOnWriteArrayList<>();
        Thread producer = produceLossless(dispatcher, 200, accepted);
        producer.join(10000);
        awaitSize(received, 200);
        dispatcher.stop();

        assertFalse(accepted.contains(Boolean.FALSE), "A lossless producer's element was dropped");
        assertEquals(range(200), received);
    }

    /**
     * Test: a dispatcher fed by a lossless producer passes the backpressure on to the dispatcher downstream, so that
     * the slowest consumer of the chain paces the producer.
     */
    @Test
    void losslessBackpressurePropagatesDownstream() throws Exception
    {
        Dispatcher<Integer> upstream = new Dispatcher<>("test upstream", 1, MAXIMUM_QUEUE_SIZE);
        Dispatcher<Integer> downstream = new Dispatcher<>("test downstream", 1, MAXIMUM_QUEUE_SIZE);
        List<Integer> received = new CopyOnWriteArrayList<>();
        List<Boolean> forwarded = new CopyOnWriteArrayList<>();
        upstream.setListener(element -> forwarded.add(downstream.offer(element)));
        receiveSlowly(downstream, received);
        downstream.start();
        upstream.start();
        List<Boolean> accepted = new CopyOnWriteArrayList<>();
        Thread producer = produceLossless(upstream, 200, accepted);
        producer.join(10000);
        awaitSize(received, 200);
        upstream.stop();
        downstream.stop();

        assertFalse(accepted.contains(Boolean.FALSE), "A lossless producer's element was dropped");
        assertFalse(forwarded.contains(Boolean.FALSE), "The downstream dispatcher dropped an element");
        assertEquals(range(200), received);
    }

    /**
     * Test: a lossless producer waiting for room gives up when the dispatcher stops.
     */
    @Test
    void losslessProducerStopsWaitingWhenStopped() throws Exception
    {
        Dispatcher<Integer> dispatcher = new Dispatcher<>("test", 1, MAXIMUM_QUEUE_SIZE);
        CountDownLatch blocked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        dispatcher.setListener(element -> {
            blocked.countDown();

            try
            {
                release.await();
            }
            catch(InterruptedException ie)
            {
                Thread.currentThread().interrupt();
            }
        });
        dispatcher.start();
        List<Boolean> accepted = new CopyOnWriteArrayList<>();
        //The consumer takes the queued elements at once and blocks on the first: more than twice the queue size fills
        //the queue again
        Thread producer = produceLossless(dispatcher, MAXIMUM_QUEUE_SIZE * 3, accepted);
        assertTrue(blocked.await(5, TimeUnit.SECONDS), "Listener did not receive the first element");
        Thread.sleep(100);
        assertTrue(producer.isAlive(), "The lossless producer should wait for room");
        dispatcher.stop();
        producer.join(5000);
        release.countDown();

        assertFalse(producer.isAlive(), "The lossless producer should stop waiting when the dispatcher stops");
        assertEquals(Boolean.FALSE, accepted.get(accepted.size() - 1));
    }

    /**
     * Test: an ordinary producer still drops elements while a lossless producer's queue is full.
     */
    @Test
    void ordinaryProducerIsNotLossless() throws Exception
    {
        assertFalse(Dispatcher.isLosslessThread());
        Dispatcher<Integer> dispatcher = new Dispatcher<>("test", 1, MAXIMUM_QUEUE_SIZE);
        List<Integer> received = dispatchWhileBlocked(dispatcher, MAXIMUM_QUEUE_SIZE + 10);
        awaitSize(received, MAXIMUM_QUEUE_SIZE + 1);
        Thread.sleep(50);
        dispatcher.stop();

        assertEquals(MAXIMUM_QUEUE_SIZE + 1, received.size());
    }

    /**
     * Test: when a dispatcher is restarted while the previous thread is still delivering an element, the listener is
     * never invoked by both threads at the same time.
     */
    @Test
    void restartDoesNotOverlapListenerCalls() throws Exception
    {
        AtomicInteger active = new AtomicInteger();
        AtomicInteger maximumActive = new AtomicInteger();
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch secondDelivered = new CountDownLatch(1);

        Dispatcher<Integer> dispatcher = new Dispatcher<>("test", 1);
        dispatcher.setListener(element -> {
            maximumActive.accumulateAndGet(active.incrementAndGet(), Math::max);

            try
            {
                if(element == 1)
                {
                    firstStarted.countDown();
                    releaseFirst.await();
                }
                else
                {
                    secondDelivered.countDown();
                }
            }
            catch(InterruptedException ie)
            {
                Thread.currentThread().interrupt();
            }
            finally
            {
                active.decrementAndGet();
            }
        });

        dispatcher.start();
        dispatcher.receive(1);
        assertTrue(firstStarted.await(5, TimeUnit.SECONDS), "Listener did not receive the first element");

        dispatcher.stop();
        dispatcher.start();
        dispatcher.receive(2);
        Thread.sleep(100);
        releaseFirst.countDown();

        assertTrue(secondDelivered.await(5, TimeUnit.SECONDS), "Element was not delivered after the restart");
        dispatcher.stop();
        assertEquals(1, maximumActive.get());
    }
}
