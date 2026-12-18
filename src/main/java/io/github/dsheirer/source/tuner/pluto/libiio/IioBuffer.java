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

package io.github.dsheirer.source.tuner.pluto.libiio;

import java.lang.foreign.MemorySegment;

/**
 * libiio streaming buffer of 16-bit samples.  One thread refills the buffer.  Another thread can cancel it to unblock a
 * refill, and then close it once the refilling thread has stopped.
 */
public class IioBuffer implements AutoCloseable
{
    private static final int BYTES_PER_VALUE = 2;
    private final LibIio mLibIio;
    private final String mDeviceName;
    private volatile MemorySegment mBuffer;

    IioBuffer(LibIio libIio, MemorySegment buffer, String deviceName)
    {
        mLibIio = libIio;
        mBuffer = buffer;
        mDeviceName = deviceName;
    }

    /**
     * Number of bytes between consecutive samples, which is the size of one sample of every enabled channel.
     */
    public long step() throws IioException
    {
        return mLibIio.bufferStep(buffer());
    }

    private MemorySegment buffer() throws IioException
    {
        MemorySegment buffer = mBuffer;

        if(buffer == null)
        {
            throw new IioException("libiio buffer of device [" + mDeviceName + "] is closed");
        }

        return buffer;
    }

    /**
     * Waits for the next block of samples and copies its 16-bit values, which are interleaved by channel.
     * @param destination for the values, at least as long as the buffer's sample count times its channel count
     * @return number of 16-bit values copied
     * @throws IioException if the refill fails, times out or is cancelled
     */
    public int refill(short[] destination) throws IioException
    {
        MemorySegment buffer = buffer();
        long bytes = mLibIio.bufferRefill(buffer);

        if(bytes < 0)
        {
            throw mLibIio.error("Can't read samples from device [" + mDeviceName + "]", (int)bytes);
        }

        int values = (int)Math.min(bytes / BYTES_PER_VALUE, destination.length);
        MemorySegment start = mLibIio.bufferStart(buffer).reinterpret((long)values * BYTES_PER_VALUE);
        MemorySegment.copy(start, LibIio.SAMPLE_LAYOUT, 0, destination, 0, values);
        return values;
    }

    /**
     * Cancels the buffer, which makes a blocked or future refill fail.  Can be called from any thread.
     */
    public void cancel()
    {
        MemorySegment buffer = mBuffer;

        if(buffer != null)
        {
            mLibIio.bufferCancel(buffer);
        }
    }

    /**
     * Destroys the buffer.  Call only after the refilling thread has stopped.
     */
    @Override
    public void close()
    {
        MemorySegment buffer = mBuffer;
        mBuffer = null;

        if(buffer != null)
        {
            mLibIio.bufferDestroy(buffer);
        }
    }
}
