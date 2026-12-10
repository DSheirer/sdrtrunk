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

/**
 * Running totals for the work done on one GPU device.  Updated once per batch by each channelizer that uses the
 * device, and read by the settings page, which shows the change between two snapshots as per second rates.
 */
public class GpuDeviceMetrics
{
    private int mChannelizers;
    private long mBatches;
    private long mBlocks;
    private long mCpuFallbackBatches;
    private long mErrors;
    private String mLastError;
    private long mHostNanos;
    private long mTotalNanos;
    private long mKernelNanos;
    private long mCopyInNanos;
    private long mCopyOutNanos;
    private long mCompileNanos;
    private long mBytesIn;
    private long mBytesOut;
    private long mDeviceMemory;

    /**
     * Snapshot of the totals.
     *
     * @param channelizers currently assigned to the device
     * @param batches transformed on the device
     * @param blocks transformed on the device
     * @param cpuFallbackBatches that an assigned channelizer transformed on the CPU instead, after an error, a failed
     * output check or while the device was deselected
     * @param errors device errors and failed output checks
     * @param lastError description, or null
     * @param hostNanos wall time of the channelizer thread for each GPU batch, including copies into and out of the
     * device buffers
     * @param totalNanos inside the TornadoVM execution
     * @param kernelNanos running kernels on the device
     * @param copyInNanos copying samples to the device
     * @param copyOutNanos copying results from the device
     * @param compileNanos compiling kernels
     * @param bytesIn copied to the device
     * @param bytesOut copied from the device
     * @param deviceMemory bytes currently held on the device
     */
    public record Snapshot(int channelizers, long batches, long blocks, long cpuFallbackBatches, long errors,
                           String lastError, long hostNanos, long totalNanos, long kernelNanos, long copyInNanos,
                           long copyOutNanos, long compileNanos, long bytesIn, long bytesOut, long deviceMemory)
    {
    }

    /**
     * Current totals.
     */
    public synchronized Snapshot snapshot()
    {
        return new Snapshot(mChannelizers, mBatches, mBlocks, mCpuFallbackBatches, mErrors, mLastError, mHostNanos,
            mTotalNanos, mKernelNanos, mCopyInNanos, mCopyOutNanos, mCompileNanos, mBytesIn, mBytesOut, mDeviceMemory);
    }

    synchronized void channelizerAdded()
    {
        mChannelizers++;
    }

    synchronized void channelizerRemoved()
    {
        mChannelizers = Math.max(0, mChannelizers - 1);
    }

    synchronized int getChannelizers()
    {
        return mChannelizers;
    }

    synchronized void recordBatch(int blocks, long hostNanos, GpuTimings timings)
    {
        mBatches++;
        mBlocks += blocks;
        mHostNanos += hostNanos;
        mTotalNanos += timings.total;
        mKernelNanos += timings.kernel;
        mCopyInNanos += timings.copyIn;
        mCopyOutNanos += timings.copyOut;
        mCompileNanos += timings.compile;
        mBytesIn += timings.bytesIn;
        mBytesOut += timings.bytesOut;
    }

    synchronized void recordCpuFallback()
    {
        mCpuFallbackBatches++;
    }

    synchronized void recordError(String error)
    {
        mErrors++;
        mLastError = error;
    }

    synchronized void addDeviceMemory(long bytes)
    {
        mDeviceMemory = Math.max(0, mDeviceMemory + bytes);
    }
}
