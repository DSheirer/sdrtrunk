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
 * libiio channel.  The channel is valid while its context is open.
 */
public class IioChannel
{
    private final LibIio mLibIio;
    private final MemorySegment mChannel;
    private final String mName;

    IioChannel(LibIio libIio, MemorySegment channel, String name)
    {
        mLibIio = libIio;
        mChannel = channel;
        mName = name;
    }

    /**
     * Device and channel name, such as ad9361-phy:voltage0
     */
    public String name()
    {
        return mName;
    }

    /**
     * Enables the channel for streaming
     */
    public void enable()
    {
        mLibIio.channelEnable(mChannel, true);
    }

    /**
     * Disables the channel for streaming
     */
    public void disable()
    {
        mLibIio.channelEnable(mChannel, false);
    }

    /**
     * Reads an attribute as text.
     */
    public String read(String attribute) throws IioException
    {
        return mLibIio.channelAttrRead(mChannel, attribute, mName);
    }

    /**
     * Writes an attribute as text.
     */
    public void write(String attribute, String value) throws IioException
    {
        mLibIio.channelAttrWrite(mChannel, attribute, value, mName);
    }

    /**
     * Reads an integer attribute.
     */
    public long readLong(String attribute) throws IioException
    {
        return mLibIio.channelAttrReadLong(mChannel, attribute, mName);
    }

    /**
     * Writes an integer attribute.
     */
    public void writeLong(String attribute, long value) throws IioException
    {
        mLibIio.channelAttrWriteLong(mChannel, attribute, value, mName);
    }

    /**
     * Reads a floating point attribute.
     */
    public double readDouble(String attribute) throws IioException
    {
        return mLibIio.channelAttrReadDouble(mChannel, attribute, mName);
    }

    /**
     * Writes a floating point attribute.
     */
    public void writeDouble(String attribute, double value) throws IioException
    {
        mLibIio.channelAttrWriteDouble(mChannel, attribute, value, mName);
    }
}
