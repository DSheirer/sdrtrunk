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

package io.github.dsheirer.module.decode.dpmr.message.payload;

/**
 * Assembles the 24-bit called and calling party addresses from the 12-bit address fragments of the four control
 * channel (CCH) frames of a superframe, so that a receiver that missed the header can identify the call.
 */
public class CallAddressTracker
{
    private int mCalledMSB = -1;
    private int mCalledLSB = -1;
    private int mCallingMSB = -1;
    private int mCallingLSB = -1;

    /**
     * Constructs an instance
     */
    public CallAddressTracker()
    {
    }

    /**
     * Resets the tracked fragments at the end of a call.
     */
    public void reset()
    {
        mCalledMSB = -1;
        mCalledLSB = -1;
        mCallingMSB = -1;
        mCallingLSB = -1;
    }

    /**
     * Updates the tracked fragments from the valid control channel.
     */
    public void update(ControlChannel controlChannel)
    {
        if(!controlChannel.isValid())
        {
            return;
        }

        int fragment = controlChannel.getAddressFragment();

        if(controlChannel.isCalledPartyFragment())
        {
            if(controlChannel.isMostSignificantFragment())
            {
                mCalledMSB = fragment;
            }
            else
            {
                mCalledLSB = fragment;
            }
        }
        else if(controlChannel.isMostSignificantFragment())
        {
            mCallingMSB = fragment;
        }
        else
        {
            mCallingLSB = fragment;
        }
    }

    /**
     * Indicates if both fragments of the called party address are available.
     */
    public boolean hasCalledParty()
    {
        return mCalledMSB >= 0 && mCalledLSB >= 0;
    }

    /**
     * Called party address, or -1 when not available.
     */
    public int getCalledParty()
    {
        return hasCalledParty() ? (mCalledMSB << 12) | mCalledLSB : -1;
    }

    /**
     * Indicates if both fragments of the calling party address are available.
     */
    public boolean hasCallingParty()
    {
        return mCallingMSB >= 0 && mCallingLSB >= 0;
    }

    /**
     * Calling party address, or -1 when not available.
     */
    public int getCallingParty()
    {
        return hasCallingParty() ? (mCallingMSB << 12) | mCallingLSB : -1;
    }
}
