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

import java.lang.management.ManagementFactory;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RunnableFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Low priority background work. Only the survey coordinator adjusts worker counts. */
class SurveyAnalysisPool extends ThreadPoolExecutor
{
    private final int mLimit;
    private long mNextAdjustment;
    private int mHighHeapSamples;

    SurveyAnalysisPool(int limit, int capacity, ThreadFactory factory)
    {
        super(limit, limit, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(capacity), factory);
        mLimit = limit;
        mNextAdjustment = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
    }

    @Override
    protected <T> RunnableFuture<T> newTaskFor(Callable<T> task)
    {
        return new TimedTask<>(task);
    }

    private static class TimedTask<T> extends FutureTask<T>
    {
        private final long mSubmitted = System.nanoTime();

        TimedTask(Callable<T> task)
        {
            super(task);
        }
    }

    /** Limit resizing to one worker per second. Never interrupt a running decoder. */
    void adjust(int live, boolean delayed, boolean diskFull)
    {
        long now = System.nanoTime();

        if(now - mNextAdjustment < 0)
        {
            return;
        }

        mNextAdjustment = now + TimeUnit.SECONDS.toNanos(1);
        long age = getQueue().peek() instanceof TimedTask<?> task ?
            TimeUnit.NANOSECONDS.toMillis(now - task.mSubmitted) : 0;
        double cpu = ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os ?
            os.getCpuLoad() : -1;
        Runtime runtime = Runtime.getRuntime();
        //One high sample can simply precede a young collection.
        boolean highHeap = runtime.totalMemory() - runtime.freeMemory() > 0.85 * runtime.maxMemory();
        mHighHeapSamples = highHeap ? mHighHeapSamples + 1 : 0;
        int current = getCorePoolSize();
        int target = target(current, mLimit, live, cpu, age, delayed || diskFull || mHighHeapSamples >= 3);

        if(target < current)
        {
            setCorePoolSize(target);
            setMaximumPoolSize(target);
        }
        else if(target > current)
        {
            setMaximumPoolSize(target);
            setCorePoolSize(target);
        }
    }

    static int target(int current, int limit, int live, double cpu, long queueMillis, boolean pressure)
    {
        //A real-time channel consumes only part of a core. Keep at least half the configured
        //workers available and release the reservation if queued work ages while CPU is idle.
        boolean headroom = cpu >= 0 && cpu < 0.75;
        int reserve = headroom && (queueMillis == 0 || queueMillis >= 1000) ? 0 : Math.min(live, limit / 2);
        int available = limit - reserve;

        if(pressure || cpu >= 0.9 || current > available)
        {
            return Math.max(1, current - 1);
        }

        if(queueMillis >= 250 && headroom)
        {
            return Math.min(available, current + 1);
        }

        return current;
    }
}
