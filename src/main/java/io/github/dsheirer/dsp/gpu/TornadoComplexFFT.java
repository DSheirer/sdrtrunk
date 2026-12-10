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

package io.github.dsheirer.dsp.gpu;

import io.github.dsheirer.dsp.fft.ComplexFFT;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Complex FFT that runs batched inverse transforms of one block count on a TornadoVM device and everything else on
 * the CPU FFT that it wraps.
 *
 * The CPU FFT takes over whenever the device can't be used: TornadoVM disabled, the device deselected, a device error,
 * or a first batch whose output doesn't match the CPU.  An error or a mismatch moves this instance to the CPU for the
 * rest of its life; disabling or deselecting only lasts until the device is usable again.
 *
 * Like the other FFTs, not thread safe: use one instance per thread.
 */
public class TornadoComplexFFT extends ComplexFFT implements AutoCloseable
{
    private static final Logger mLog = LoggerFactory.getLogger(TornadoComplexFFT.class);

    /**
     * Largest difference allowed between the device and CPU output of the first batch, relative to the largest CPU
     * output magnitude.  Single precision rounding of both transforms gives about 1e-6.
     */
    private static final float MAXIMUM_RELATIVE_ERROR = 1e-4f;

    private final ComplexFFT mCpuFFT;
    private final TornadoManager mManager;
    private final String mDeviceId;
    private final GpuDeviceMetrics mMetrics;
    private final int mBlocks;
    private final GpuTimings mTimings = new GpuTimings();
    private GpuBatchInverseFFT mGpuFFT;
    private boolean mVerified;
    private boolean mFailed;
    private boolean mClosed;
    private long mDeviceMemory;

    /**
     * Constructs an instance and assigns it to the device.  Close it to release the device.
     * @param cpuFFT for everything that doesn't run on the device
     * @param manager that tracks device use
     * @param deviceId to run on
     * @param blocks in the batches to transform on the device
     */
    TornadoComplexFFT(ComplexFFT cpuFFT, TornadoManager manager, String deviceId, int blocks)
    {
        super(cpuFFT.getSize());
        mCpuFFT = cpuFFT;
        mManager = manager;
        mDeviceId = deviceId;
        mBlocks = blocks;
        mMetrics = manager.getMetrics(deviceId);
        mMetrics.channelizerAdded();
    }

    /**
     * Device that this FFT is assigned to.
     */
    public String getDeviceId()
    {
        return mDeviceId;
    }

    /**
     * Indicates if batched inverse transforms run on the device now: the device is usable and this instance hasn't
     * failed or closed.  When this is true, callers should send all of their work here so that it's offloaded from
     * the CPU, even work that a CPU shortcut (e.g. a per-channel DFT) could do.
     */
    public boolean isOffloading()
    {
        return !mFailed && !mClosed && mManager.isDeviceUsable(mDeviceId);
    }

    @Override
    public void forward(float[] samples, int offset)
    {
        mCpuFFT.forward(samples, offset);
    }

    @Override
    public void forward(float[] samples, int offset, int count)
    {
        mCpuFFT.forward(samples, offset, count);
    }

    @Override
    public void inverse(float[] samples, int offset, boolean scale)
    {
        mCpuFFT.inverse(samples, offset, scale);
    }

    @Override
    public void inverse(float[] samples, int offset, int count, boolean scale)
    {
        if(count != mBlocks || mFailed || mClosed)
        {
            mCpuFFT.inverse(samples, offset, count, scale);
            return;
        }

        if(!mManager.isDeviceUsable(mDeviceId))
        {
            //Release the device while it isn't usable, and create a new plan if it becomes usable again
            releaseDevice();
            mMetrics.recordCpuFallback();
            mCpuFFT.inverse(samples, offset, count, scale);
            return;
        }

        //Copy of the input for the output check of the first batch
        float[] input = null;

        try
        {
            if(mGpuFFT == null)
            {
                mGpuFFT = mManager.createInverseFFT(mDeviceId, getSize(), mBlocks);
                mVerified = false;
            }

            if(!mVerified)
            {
                input = new float[2 * getSize() * count];
                System.arraycopy(samples, offset, input, 0, input.length);
            }

            long start = System.nanoTime();
            mGpuFFT.inverse(samples, offset, scale, mTimings);
            long elapsed = System.nanoTime() - start;

            if(!mVerified)
            {
                float[] reference = input.clone();
                mCpuFFT.inverse(reference, 0, count, scale);
                String mismatch = compare(samples, offset, reference);

                if(mismatch != null)
                {
                    System.arraycopy(input, 0, samples, offset, input.length);
                    throw new IllegalStateException(mismatch);
                }

                mVerified = true;
                mLog.info("TornadoVM inverse FFT size [" + getSize() + "] on [" + mDeviceId + "] matches the CPU " +
                    "output - kernels compiled in " + (mTimings.compile / 1_000_000) + " ms");
            }

            if(mTimings.deviceMemory != mDeviceMemory)
            {
                mMetrics.addDeviceMemory(mTimings.deviceMemory - mDeviceMemory);
                mDeviceMemory = mTimings.deviceMemory;
            }

            mMetrics.recordBatch(count, elapsed, mTimings);
        }
        catch(Throwable t)
        {
            //The samples hold the input: the device call leaves them unchanged when it throws, and a failed output
            //check restores them
            mFailed = true;
            String message = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            mMetrics.recordError(message);
            mLog.error("TornadoVM inverse FFT size [" + getSize() + "] on [" + mDeviceId + "] failed - using the " +
                "CPU for this channelizer until it restarts", t);
            releaseDevice();
            mMetrics.recordCpuFallback();
            mCpuFFT.inverse(samples, offset, count, scale);
        }
    }

    /**
     * Compares the device output to the CPU reference.
     * @return description of the mismatch, or null when they match
     */
    private String compare(float[] samples, int offset, float[] reference)
    {
        float maximumReference = 0.0f;
        float maximumError = 0.0f;
        boolean nonZero = false;

        for(int x = 0; x < reference.length; x++)
        {
            float value = samples[offset + x];

            if(Float.isNaN(value) || Float.isInfinite(value))
            {
                return "device output contains NaN or infinite values";
            }

            nonZero |= value != 0.0f;
            maximumReference = Math.max(maximumReference, Math.abs(reference[x]));
            maximumError = Math.max(maximumError, Math.abs(value - reference[x]));
        }

        if(maximumReference > 0.0f && !nonZero)
        {
            return "device output is all zeros - the driver may have rejected the kernel work group size";
        }

        if(maximumError > MAXIMUM_RELATIVE_ERROR * Math.max(maximumReference, Float.MIN_NORMAL))
        {
            return String.format("device output differs from the CPU output by %.2e relative to the peak",
                maximumError / maximumReference);
        }

        return null;
    }

    /**
     * Releases the device plan and memory, keeping the assignment to the device.
     */
    private void releaseDevice()
    {
        if(mGpuFFT != null)
        {
            try
            {
                mGpuFFT.close();
            }
            catch(Throwable t)
            {
                mLog.warn("Error releasing TornadoVM device memory", t);
            }

            mGpuFFT = null;
        }

        if(mDeviceMemory != 0)
        {
            mMetrics.addDeviceMemory(-mDeviceMemory);
            mDeviceMemory = 0;
        }
    }

    /**
     * Releases the device.  The FFT keeps working on the CPU.
     */
    @Override
    public void close()
    {
        if(!mClosed)
        {
            mClosed = true;
            releaseDevice();
            mMetrics.channelizerRemoved();
        }
    }
}
