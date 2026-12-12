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
 * libiio context, which is the connection to one IIO device tree, such as a PlutoSDR.  Close it when done, after
 * closing its buffers.  A context can be used from more than one thread, but it must not be closed while it's in use.
 */
public class IioContext implements AutoCloseable
{
    private final LibIio mLibIio;
    private final String mUri;
    private MemorySegment mContext;

    IioContext(LibIio libIio, MemorySegment context, String uri)
    {
        mLibIio = libIio;
        mContext = context;
        mUri = uri;
    }

    /**
     * URI that the context was created from
     */
    public String uri()
    {
        return mUri;
    }

    private MemorySegment context() throws IioException
    {
        MemorySegment context = mContext;

        if(context == null)
        {
            throw new IioException("libiio context [" + mUri + "] is closed");
        }

        return context;
    }

    /**
     * Value of a context attribute, such as hw_model, hw_serial or fw_version.
     * @return value, or null if the context doesn't have the attribute
     */
    public String attribute(String name) throws IioException
    {
        return mLibIio.contextAttribute(context(), name);
    }

    /**
     * Sets the timeout for operations on the context, including buffer refills.
     * @param milliseconds timeout, or 0 for no timeout
     */
    public void setTimeout(int milliseconds) throws IioException
    {
        int result = mLibIio.contextSetTimeout(context(), milliseconds);

        if(result < 0)
        {
            throw mLibIio.error("Can't set libiio context timeout", result);
        }
    }

    /**
     * Finds a device by name or ID.
     * @param name such as ad9361-phy
     * @return device
     * @throws IioException if the context doesn't have the device
     */
    public IioDevice device(String name) throws IioException
    {
        MemorySegment device = mLibIio.contextFindDevice(context(), name);

        if(device.address() == 0)
        {
            throw new IioException("libiio context [" + mUri + "] doesn't have device [" + name + "]");
        }

        return new IioDevice(mLibIio, device, name);
    }

    @Override
    public void close()
    {
        MemorySegment context = mContext;
        mContext = null;

        if(context != null)
        {
            mLibIio.contextDestroy(context);
        }
    }
}
