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
 * libiio device, such as the ad9361-phy control device or the cf-ad9361-lpc receive streaming device.  The device is
 * valid while its context is open.
 */
public class IioDevice
{
    private final LibIio mLibIio;
    private final MemorySegment mDevice;
    private final String mName;

    IioDevice(LibIio libIio, MemorySegment device, String name)
    {
        mLibIio = libIio;
        mDevice = device;
        mName = name;
    }

    /**
     * Device name
     */
    public String name()
    {
        return mName;
    }

    /**
     * Finds a channel.
     * @param name such as voltage0 or altvoltage0
     * @param output true for an output channel, false for an input channel
     * @return channel
     * @throws IioException if the device doesn't have the channel
     */
    public IioChannel channel(String name, boolean output) throws IioException
    {
        MemorySegment channel = mLibIio.deviceFindChannel(mDevice, name, output);

        if(channel.address() == 0)
        {
            throw new IioException("libiio device [" + mName + "] doesn't have " + (output ? "output" : "input") +
                    " channel [" + name + "]");
        }

        return new IioChannel(mLibIio, channel, mName + ":" + name);
    }

    /**
     * Indicates if the device has a channel
     * @param name such as voltage2
     * @param output true for an output channel, false for an input channel
     */
    public boolean hasChannel(String name, boolean output)
    {
        return mLibIio.deviceFindChannel(mDevice, name, output).address() != 0;
    }

    /**
     * Reads a device attribute as text.
     */
    public String read(String attribute) throws IioException
    {
        return mLibIio.deviceAttrRead(mDevice, attribute, mName);
    }

    /**
     * Reads an integer device attribute.
     */
    public long readLong(String attribute) throws IioException
    {
        return mLibIio.deviceAttrReadLong(mDevice, attribute, mName);
    }

    /**
     * Writes an integer device attribute.
     */
    public void writeLong(String attribute, long value) throws IioException
    {
        mLibIio.deviceAttrWriteLong(mDevice, attribute, value, mName);
    }

    /**
     * Reads a device register (debug access).
     * @param address of the register
     */
    public int readRegister(int address) throws IioException
    {
        return mLibIio.deviceRegRead(mDevice, address, mName);
    }

    /**
     * Writes a device register (debug access).
     * @param address of the register
     * @param value to write
     */
    public void writeRegister(int address, int value) throws IioException
    {
        mLibIio.deviceRegWrite(mDevice, address, value, mName);
    }

    /**
     * Sets the number of kernel buffers for streaming, before creating a buffer.
     * @param count of buffers
     */
    public void setKernelBuffersCount(int count) throws IioException
    {
        int result = mLibIio.deviceSetKernelBuffersCount(mDevice, count);

        if(result < 0)
        {
            throw mLibIio.error("Can't set the kernel buffer count of device [" + mName + "]", result);
        }
    }

    /**
     * Creates a (non-cyclic) streaming buffer for the enabled channels.  Close it before closing the context.
     * @param sampleCount per buffer, per channel
     * @return buffer
     */
    public IioBuffer createBuffer(int sampleCount) throws IioException
    {
        return new IioBuffer(mLibIio, mLibIio.deviceCreateBuffer(mDevice, sampleCount, mName), mName);
    }
}
