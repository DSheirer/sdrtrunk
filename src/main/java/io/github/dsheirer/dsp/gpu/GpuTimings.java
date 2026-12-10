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
 * Measurements for one GPU execution, filled in by the TornadoVM profiler.  All times are nanoseconds.  Reused across
 * calls to avoid allocation: values are only valid until the next call.
 */
public class GpuTimings
{
    /**
     * Total time inside the TornadoVM execution, including compilation on the first call.
     */
    public long total;
    /**
     * Time spent running kernels on the device.
     */
    public long kernel;
    /**
     * Time spent copying samples to the device.
     */
    public long copyIn;
    /**
     * Time spent copying results back from the device.
     */
    public long copyOut;
    /**
     * Time spent compiling kernels: non-zero on the first execution only.
     */
    public long compile;
    /**
     * Bytes copied to the device.
     */
    public long bytesIn;
    /**
     * Bytes copied back from the device.
     */
    public long bytesOut;
    /**
     * Device memory held by this execution plan, in bytes.
     */
    public long deviceMemory;

    /**
     * Clears the measurements.
     */
    public void clear()
    {
        total = 0;
        kernel = 0;
        copyIn = 0;
        copyOut = 0;
        compile = 0;
        bytesIn = 0;
        bytesOut = 0;
        deviceMemory = 0;
    }
}
