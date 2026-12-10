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

import java.util.List;

/**
 * Entry point into the TornadoVM runtime.  The implementation is loaded by the {@link TornadoClassLoader} together
 * with the user's TornadoVM SDK, and is only used through this interface.
 */
public interface GpuBridge
{
    /**
     * Compute devices that TornadoVM found, in TornadoVM's backend and device order.
     */
    List<GpuDevice> getDevices();

    /**
     * Creates a batched inverse FFT that runs on the device.  The kernels compile on the first call to inverse().
     *
     * @param deviceId from {@link GpuDevice#id()}
     * @param size of each FFT in complex samples.  Must have only factors of 2, 3 and 5.
     * @param blocks transformed by each call
     * @throws IllegalArgumentException when the device doesn't exist or the size isn't supported
     */
    GpuBatchInverseFFT createInverseFFT(String deviceId, int size, int blocks);
}
