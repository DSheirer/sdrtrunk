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

package io.github.dsheirer.dsp.gpu.tornado;

import io.github.dsheirer.dsp.gpu.GpuBatchInverseFFT;
import io.github.dsheirer.dsp.gpu.GpuTimings;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.ArrayList;
import java.util.List;
import uk.ac.manchester.tornado.api.GridScheduler;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.TornadoExecutionResult;
import uk.ac.manchester.tornado.api.TornadoProfilerResult;
import uk.ac.manchester.tornado.api.WorkerGrid1D;
import uk.ac.manchester.tornado.api.common.TornadoDevice;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.enums.ProfilerMode;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/**
 * Batched inverse FFT on a TornadoVM device: one task per Stockham stage, see {@link InverseFFTKernels}.
 *
 * Each stage leaves the work group size to the driver.  TornadoVM otherwise picks the device maximum, which some
 * drivers (Mesa Rusticl) reject for these kernels and TornadoVM then returns zeros without reporting an error.
 */
public class TornadoInverseFFT implements GpuBatchInverseFFT
{
    private static final String GRAPH = "ifft";
    private final TornadoDevice mDevice;
    private final int mSize;
    private final int mBlocks;
    private final int[] mRadices;
    private FloatArray mBufferA;
    private FloatArray mBufferB;
    private FloatArray mResult;
    private FloatArray mTwiddles;
    private TornadoExecutionPlan mPlan;
    private boolean mPlanScaled;

    /**
     * Constructs an instance
     * @param device to run on
     * @param size of each FFT in complex samples
     * @param blocks transformed by each call
     */
    public TornadoInverseFFT(TornadoDevice device, int size, int blocks)
    {
        if(size < 2 || blocks < 1)
        {
            throw new IllegalArgumentException("Unsupported size [" + size + "] or blocks [" + blocks + "]");
        }

        mDevice = device;
        mSize = size;
        mBlocks = blocks;
        mRadices = getRadices(size);
    }

    /**
     * Radices for each stage: fives and threes first, then fours, then a final two when needed.
     * @throws IllegalArgumentException when the size has a factor other than 2, 3 or 5
     */
    static int[] getRadices(int size)
    {
        List<Integer> radices = new ArrayList<>();
        int remaining = size;

        for(int radix : new int[]{5, 3, 4, 2})
        {
            while(remaining % radix == 0)
            {
                radices.add(radix);
                remaining /= radix;
            }
        }

        if(remaining != 1)
        {
            throw new IllegalArgumentException("FFT size [" + size + "] has a factor other than 2, 3 or 5");
        }

        return radices.stream().mapToInt(Integer::intValue).toArray();
    }

    @Override
    public int getSize()
    {
        return mSize;
    }

    @Override
    public int getBlocks()
    {
        return mBlocks;
    }

    /**
     * Builds the buffers and execution plan for the scale setting.
     */
    private void build(boolean scaled)
    {
        close();

        int length = mSize * mBlocks * 2;
        mBufferA = new FloatArray(length);
        mBufferB = new FloatArray(length);
        mTwiddles = new FloatArray(mSize * 2);

        for(int k = 0; k < mSize; k++)
        {
            double angle = 2.0 * Math.PI * k / mSize;
            mTwiddles.set(2 * k, (float)Math.cos(angle));
            mTwiddles.set(2 * k + 1, (float)Math.sin(angle));
        }

        TaskGraph graph = new TaskGraph(GRAPH)
            .transferToDevice(DataTransferMode.FIRST_EXECUTION, mTwiddles)
            .transferToDevice(DataTransferMode.EVERY_EXECUTION, mBufferA);
        GridScheduler scheduler = new GridScheduler();
        int ns = 1;

        for(int stage = 0; stage < mRadices.length; stage++)
        {
            FloatArray in = (stage % 2 == 0) ? mBufferA : mBufferB;
            FloatArray out = (stage % 2 == 0) ? mBufferB : mBufferA;
            float scale = (scaled && stage == mRadices.length - 1) ? 1.0f / mSize : 1.0f;
            String task = "s" + stage;
            int radix = mRadices[stage];

            switch(radix)
            {
                case 2 -> graph.task(task, InverseFFTKernels::radix2, in, out, mTwiddles, mSize, mBlocks, ns, scale);
                case 3 -> graph.task(task, InverseFFTKernels::radix3, in, out, mTwiddles, mSize, mBlocks, ns, scale);
                case 4 -> graph.task(task, InverseFFTKernels::radix4, in, out, mTwiddles, mSize, mBlocks, ns, scale);
                default -> graph.task(task, InverseFFTKernels::radix5, in, out, mTwiddles, mSize, mBlocks, ns, scale);
            }

            WorkerGrid1D grid = new WorkerGrid1D(mBlocks * mSize / radix);
            grid.setLocalWorkToNull();
            scheduler.addWorkerGrid(GRAPH + "." + task, grid);
            ns *= radix;
        }

        mResult = (mRadices.length % 2 == 1) ? mBufferB : mBufferA;
        graph.transferToHost(DataTransferMode.EVERY_EXECUTION, mResult);

        mPlan = new TornadoExecutionPlan(graph.snapshot());
        mPlan.withDevice(mDevice).withGridScheduler(scheduler).withProfiler(ProfilerMode.SILENT);
        mPlanScaled = scaled;
    }

    @Override
    public void inverse(float[] samples, int offset, boolean scale, GpuTimings timings) throws Exception
    {
        if(mPlan == null || mPlanScaled != scale)
        {
            build(scale);
        }

        int length = mSize * mBlocks * 2;
        MemorySegment.copy(samples, offset, mBufferA.getSegment(), ValueLayout.JAVA_FLOAT, 0, length);

        //TornadoVM resolves classes through the context class loader, which is the application loader on the
        //channelizer thread
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        thread.setContextClassLoader(getClass().getClassLoader());
        TornadoExecutionResult result;

        try
        {
            result = mPlan.execute();
        }
        finally
        {
            thread.setContextClassLoader(previous);
        }

        MemorySegment.copy(mResult.getSegment(), ValueLayout.JAVA_FLOAT, 0, samples, offset, length);

        if(timings != null)
        {
            timings.clear();
            TornadoProfilerResult profile = result.getProfilerResult();

            if(profile != null)
            {
                timings.total = profile.getTotalTime();
                timings.kernel = profile.getDeviceKernelTime();
                timings.copyIn = profile.getDeviceWriteTime();
                timings.copyOut = profile.getDeviceReadTime();
                timings.compile = profile.getCompileTime();
                timings.bytesIn = profile.getTotalBytesCopyIn();
                timings.bytesOut = profile.getTotalBytesCopyOut();
                timings.deviceMemory = profile.getTotalDeviceMemoryUsage();
            }
        }
    }

    @Override
    public void close()
    {
        if(mPlan != null)
        {
            try
            {
                mPlan.freeDeviceMemory();
                mPlan.close();
            }
            catch(Exception e)
            {
                //Nothing to do: the plan is discarded either way
            }

            mPlan = null;
        }

        mBufferA = null;
        mBufferB = null;
        mResult = null;
        mTwiddles = null;
    }
}
