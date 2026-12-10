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
 * Batched inverse FFT that runs on a GPU device.  Implementations live in the TornadoVM class loader and are only
 * reached through this interface, so the rest of sdrtrunk never loads a TornadoVM class.
 *
 * Instances are not thread safe: use one from a single thread at a time.
 */
public interface GpuBatchInverseFFT extends AutoCloseable
{
    /**
     * Size of each inverse FFT block in complex samples.
     */
    int getSize();

    /**
     * Number of blocks that each call transforms.
     */
    int getBlocks();

    /**
     * Computes the inverse DFT of each of the blocks of interleaved complex samples, in place.  Same result as
     * {@code ComplexFFT.inverse(samples, offset, getBlocks(), scale)}.
     *
     * @param samples interleaved complex samples
     * @param offset of the first block in the samples array
     * @param scale to scale the output by 1/N
     * @param timings receives the measurements for this call
     * @throws Exception when the device fails.  The samples are unchanged when this throws: results are copied back
     * only after the device finishes.
     */
    void inverse(float[] samples, int offset, boolean scale, GpuTimings timings) throws Exception;

    /**
     * Releases the device memory.
     */
    @Override
    void close();
}
