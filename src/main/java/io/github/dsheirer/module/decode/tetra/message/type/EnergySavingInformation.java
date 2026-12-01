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

package io.github.dsheirer.module.decode.tetra.message.type;

/**
 * Energy saving information element (14 bits): energy saving mode and the frame and multiframe numbers
 */
public record EnergySavingInformation(int value)
{
    public EnergySavingMode getMode()
    {
        return EnergySavingMode.fromValue((value >> 11) & 0x7);
    }

    public int getFrameNumber()
    {
        return (value >> 6) & 0x1F;
    }

    public int getMultiframeNumber()
    {
        return value & 0x3F;
    }

    @Override
    public String toString()
    {
        if(getMode() == EnergySavingMode.STAY_ALIVE)
        {
            return "ENERGY SAVING:" + getMode();
        }

        return "ENERGY SAVING:" + getMode() + " FN:" + getFrameNumber() + " MN:" + getMultiframeNumber();
    }
}
